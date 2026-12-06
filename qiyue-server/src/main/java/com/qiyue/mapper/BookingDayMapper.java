package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.BookingDay;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 档期占用 Mapper —— <b>整个项目的核心表</b>。
 * <p>插入用 {@code BaseMapper.insert}，靠唯一索引 {@code (item_id, date)} 防超订。
 * <p>这里只放"查询"相关的方法。
 */
@Mapper
public interface BookingDayMapper extends BaseMapper<BookingDay> {

    /**
     * 查某台机器在某个区间内已被占用的日期。
     * <p>区间是半开区间 {@code [start, end)}：查 {@code start <= date < end}。
     * <p>调用方：BookingServiceImpl.getCalendar、getModelCalendar。
     *
     * @param itemId 机器 id
     * @param start  起始日（含）
     * @param end    结束日（不含）
     */
    @Select("SELECT * FROM booking_day WHERE item_id = #{itemId} " +
            "AND date >= #{start} AND date < #{end} ORDER BY date")
    List<BookingDay> listByItemAndRange(@Param("itemId") Long itemId,
                                        @Param("start") LocalDate start,
                                        @Param("end") LocalDate end);

    /**
     * 查某个订单占了哪些天。
     * <p>取消订单时要按这个结果逐行释放。
     */
    @Select("SELECT * FROM booking_day WHERE order_id = #{orderId} ORDER BY date")
    List<BookingDay> listByOrder(@Param("orderId") Long orderId);

    /**
     * 查某台机器在某个区间内是否已被占用（只要一条就够判断冲突）。
     * <p>注意：这个查询只用于"提前友好提示"，<b>不能作为防超订的依据</b>。
     * 真正防超订靠插入时的唯一索引。
     */
    @Select("SELECT COUNT(*) FROM booking_day WHERE item_id = #{itemId} " +
            "AND date >= #{start} AND date < #{end}")
    int countOccupied(@Param("itemId") Long itemId,
                      @Param("start") LocalDate start,
                      @Param("end") LocalDate end);
}
