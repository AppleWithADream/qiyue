package com.qiyue.service;

import com.qiyue.model.dto.ItemDTO;
import com.qiyue.model.dto.ItemModelDTO;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.vo.ItemModelVO;

import java.util.List;

/**
 * 装备服务：型号与实例的管理
 */
public interface ItemService {

    /**
     * 查询本店的型号列表
     *
     * @param shopId 店铺id
     * @return 型号列表（带可租数量）
     */
    List<ItemModelVO> listModels(Long shopId);

    /**
     * 查询型号详情
     *
     * @param id     型号id
     * @param shopId 店铺id（用于校验归属）
     * @return 型号详情
     */
    ItemModel getModel(Long id, Long shopId);

    /**
     * 新增型号
     *
     * @param dto    型号参数
     * @param shopId 店铺id
     * @return 新增后的id
     */
    Long saveModel(ItemModelDTO dto, Long shopId);

    /**
     * 修改型号
     *
     * @param dto    型号参数
     * @param shopId 店铺id
     */
    void updateModel(ItemModelDTO dto, Long shopId);

    /**
     * 删除型号
     * 型号下还有机器时不允许删除
     *
     * @param id     型号id
     * @param shopId 店铺id
     */
    void deleteModel(Long id, Long shopId);

    /**
     * 查询某型号下的机器列表
     *
     * @param modelId 型号id
     * @param shopId  店铺id
     * @return 机器列表
     */
    List<Item> listItems(Long modelId, Long shopId);

    /**
     * 新增机器
     *
     * @param dto    机器参数
     * @param shopId 店铺id
     * @return 新增后的id
     */
    Long saveItem(ItemDTO dto, Long shopId);

    /**
     * 修改机器
     *
     * @param dto    机器参数
     * @param shopId 店铺id
     */
    void updateItem(ItemDTO dto, Long shopId);
}
