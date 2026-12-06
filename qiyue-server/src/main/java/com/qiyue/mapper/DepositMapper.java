package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.Deposit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 押金 Mapper。
 */
@Mapper
public interface DepositMapper extends BaseMapper<Deposit> {

    /**
     * 按订单查押金（一单只有一笔，所以返回单个）。
     */
    @Select("SELECT * FROM deposit WHERE order_id = #{orderId}")
    Deposit getByOrderId(@Param("orderId") Long orderId);

    /**
     * 查"账不平"的押金记录，用于日终对账。
     * <p>逻辑：三个金额之和必须等于总额，不等就是有 bug。
     * <p>注意 MySQL 里 decimal 相加可能有精度误差，这里用 {@code <>} 比较整体值，
     * 实际生产建议留容差（如 0.01），本项目精度有限，先严格比较。
     */
    @Select("SELECT * FROM deposit WHERE frozen_amount + deducted_amount + refunded_amount <> amount")
    List<Deposit> listUnbalanced();
}
