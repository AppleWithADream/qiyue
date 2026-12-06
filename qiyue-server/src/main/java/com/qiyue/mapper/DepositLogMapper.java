package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.DepositLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 押金流水 Mapper。
 * <p>插入走 {@code BaseMapper.insert}，靠 {@code idempotent_key} 唯一索引实现幂等。
 */
@Mapper
public interface DepositLogMapper extends BaseMapper<DepositLog> {

    /**
     * 按订单查全部流水（对账、详情页都用它）。
     */
    @Select("SELECT * FROM deposit_log WHERE order_id = #{orderId} ORDER BY id")
    List<DepositLog> listByOrder(@Param("orderId") Long orderId);
}
