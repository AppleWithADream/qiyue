package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 押金流水（每一笔变动一行，像存折）。
 * <p><b>为什么要有这张表</b>：光有 {@link Deposit} 的余额，你不知道这 500 是怎么来的、
 * 中间扣过没有。有流水，才能追溯、对账、出报表。
 * <p><b>幂等键是关键</b>：解冻消息重投时，没有幂等键会退两次钱；
 * 有幂等键，第二次直接被唯一索引挡住。
 */
@Data
@TableName("deposit_log")
public class DepositLog {

    // ---------- 流水类型 ----------
    public static final int FREEZE = 1;
    public static final int UNFREEZE = 2;
    public static final int DEDUCT = 3;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 属于哪笔押金 */
    private Long depositId;

    /** 对应订单（冗余，方便直接按订单查全部流水） */
    private Long orderId;

    /** 类型：1 冻结 / 2 解冻 / 3 扣减 */
    private Integer type;

    /** 这一笔金额 */
    private BigDecimal amount;

    /**
     * 幂等键。
     * <p>格式建议：{@code orderId:type:业务唯一标识}，
     * 例如 {@code 1001:FREEZE} 或 {@code 1001:DEDUCT:dispute9}。
     * <p>数据库上要建唯一索引，重复插入直接报错——这就是幂等的落地方式。
     */
    private String idempotentKey;

    /** 变动后的冻结额度快照（对账时能看每一步之后的状态） */
    private BigDecimal afterFrozen;

    /** 备注，如"归还验收：镜头划痕" */
    private String remark;

    private LocalDateTime createTime;
}
