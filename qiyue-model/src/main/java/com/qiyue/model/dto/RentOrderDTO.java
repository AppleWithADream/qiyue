package com.qiyue.model.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 创建租赁订单的入参
 */
@Data
public class RentOrderDTO {

    /** 租哪台机器 */
    private Long itemId;

    /** 起始日（含） */
    private LocalDate startDate;

    /** 结束日（不含） */
    private LocalDate endDate;

    /** 备注 */
    private String remark;
}
