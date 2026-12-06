package com.qiyue.model.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 新增/修改装备型号的入参
 */
@Data
public class ItemModelDTO {

    /** 型号id，修改时必填，新增时不用传 */
    private Long id;

    /** 型号名称，如"佳能 A7M4" */
    private String name;

    /** 品牌 */
    private String brand;

    /** 日租金（元/天） */
    private BigDecimal dayPrice;

    /** 押金（元） */
    private BigDecimal depositAmount;

    /** 描述 */
    private String description;

    /** 图片地址 */
    private String image;

    /** 上架状态：1上架 0下架 */
    private Integer status;
}
