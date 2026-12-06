package com.qiyue.model.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 归还验收的入参（商家操作）
 */
@Data
public class ReturnCheckDTO {

    /** 订单id */
    private Long orderId;

    /** 验收结论：1 完好 / 2 有损坏 */
    private Integer result;

    /** 损坏描述（有损坏时填） */
    private String damageDesc;

    /** 商家索赔金额（有损坏时填） */
    private BigDecimal claimAmount;

    /** 验收照片 */
    private String photo;
}
