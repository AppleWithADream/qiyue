package com.qiyue.model.vo;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 可租日历的展示对象
 * 给会员看"这台机器这段时间哪几天有空、哪几天被占了"
 */
@Data
public class CalendarVO {

    /** 机器id */
    private Long itemId;

    /** 序列号，方便前端显示是"哪台具体的机器" */
    private String serialNo;

    /** 型号名称 */
    private String modelName;

    /** 查询的起止日期（半开区间 [start, end)） */
    private LocalDate start;

    private LocalDate end;

    /** 可租的日期列表 */
    private List<LocalDate> availableDates;

    /** 已被占用的日期列表 */
    private List<LocalDate> occupiedDates;

    /** 整个区间是否全部可租 */
    private Boolean allAvailable;

    /** 区间内可租的天数 */
    private Integer availableDays;
}
