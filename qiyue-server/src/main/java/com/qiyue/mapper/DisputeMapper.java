package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.Dispute;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 争议工单 Mapper。
 */
@Mapper
public interface DisputeMapper extends BaseMapper<Dispute> {

    /**
     * 按订单查"未结案"的工单。
     * <p>R2 规则要用：押金扣减前必须确认没有未结案的工单。
     */
    @Select("SELECT * FROM dispute WHERE order_id = #{orderId} AND status <> 3")
    Dispute getUnclosedByOrderId(@Param("orderId") Long orderId);
}
