package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商家（出租方）。
 * <p>商家持有出租设备。型号和设备都记录所属门店。
 */
@Data
@TableName("shop")
public class Shop {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 店名 */
    private String name;

    /** 登录手机号 */
    private String phone;

    /** 密码（BCrypt 加密后存，不存明文） */
    private String password;

    /** 取件地址（租赁必须有，用户要知道去哪拿设备） */
    private String address;

    /** 联系电话（可与登录手机号不同） */
    private String contactPhone;

    /** 店铺介绍 */
    private String description;

    /** 营业时间，如 "09:00-21:00"。只存不校验（已决定不做营业时间校验） */
    private String businessHours;

    /** 营业状态：1 营业 / 0 停业 */
    private Integer status;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
