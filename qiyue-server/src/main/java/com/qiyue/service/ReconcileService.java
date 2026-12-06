package com.qiyue.service;

import com.qiyue.model.vo.ReconcileResultVO;

/**
 * 对账服务
 *
 * 对账是整个项目的"最后一道防线"：
 *   前面的幂等、事务、补偿都是为了"不出错"，
 *   但对账是为了"出错了能发现"。
 */
public interface ReconcileService {

    /**
     * 押金账平对账
     * 检查：frozen + deducted + refunded 是否等于 amount
     *
     * @return 对账结果
     */
    ReconcileResultVO reconcileDeposit();

    /**
     * 订单与档期一致性对账
     * 检查：已取消/已完成的订单，是否还占着档期
     *
     * @return 对账结果
     */
    ReconcileResultVO reconcileBooking();

    /**
     * 流水与押金余额对账
     * 检查：流水加总是否等于押金的三个金额
     *
     * @return 对账结果
     */
    ReconcileResultVO reconcileDepositLog();
}
