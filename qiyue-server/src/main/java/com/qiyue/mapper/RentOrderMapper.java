package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.RentOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租赁订单 Mapper。
 */
@Mapper
public interface RentOrderMapper extends BaseMapper<RentOrder> {

    /**
     * 查"待支付且已超时"的订单（用于超时取消的兜底扫描）。
     * <p>正常情况下超时取消由 MQ 延迟消息触发；这个方法只是兜底。
     */
    @Select("SELECT * FROM rent_order WHERE status = 1 AND create_time < #{deadline}")
    List<RentOrder> listTimeoutUnpaid(@Param("deadline") LocalDateTime deadline);

    /**
     * 查已支付但还没取件的订单（取件前用户可申请取消）。
     */
    @Select("SELECT * FROM rent_order WHERE member_id = #{memberId} AND status = 2 ORDER BY id DESC")
    List<RentOrder> listPaidByMember(@Param("memberId") Long memberId);
}
