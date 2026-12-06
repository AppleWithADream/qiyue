package com.qiyue.model.dto;

import lombok.Data;

/**
 * 商家登录入参。
 */
@Data
public class ShopLoginDTO {
    /** 登录手机号 */
    private String phone;
    /** 密码 */
    private String password;
}
