package com.qiyue.model.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 订单详情/列表的展示对象
 */
@Data
public class OrderVO {

    /** 订单id */
    private Long id;

    /** 订单号 */
    private String orderNo;

    /** 机器id */
    private Long itemId;

    /** 机器序列号 */
    private String serialNo;

    /** 型号名称 */
    private String modelName;

    /** 商家id */
    private Long shopId;

    /** 商家名称 */
    private String shopName;

    /** 商家地址（取件用） */
    private String shopAddress;

    /** 起止日期 */
    private LocalDate startDate;

    private LocalDate endDate;

    /** 租几天 */
    private Integer dayCount;

    /** 租金总额 */
    private BigDecimal itemAmount;

    /** 押金额度 */
    private BigDecimal depositAmount;

    /** 逾期费 */
    private BigDecimal overdueFee;

    /** 订单状态 */
    private Integer status;

    /** 订单状态文字（方便前端显示） */
    private String statusText;

    /** 押金状态 */
    private Integer depositStatus;

    /** 取消原因 */
    private String cancelReason;

    /** 备注 */
    private String remark;

    /** 各时间点 */
    private LocalDateTime createTime;

    private LocalDateTime payTime;

    private LocalDateTime takeTime;

    private LocalDateTime returnTime;

    private LocalDateTime finishTime;
}
