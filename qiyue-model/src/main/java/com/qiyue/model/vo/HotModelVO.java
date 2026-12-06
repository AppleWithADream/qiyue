package com.qiyue.model.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 热租榜的展示对象
 */
@Data
public class HotModelVO {

    /** 排名，从 1 开始 */
    private Long rank;

    /** 型号id */
    private Long modelId;

    /** 型号名称 */
    private String modelName;

    /** 品牌 */
    private String brand;

    /** 日租金 */
    private BigDecimal dayPrice;

    /** 押金 */
    private BigDecimal depositAmount;

    /** 租赁次数（ZSet 的分数） */
    private Long rentCount;
}
