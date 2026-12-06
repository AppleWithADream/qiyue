package com.qiyue.model.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 装备型号的展示对象
 * 比实体多一个"可租数量"，供列表页显示
 */
@Data
public class ItemModelVO {

    private Long id;

    private String name;

    private String brand;

    private BigDecimal dayPrice;

    private BigDecimal depositAmount;

    private String description;

    private String image;

    private Integer status;

    /** 该型号下可租的机器数量 */
    private Integer availableCount;

    /** 该型号下机器总数 */
    private Integer totalCount;
}
