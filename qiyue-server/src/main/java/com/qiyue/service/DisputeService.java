package com.qiyue.service;

import com.qiyue.model.dto.DisputeDealDTO;
import com.qiyue.model.entity.Dispute;

import java.math.BigDecimal;

/**
 * 争议工单服务
 *
 * 三套状态机互相牵制的落地点：
 *   R2 押金要扣减前，有工单必须已结案
 *   R3 工单结案后，押金必须跟着变
 */
public interface DisputeService {

    /**
     * 创建工单（验收发现损坏时调用）
     *
     * @param orderId     订单id
     * @param type        类型：1损坏 2逾期 3其他
     * @param claimAmount 商家索赔金额
     * @param description 问题描述
     * @return 工单id
     */
    Long create(Long orderId, Integer type, BigDecimal claimAmount, String description);

    /**
     * 按订单查未结案的工单
     *
     * @param orderId 订单id
     * @return 工单，没有返回 null
     */
    Dispute getUnclosed(Long orderId);

    /**
     * 按id查工单
     *
     * @param id 工单id
     * @return 工单
     */
    Dispute getById(Long id);

    /**
     * 处理工单：双方达成一致，结案
     * 结案后会自动触发押金扣减（R3 规则）
     *
     * @param dto 结案参数
     */
    void close(DisputeDealDTO dto);
}
