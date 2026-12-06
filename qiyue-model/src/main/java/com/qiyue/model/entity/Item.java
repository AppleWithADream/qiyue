package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 装备实例（一台具体的机器）。
 * <p>同一个型号下可以有多台设备，每台有自己的序列号、成色和出租状态。
 */
@Data
@TableName("item")
public class Item {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属型号 */
    private Long modelId;

    /** 所属店铺（冗余存一份，方便按店查，不用连表） */
    private Long shopId;

    /** 序列号（一台机器一个，唯一） */
    private String serialNo;

    /** 成色：1 全新 / 2 良好 / 3 一般 / 4 有瑕疵 */
    private Integer itemCondition;

    /**
     * 装备状态：1 可租 / 2 维修中 / 3 停租
     * <p>注意：这是"实物状态"，与档期占用无关。
     * 可租的机器也可能在某天被订走，那看 {@link BookingDay}。
     */
    private Integer status;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
