package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 押金（一单一笔）。
 * <p>状态说明（第二套状态机）：
 * <pre>
 * 1 未冻结 ──支付成功──> 2 冻结中 ──验收完好──> 3 已解冻
 *                            │
 *                            └──有损坏──> 4 已扣减 ──> 3 已解冻（剩余部分退回）
 * </pre>
 * <p><b>恒定校验（对账的核心）</b>：
 * {@code frozenAmount + deductedAmount + refundedAmount = amount}
 * 这个等式不成立就是有 bug，日终对账任务会报警。
 * <p><b>当前实现方式</b>：三个金额字段各记一个数，而不是只记"余额"——
 * 这样任何时候都能一眼看出钱处于哪三种状态，不用去算。
 */
@Data
@TableName("deposit")
public class Deposit {

    // ---------- 押金状态常量 ----------
    public static final int NOT_FROZEN = 1;
    public static final int FROZEN = 2;
    public static final int REFUNDED = 3;
    public static final int DEDUCTED = 4;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对应订单（一单一条，唯一） */
    private Long orderId;

    /** 押金总额，如 500 */
    private BigDecimal amount;

    /** 当前还冻着的额度 */
    private BigDecimal frozenAmount;

    /** 已扣减的额度 */
    private BigDecimal deductedAmount;

    /** 已退回的额度 */
    private BigDecimal refundedAmount;

    /** 押金状态，见上面的常量 */
    private Integer status;

    /** 冻结时间 */
    private LocalDateTime freezeTime;
    /** 结算时间（解冻或扣减完成） */
    private LocalDateTime settleTime;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
