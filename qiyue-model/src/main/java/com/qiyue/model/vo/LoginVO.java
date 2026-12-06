package com.qiyue.model.vo;

import lombok.Data;

/**
 * 登录成功后返回。
 * <p>商家端和会员端都用这个结构，只是 token 的生成方式不同。
 */
@Data
public class LoginVO {
    /** 登录令牌 */
    private String token;
    /** 用户 id（商家 id 或会员 id，看哪一端） */
    private Long id;
    /** 名称（商家 = 店名，会员 = 昵称） */
    private String name;
}
