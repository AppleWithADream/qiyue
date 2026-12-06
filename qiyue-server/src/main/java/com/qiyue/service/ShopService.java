package com.qiyue.service;

import com.qiyue.model.dto.ShopLoginDTO;
import com.qiyue.model.vo.LoginVO;

/**
 * 商家登录服务。
 */
public interface ShopService {

    /**
     * 商家登录。成功返回 token 和商家信息。
     */
    LoginVO login(ShopLoginDTO dto);

    /**
     * 查商家详情（会员端看"这店在哪取件"要用）。
     */
    com.qiyue.model.entity.Shop getById(Long shopId);
}
