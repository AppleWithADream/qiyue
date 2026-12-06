package com.qiyue.model.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 下单成功后返回给前端的信息
 */
@Data
public class OrderSubmitVO {

    /** 订单id */
    private Long id;

    /** 订单号 */
    private String orderNo;

    /** 起止日期 */
    private LocalDate startDate;

    private LocalDate endDate;

    /** 租几天 */
    private Integer dayCount;

    /** 租金 */
    private BigDecimal itemAmount;

    /** 押金 */
    private BigDecimal depositAmount;

    /** 合计（租金 + 押金） */
    private BigDecimal totalAmount;

    /** 订单状态 */
    private Integer status;

    /** 下单时间 */
    private LocalDateTime createTime;

    /** 多少分钟内不支付会自动取消 */
    private Integer payTimeoutMinutes;
}
