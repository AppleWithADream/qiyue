package com.qiyue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qiyue.model.entity.Shop;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商家 Mapper。
 * <p>继承 {@code BaseMapper}，单表增删改查不用写 SQL。
 */
@Mapper
public interface ShopMapper extends BaseMapper<Shop> {
}
