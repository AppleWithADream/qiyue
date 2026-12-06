package com.qiyue.service.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.constant.CommonConstant;
import com.qiyue.common.exception.BizException;
import com.qiyue.mapper.MemberMapper;
import com.qiyue.model.dto.MemberLoginDTO;
import com.qiyue.model.entity.Member;
import com.qiyue.model.vo.LoginVO;
import com.qiyue.service.MemberService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 会员登录实现。
 * <p>方案：<b>手机号 + 验证码</b>，验证码和登录态都存 Redis。
 *
 * <p><b>三个 Redis key 的设计</b>：
 * <pre>
 * qiyue:code:{phone}        验证码，TTL 5 分钟
 * qiyue:code:limit:{phone}  发送间隔限流，TTL 60 秒（SETNX 做）
 * qiyue:code:daily:{phone}  当日发送次数计数，TTL 到当天结束
 * qiyue:login:{token}       登录态，Hash 存 id/nickname，TTL 12 小时
 * </pre>
 *
 * <p><b>防刷为什么这样设计</b>：
 * <ul>
 *   <li>60 秒间隔用 {@code SETNX + TTL}：只有第一次能成功，天然限流</li>
 *   <li>每天 10 次用 {@code INCR + TTL}：计数到点清零</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberServiceImpl implements MemberService {

    private final MemberMapper memberMapper;
    private final StringRedisTemplate redisTemplate;

    /**
     * 发送验证码（模拟，不真发短信，码直接返回并打日志）
     *
     * 调用方：MemberController.sendCode，POST /user/sendCode?phone=xxx
     * 写三个 Redis key：间隔锁、当日计数、验证码本身
     * 失败会留下一个已占用的 60 秒间隔锁：代码是先 SETNX 成功、再查当日次数，
     *   所以“今日次数用完”抛出来时，这个用户还得等 60 秒才能再试
     *
     * @param phone 手机号，String；来自 URL 查询参数 @RequestParam，不是请求体
     * @return 6 位数字验证码，String；真实环境不返回，本项目为了调试直接给
     */
    @Override
    public String sendCode(String phone) {
        if (StrUtil.isBlank(phone)) {
            throw new BizException("手机号不能为空");
        }
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            throw new BizException("手机号格式不对");
        }

        // ---------- 限流 1：60 秒内只能发一次 ----------
        String limitKey = CommonConstant.REDIS_CODE_LIMIT_PREFIX + phone;
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                limitKey, "1",
                Duration.ofSeconds(CommonConstant.CODE_SEND_INTERVAL_SECONDS));
        if (Boolean.FALSE.equals(acquired)) {
            throw new BizException("验证码发送太频繁，请 60 秒后再试");
        }

        // ---------- 限流 2：每天最多 10 次 ----------
        String dailyKey = "qiyue:code:daily:" + phone + ":" + LocalDate.now();
        Long count = redisTemplate.opsForValue().increment(dailyKey);
        if (count != null && count == 1L) {
            // 第一次设置过期时间：到当天结束
            redisTemplate.expire(dailyKey, Duration.ofSeconds(secondsToEndOfDay()));
        }
        if (count != null && count > CommonConstant.CODE_SEND_DAILY_LIMIT) {
            throw new BizException("该手机号今日验证码次数已用完");
        }

        // ---------- 生成验证码并存入 Redis ----------
        String code = RandomUtil.randomNumbers(6);

        // 同一个手机号重新发送时，旧验证码直接被覆盖——
        // 不需要单独删除，SET 本身就是覆盖
        redisTemplate.opsForValue().set(
                CommonConstant.REDIS_CODE_PREFIX + phone,
                code,
                Duration.ofMinutes(CommonConstant.CODE_TTL_MINUTES));

        // 真实环境这里调短信服务商；本项目模拟，直接打日志
        log.info("【模拟短信】手机号 {} 的验证码是：{}", phone, code);

        return code;
    }

    /**
     * 验证码登录，手机号不存在时自动注册
     *
     * 调用方：MemberController.login，POST /user/login，请求体 JSON 反序列化成 dto
     * 动两个地方：可能 insert member 表；一定写 Redis 的 qiyue:login:{token}（Hash，TTL 12 小时）
     * 失败时：验证码错或过期直接抛异常，code key 不动，用户还能再试；
     *   如果 insert member 成功但写 Redis 失败，会留下一个没有登录态的会员记录（方法外层没事务）
     *
     * @param dto 手机号 + 验证码；来自请求体 @RequestBody MemberLoginDTO，字段 phone、code，都是 String
     * @return token 是 32 位随机字符串，id/name 来自 member 表
     */
    @Override
    public LoginVO login(MemberLoginDTO dto) {
        // ---------- 参数校验 ----------
        if (StrUtil.isBlank(dto.getPhone()) || StrUtil.isBlank(dto.getCode())) {
            throw new BizException("手机号或验证码不能为空");
        }
        // ---------- 验证码校验 ----------
        // 验证码存的 key
        String codeKey = CommonConstant.REDIS_CODE_PREFIX + dto.getPhone();
        // 从 Redis 取出验证码
        String cachedCode = redisTemplate.opsForValue().get(codeKey);

        // 验证码已过期
        if (StrUtil.isBlank(cachedCode)) {
            throw new BizException("验证码已过期，请重新获取");
        }
        // 验证码错误
        if (!cachedCode.equals(dto.getCode())) {
            throw new BizException("验证码错误");
        }

        // 验证码一次性：用完立刻删，防止同一个码反复用
        redisTemplate.delete(codeKey);

        // ---------- 手机号不存在则自动注册 ----------
        // 按手机号查会员
        Member member = getByPhone(dto.getPhone());

        // 如果会员不存在则自动注册
        if (member == null) {
            member = new Member();
            member.setPhone(dto.getPhone());
            member.setNickname("用户" + dto.getPhone().substring(7));
            member.setCreditLevel(1);
            memberMapper.insert(member);
            log.info("新会员自动注册：memberId={}, phone={}", member.getId(), dto.getPhone());
        }

        // ---------- 生成 token，登录态存 Redis ----------
        String token = RandomUtil.randomString(32);
        String loginKey = CommonConstant.REDIS_LOGIN_PREFIX + token;

        // 准备要存入 Redis 的数据
        Map<String, String> userMap = new HashMap<>();
        userMap.put("id", String.valueOf(member.getId()));
        userMap.put("nickname", member.getNickname() == null ? "" : member.getNickname());
        userMap.put("phone", member.getPhone());

        // 存入 Redis
        redisTemplate.opsForHash().putAll(loginKey, userMap);
        // 设置 Redis 过期时间
        redisTemplate.expire(loginKey, Duration.ofMinutes(CommonConstant.LOGIN_TTL_MINUTES));

        // ---------- 准备返回值 ----------
        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setId(member.getId());
        vo.setName(member.getNickname());
        return vo;
    }


    @Override
    public Member getByPhone(String phone) {
        return memberMapper.selectOne(
                Wrappers.<Member>lambdaQuery().eq(Member::getPhone, phone));
    }

    /**
     * 按令牌查会员，顺带给登录态续期
     *
     * 调用方：AuthInterceptor.preHandle，会员端 /user/** 的每个请求都会走这里
     * 读 Redis 的 qiyue:login:{token}，读到就把 TTL 重置成 12 小时，活跃用户不掉线
     * 查不到就返回 null，不抛异常：token 为空、已过期、已登出，三种都是 null，
     *   调用方分不出来，也不需要分
     *
     * @param token 登录令牌，String；来自请求头 token（CommonConstant.TOKEN_HEADER），不是 Authorization
     * @return 只填了 id、nickname、phone 三个字段的 Member，不是数据库完整实体
     */
    @Override
    public Member getByToken(String token) {
        if (StrUtil.isBlank(token)) {
            return null;
        }
        String loginKey = CommonConstant.REDIS_LOGIN_PREFIX + token;
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(loginKey);
        if (entries.isEmpty()) {
            return null;
        }

        // 每次访问续期：用户活跃就保持登录，长时间不动才退
        redisTemplate.expire(loginKey, Duration.ofMinutes(CommonConstant.LOGIN_TTL_MINUTES));

        Member member = new Member();
        member.setId(Long.valueOf(String.valueOf(entries.get("id"))));
        member.setNickname(String.valueOf(entries.get("nickname")));
        member.setPhone(String.valueOf(entries.get("phone")));
        return member;
    }

    /**
     * 退出登录：删掉 Redis 里的登录态
     *
     * 调用方：MemberController.logout，POST /user/logout
     * 只删 qiyue:login:{token} 一个 key，不动 member 表，也不动验证码
     * token 为空时什么都不做，不报错
     *
     * @param token 登录令牌，String；来自请求头 token，required=false，所以可能是 null
     */
    @Override
    public void logout(String token) {
        if (StrUtil.isNotBlank(token)) {
            redisTemplate.delete(CommonConstant.REDIS_LOGIN_PREFIX + token);
        }
    }

    /** 距离今天结束还有多少秒，用于给"每日计数"设过期时间 */
    private long secondsToEndOfDay() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.LocalDateTime end = now.toLocalDate().plusDays(1).atStartOfDay();
        return java.time.Duration.between(now, end).getSeconds();
    }
}
