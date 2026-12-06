package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 档期占用（按天拆）。
 * <p><b>这是整个项目最核心的一张表。</b>
 * 一台机器在某一天只能有一行，靠唯一索引 {@code (item_id, date)} 保证。
 * <p>租 11/15 到 11/18（半开区间 [15, 18)）实际占用 15、16、17 三天，插 3 行。
 * <p><b>为什么这样能防超订</b>：两个请求同时下单，都要插 (机器A, 11/15)，
 * 数据库唯一索引只让一个成功，另一个直接抛 DuplicateKeyException。
 * 不需要加锁、不需要提前查，数据库自己挡住了。
 */
@Data
@TableName("booking_day")
public class BookingDay {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 哪台机器 */
    private Long itemId;

    /** 哪一天 */
    private LocalDate date;

    /** 被哪个订单占了（未占时为 null） */
    private Long orderId;

    /** 状态：1 已占 / 0 空闲（当前设计是"占用了才插行"，正常不会有空闲行） */
    private Integer status;

    private LocalDateTime createTime;
}
