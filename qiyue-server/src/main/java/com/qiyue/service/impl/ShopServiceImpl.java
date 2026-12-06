package com.qiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.exception.BizException;
import com.qiyue.common.util.JwtUtil;
import com.qiyue.common.util.PasswordUtil;
import com.qiyue.config.QiyueProperties;
import com.qiyue.mapper.ShopMapper;
import com.qiyue.model.dto.ShopLoginDTO;
import com.qiyue.model.entity.Shop;
import com.qiyue.model.vo.LoginVO;
import com.qiyue.service.ShopService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 商家登录服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopServiceImpl implements ShopService {

    private final ShopMapper shopMapper;
    private final QiyueProperties properties;

    /**
     * 商家登录
     *
     * 调用方：ShopController.login，POST /admin/login，请求体 JSON 反序列化成 dto
     * 只读 shop 表，不写库；JWT 是无状态的，服务端不留任何记录
     * 失败只抛 BizException，由 GlobalExceptionHandler 转成 Result.fail，不留脏数据
     *
     * @param dto 手机号 + 密码；来自请求体 @RequestBody ShopLoginDTO，字段 phone、password，都是 String
     * @return 登录令牌与商家信息；token 是 JWT 字符串，id/name 来自 shop 表
     */
    @Override
    public LoginVO login(ShopLoginDTO dto) {
        //1、校验参数
        if (dto.getPhone() == null || dto.getPassword() == null) {
            throw new BizException("手机号或密码不能为空");
        }

        //2、按手机号查商家
        Shop shop = shopMapper.selectOne(
                Wrappers.<Shop>lambdaQuery().eq(Shop::getPhone, dto.getPhone()));

        //3、校验账号和密码
        //  账号不存在、密码错误统一返回一句话，不区分——防止别人拿错误信息试探哪些手机号注册过
        if (shop == null || !PasswordUtil.matches(dto.getPassword(), shop.getPassword())) {
            throw new BizException("账号或密码错误");
        }

        //4、校验店铺状态
        if (shop.getStatus() != null && shop.getStatus() == 0) {
            throw new BizException("店铺已停业，无法登录");
        }

        //5、生成jwt令牌
        String token = JwtUtil.createToken(
                properties.getJwt().getSecretKey(),
                properties.getJwt().getTtlMinutes() * 60 * 1000,
                shop.getId());
        log.info("商家登录成功：shopId={}, name={}", shop.getId(), shop.getName());

        //6、封装返回结果
        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setId(shop.getId());
        vo.setName(shop.getName());
        return vo;
    }

    /**
     * 根据id查商家
     *
     * @param shopId 商家id
     * @return 商家信息
     */
    @Override
    public Shop getById(Long shopId) {
        return shopMapper.selectById(shopId);
    }
}
