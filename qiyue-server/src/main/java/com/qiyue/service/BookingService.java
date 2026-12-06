package com.qiyue.service;

import com.qiyue.model.vo.CalendarVO;
import com.qiyue.model.vo.ItemModelVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 档期服务：可租日历查询
 */
public interface BookingService {

    /**
     * 查询某台机器在某个区间的可租日历
     *
     * @param itemId 机器id
     * @param start  起始日（含）
     * @param end    结束日（不含）
     * @return 日历信息
     */
    CalendarVO getCalendar(Long itemId, LocalDate start, LocalDate end);

    /**
     * 查询某型号下所有机器的可租情况
     * 用于"这个型号还有哪台机器这几天有空"
     *
     * @param modelId 型号id
     * @param start   起始日（含）
     * @param end     结束日（不含）
     * @return 每台机器的日历
     */
    List<CalendarVO> getModelCalendar(Long modelId, LocalDate start, LocalDate end);

    /**
     * 查询首页可租型号列表（带实时可租数量）
     *
     * @param start 起始日（含）
     * @param end   结束日（不含）
     * @return 型号列表
     */
    List<ItemModelVO> listAvailableModels(LocalDate start, LocalDate end);
}
