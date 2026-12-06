package com.qiyue.model.dto;

import lombok.Data;

/**
 * 会员验证码登录入参。
 */
@Data
public class MemberLoginDTO {
    /** 手机号 */
    private String phone;
    /** 验证码 */
    private String code;
}
