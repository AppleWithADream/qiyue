package com.qiyue.service;

import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.DepositLog;

import java.math.BigDecimal;
import java.util.List;

/**
 * 押金服务：账本、流水、幂等
 *
 * 三条铁规则（面试必问）：
 *   R1 订单转"已完成"前，押金必须已结算
 *   R2 押金要扣减前，有工单必须已结案
 *   R3 工单结案后，押金必须跟着变
 */
public interface DepositService {

    /**
     * 创建押金记录（下单时调用，状态=未冻结）
     *
     * @param orderId 订单id
     * @param amount  押金金额
     * @return 押金id
     */
    Long create(Long orderId, BigDecimal amount);

    /**
     * 冻结押金（支付成功时调用）
     *
     * @param orderId 订单id
     */
    void freeze(Long orderId);

    /**
     * 解冻押金（验收完好时调用，全额退回）
     *
     * @param orderId 订单id
     * @param remark  备注
     */
    void unfreezeAll(Long orderId, String remark);

    /**
     * 扣减压金并解冻剩余（验收有损坏时调用）
     *
     * @param orderId  订单id
     * @param deduct   扣减金额
     * @param reason   扣减原因
     */
    void deductAndUnfreeze(Long orderId, BigDecimal deduct, String reason);

    /**
     * 按订单查押金
     *
     * @param orderId 订单id
     * @return 押金记录
     */
    Deposit getByOrderId(Long orderId);

    /**
     * 按订单查流水
     *
     * @param orderId 订单id
     * @return 流水列表
     */
    List<DepositLog> listLogs(Long orderId);
}
