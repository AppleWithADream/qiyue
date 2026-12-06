package com.qiyue.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.context.BaseContext;
import com.qiyue.common.exception.BizException;
import com.qiyue.common.constant.CacheConstant;
import com.qiyue.util.CacheClient;
import com.qiyue.mapper.ItemMapper;
import com.qiyue.mapper.ItemModelMapper;
import com.qiyue.model.dto.ItemDTO;
import com.qiyue.model.dto.ItemModelDTO;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.vo.ItemModelVO;
import com.qiyue.service.ItemService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 装备服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ItemServiceImpl implements ItemService {

    private final ItemModelMapper itemModelMapper;
    private final ItemMapper itemMapper;
    // 缓存工具
    private final CacheClient cacheClient;

    /**
     * 查询本店的型号列表
     *
     * @param shopId 店铺id
     * @return 型号列表（带可租数量）
     */
    @Override
    public List<ItemModelVO> listModels(Long shopId) {
        //1、查出本店所有型号
        List<ItemModel> models = itemModelMapper.selectList(
                Wrappers.<ItemModel>lambdaQuery()
                        .eq(ItemModel::getShopId, shopId)
                        .orderByDesc(ItemModel::getId));

        //2、逐个补充机器数量
        List<ItemModelVO> result = new ArrayList<>(models.size());
        for (ItemModel model : models) {
            ItemModelVO vo = BeanUtil.copyProperties(model, ItemModelVO.class);
            //2.1、该型号下机器总数
            Long total = itemMapper.selectCount(
                    Wrappers.<Item>lambdaQuery().eq(Item::getModelId, model.getId()));
            //2.2、该型号下可租的机器数（实物状态为1）
            Long available = itemMapper.selectCount(
                    Wrappers.<Item>lambdaQuery()
                            .eq(Item::getModelId, model.getId())
                            .eq(Item::getStatus, 1));
            vo.setTotalCount(total == null ? 0 : total.intValue());
            vo.setAvailableCount(available == null ? 0 : available.intValue());
            result.add(vo);
        }
        return result;
    }

    /**
     * 查询型号详情（带归属校验）
     *
     * 调用方：ItemController.getModel（GET /admin/item/model/{id}）；
     *   另外 listItems、saveItem 也借它做归属校验
     * 读 item_model 表，但先走缓存（queryWithPassThrough，TTL 见 CacheConstant.ITEM_MODEL_TTL_MINUTES）
     * 失败抛 BizException，不改任何数据
     *
     * @param id     型号id，Long；Controller 里来自路径变量 @PathVariable
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()，最终是 AuthInterceptor 解 JWT 写进去的
     * @return 型号实体，可能是缓存反序列化出来的对象
     */
    @Override
    public ItemModel getModel(Long id, Long shopId) {
        //1、按id查型号（走缓存，防穿透）
        //  为什么这里能用缓存：型号详情是典型的"读多写少"，改一次看很多次
        ItemModel model = cacheClient.queryWithPassThrough(
                CacheConstant.ITEM_MODEL_KEY,          // key 前缀
                id,                                    // 型号 id
                ItemModel.class,                       // 反序列化类型
                itemModelMapper::selectById,           // 缓存没有时怎么查库
                CacheConstant.ITEM_MODEL_TTL_MINUTES,  // 基础 TTL，30 分钟
                TimeUnit.MINUTES                       // TTL 单位
        );

        if (model == null) {
            throw new BizException("型号不存在");
        }
        //2、校验是不是自己店的
        if (!model.getShopId().equals(shopId)) {
            throw new BizException("无权操作其他店铺的型号");
        }
        return model;
    }

    /**
     * 新增型号
     *
     * 调用方：ItemController.saveModel（POST /admin/item/model）
     * 只写 item_model 表，不碰缓存
     * 失败都是校验异常，一条数据都不会落库
     *
     * @param dto    型号参数，ItemModelDTO；来自请求体 @RequestBody，字段 name、dayPrice、depositAmount、status
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()
     * @return 新增后的主键id
     */
    @Override
    public Long saveModel(ItemModelDTO dto, Long shopId) {
        //1、校验必填项
        if (dto.getName() == null || dto.getName().isBlank()) {
            throw new BizException("型号名称不能为空");
        }
        if (dto.getDayPrice() == null || dto.getDayPrice().signum() <= 0) {
            throw new BizException("日租金必须大于0");
        }
        if (dto.getDepositAmount() == null || dto.getDepositAmount().signum() < 0) {
            throw new BizException("押金不能为负数");
        }

        //2、组装实体
        ItemModel model = BeanUtil.copyProperties(dto, ItemModel.class);
        model.setId(null);
        model.setShopId(shopId);
        model.setStatus(dto.getStatus() == null ? 1 : dto.getStatus());

        //3、入库
        itemModelMapper.insert(model);
        log.info("新增型号：id={}, name={}, shopId={}", model.getId(), model.getName(), shopId);
        return model.getId();
    }

    /**
     * 修改型号
     *
     * 调用方：ItemController.updateModel（PUT /admin/item/model）
     * 先 getModel 校验归属（这次会读一次缓存），再 update item_model 表，最后删缓存
     * 失败时要注意：updateById 已经成功、删缓存这一步抛异常的话，库里是新值、缓存还是旧值，
     *   会在 TTL 到期前一直读到旧数据。方法没有事务，也没做补偿
     *
     * @param dto    型号参数，ItemModelDTO；来自请求体 @RequestBody，id 必须有
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()
     */
    @Override
    public void updateModel(ItemModelDTO dto, Long shopId) {
        //1、校验id和归属
        if (dto.getId() == null) {
            throw new BizException("型号id不能为空");
        }
        getModel(dto.getId(), shopId);

        // 先把 key 拼好，两次删用同一个变量，避免拼错
        String cacheKey = CacheConstant.ITEM_MODEL_KEY + dto.getId();

        //2、改库前先删一次
        cacheClient.delete(cacheKey);

        //3、组装实体并更新
        ItemModel model = BeanUtil.copyProperties(dto, ItemModel.class);
        model.setShopId(shopId);
        itemModelMapper.updateById(model);

        //4、延迟 500ms，再删一次
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            // 恢复中断标记，别把中断吞掉
            Thread.currentThread().interrupt();
        }
        cacheClient.delete(cacheKey);

        log.info("修改型号：id={}", dto.getId());
    }


    /**
     * 删除型号
     *
     * 调用方：ItemController.deleteModel（DELETE /admin/item/model/{id}）
     * 顺序是：校验归属 → 查这台型号下还有没有机器 → 删 item_model → 删缓存
     * 失败时：型号下还有机器就直接抛异常，什么都不删
     *
     * @param id     型号id，Long；来自路径变量 @PathVariable
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()
     */
    @Override
    public void deleteModel(Long id, Long shopId) {
        //1、校验归属
        getModel(id, shopId);

        //2、型号下还有机器时不允许删除
        Long count = itemMapper.selectCount(
                Wrappers.<Item>lambdaQuery().eq(Item::getModelId, id));
        if (count != null && count > 0) {
            throw new BizException("该型号下还有 " + count + " 台机器，请先删除机器");
        }

        //3、删除
        itemModelMapper.deleteById(id);

        //4、删缓存
        cacheClient.delete(CacheConstant.ITEM_MODEL_KEY + id);

        log.info("删除型号：id={}", id);
    }

    /**
     * 查询某型号下的机器列表
     *
     * @param modelId 型号id
     * @param shopId  店铺id
     * @return 机器列表
     */
    @Override
    public List<Item> listItems(Long modelId, Long shopId) {
        //1、校验型号归属
        getModel(modelId, shopId);

        //2、查机器列表
        return itemMapper.selectList(
                Wrappers.<Item>lambdaQuery()
                        .eq(Item::getModelId, modelId)
                        .orderByAsc(Item::getId));
    }

    /**
     * 新增机器（单台实物）
     *
     * 调用方：ItemController.saveItem（POST /admin/item）
     * 只写 item 表
     * 失败时：型号不属于本店、序列号重复都会抛异常，不落库。
     *   序列号查重是“先查再插”，并发下两个请求可能都查到没有、然后都插进去，
     *   真能挡住它们的是数据库唯一索引（表上建了才有用）
     *
     * @param dto    机器参数，ItemDTO；来自请求体 @RequestBody，字段 modelId、serialNo 等
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()
     * @return 新增后的主键id
     */
    @Override
    public Long saveItem(ItemDTO dto, Long shopId) {
        //1、校验必填项
        if (dto.getModelId() == null) {
            throw new BizException("型号id不能为空");
        }
        if (dto.getSerialNo() == null || dto.getSerialNo().isBlank()) {
            throw new BizException("序列号不能为空");
        }

        //2、校验型号存在且属于本店
        //dto.getModelId() 是型号id
        ItemModel model = getModel(dto.getModelId(), shopId);

        //3、校验序列号不重复
        Long dup = itemMapper.selectCount(
                Wrappers.<Item>lambdaQuery().eq(Item::getSerialNo, dto.getSerialNo()));
        if (dup != null && dup > 0) {
            throw new BizException("序列号已存在：" + dto.getSerialNo());
        }

        //4、组装实体
        Item item = BeanUtil.copyProperties(dto, Item.class);
        item.setId(null);
        item.setModelId(model.getId());
        item.setShopId(shopId);

        //5、入库
        itemMapper.insert(item);
        log.info("新增机器：id={}, serialNo={}, modelId={}", item.getId(), item.getSerialNo(), model.getId());
        return item.getId();
    }

    /**
     * 修改机器
     *
     * 调用方：ItemController.updateItem（PUT /admin/item）
     * 只 update item 表，不动缓存（机器本身没走缓存）
     * 注意 item.setShopId(null)、setModelId(null)：就算请求体里传了这两个字段也不会生效，
     *   防止改机器归属、防止把机器挪到别的型号下面
     *
     * @param dto    机器参数，ItemDTO；来自请求体 @RequestBody，id 必须有
     * @param shopId 当前商家id，Long；来自 BaseContext.getShopId()
     */
    @Override
    public void updateItem(ItemDTO dto, Long shopId) {
        //1、校验id
        if (dto.getId() == null) {
            throw new BizException("装备id不能为空");
        }
        Item exist = itemMapper.selectById(dto.getId());
        if (exist == null) {
            throw new BizException("装备不存在");
        }
        //2、校验归属
        if (!exist.getShopId().equals(shopId)) {
            throw new BizException("无权操作其他店铺的装备");
        }

        //3、组装实体并更新
        Item item = BeanUtil.copyProperties(dto, Item.class);
        item.setShopId(null);
        item.setModelId(null);
        itemMapper.updateById(item);
        log.info("修改装备：id={}", dto.getId());
    }
}
