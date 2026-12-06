package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 争议工单（有损坏、有扯皮时才产生）。
 * <p>状态说明（第三套状态机）：
 * <pre>
 * 1 待定责 ──商家提出索赔──> 2 协商中 ──双方达成一致──> 3 已结案
 * </pre>
 * <p><b>铁规则 R2</b>：押金要扣减之前，如果存在工单，工单必须先到 3 已结案。
 * <p><b>铁规则 R3</b>：工单到 3 已结案之后，押金必须跟着变（不能结案了钱还冻着）。
 */
@Data
@TableName("dispute")
public class Dispute {

    // ---------- 工单状态常量 ----------
    public static final int PENDING = 1;
    public static final int NEGOTIATING = 2;
    public static final int CLOSED = 3;

    // ---------- 工单类型 ----------
    // 损坏
    public static final int TYPE_DAMAGE = 1;
    // 逾期
    public static final int TYPE_OVERDUE = 2;
    // 其他
    public static final int TYPE_OTHER = 3;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对应订单 */
    private Long orderId;

    /** 类型：1 损坏 / 2 逾期 / 3 其他 */
    private Integer type;

    /** 商家索赔金额 */
    private BigDecimal claimAmount;

    /** 双方最终同意的金额 */
    private BigDecimal agreeAmount;

    /** 状态：1 待定责 / 2 协商中 / 3 已结案 */
    private Integer status;

    /** 问题描述（如"镜头有明显划痕"） */
    private String description;

    /** 结案结果说明 */
    private String result;

    private LocalDateTime createTime;
    private LocalDateTime closeTime;
    private LocalDateTime updateTime;
}
