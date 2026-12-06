package com.qiyue.service;

import com.qiyue.model.dto.MemberLoginDTO;
import com.qiyue.model.entity.Member;
import com.qiyue.model.vo.LoginVO;

/**
 * 会员服务。
 */
public interface MemberService {

    /**
     * 发送验证码（模拟，不发真短信），返回验证码本身方便调试。
     */
    String sendCode(String phone);

    /**
     * 验证码登录。手机号不存在则自动注册。
     */
    LoginVO login(MemberLoginDTO dto);

    /**
     * 按手机号查会员（不存在返回 null）。
     */
    Member getByPhone(String phone);

    /**
     * 取当前登录的会员（Redis 里的登录态）。
     */
    Member getByToken(String token);

    /**
     * 退出登录，删掉 Redis 里的登录态。
     */
    void logout(String token);
}
