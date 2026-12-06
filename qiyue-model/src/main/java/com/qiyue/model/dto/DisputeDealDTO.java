package com.qiyue.model.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 争议工单处理的入参
 */
@Data
public class DisputeDealDTO {

    /** 工单id */
    private Long id;

    /** 双方同意的金额 */
    private BigDecimal agreeAmount;

    /** 结案说明 */
    private String result;
}
