package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 租赁订单。
 * <p>状态说明（第一套状态机）：
 * <pre>
 * 1 待支付 ──支付──> 2 已支付 ──取件──> 3 使用中 ──归还──> 4 待验收 ──验收通过──> 5 已完成
 *    │                    │
 *    └──超时/取消──> 6 已取消 <──取消──┘
 * </pre>
 * <p><b>铁规则 R1</b>：订单转 5 已完成之前，押金必须已结算（已解冻 或 已扣减）。
 */
@Data
@TableName("rent_order")
public class RentOrder {

    // ---------- 订单状态常量 ----------
    public static final int PENDING_PAY = 1;
    public static final int PAID = 2;
    public static final int IN_USE = 3;
    public static final int PENDING_CHECK = 4;
    public static final int FINISHED = 5;
    public static final int CANCELLED = 6;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（Redis 生成的全局唯一号，展示用） */
    private String orderNo;

    /** 租客 */
    private Long memberId;

    /** 出租商家 */
    private Long shopId;

    /** 租哪台机器 */
    private Long itemId;

    /** 起始日期（含） */
    private LocalDate startDate;

    /** 结束日期（不含）——半开区间 [startDate, endDate) */
    private LocalDate endDate;

    /** 租几天 = endDate - startDate */
    private Integer dayCount;

    /** 租金总额 */
    private BigDecimal itemAmount;

    /** 押金额度（下单时确定，不随验收变化） */
    private BigDecimal depositAmount;

    /** 逾期费（归还时算出来） */
    private BigDecimal overdueFee;

    /** 订单状态，见上面的常量 */
    private Integer status;

    /** 取消原因 */
    private String cancelReason;

    /** 用户备注 */
    private String remark;

    /** 下单时间 */
    private LocalDateTime createTime;
    /** 支付时间 */
    private LocalDateTime payTime;
    /** 取件时间 */
    private LocalDateTime takeTime;
    /** 归还时间 */
    private LocalDateTime returnTime;
    /** 完成时间 */
    private LocalDateTime finishTime;

    private LocalDateTime updateTime;
}
