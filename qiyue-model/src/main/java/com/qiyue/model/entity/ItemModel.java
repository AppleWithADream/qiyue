package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 装备型号（如索尼 A7M4）。
 * <p>同一型号共享日租金和押金等信息，具体设备见 {@link Item}。
 */
@Data
@TableName("item_model")
public class ItemModel {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属店铺 */
    private Long shopId;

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

    /** 上架状态：1 上架 / 0 下架 */
    private Integer status;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
