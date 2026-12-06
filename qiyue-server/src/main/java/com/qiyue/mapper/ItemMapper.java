package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.Item;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 装备实例 Mapper。
 */
@Mapper
public interface ItemMapper extends BaseMapper<Item> {

    /**
     * 查某个型号下的所有可租实例。
     * <p>"可租"指实物状态为 1（可租），不管档期占没占——
     * 档期占用要看 {@code booking_day}。
     */
    @Select("SELECT * FROM item WHERE model_id = #{modelId} AND status = 1 ORDER BY id")
    List<Item> listAvailableByModel(@Param("modelId") Long modelId);
}
