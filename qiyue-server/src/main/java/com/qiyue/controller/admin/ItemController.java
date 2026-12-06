package com.qiyue.controller.admin;

import com.qiyue.common.context.BaseContext;
import com.qiyue.common.result.Result;
import com.qiyue.model.dto.ItemDTO;
import com.qiyue.model.dto.ItemModelDTO;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.vo.ItemModelVO;
import com.qiyue.service.ItemService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 商家端 · 装备管理
 */
@Slf4j
@Api(tags = "商家端-装备管理")
@RestController
@RequestMapping("/admin/item")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;

    /**
     * 查询本店型号列表
     * @return 型号列表
     */
    @ApiOperation("查询型号列表")
    @GetMapping("/model/list")
    public Result<List<ItemModelVO>> listModels() {
        //从ThreadLocal取当前商家id
        Long shopId = BaseContext.getShopId();
        return Result.success(itemService.listModels(shopId));
    }

    /**
     * 查询型号详情
     *
     * @param id 型号id
     * @return 型号详情
     */
    @ApiOperation("查询型号详情")
    @GetMapping("/model/{id}")
    public Result<ItemModel> getModel(@PathVariable Long id) {
        Long shopId = BaseContext.getShopId();
        return Result.success(itemService.getModel(id, shopId));
    }

    /**
     * 新增型号
     *
     * @param dto 型号参数
     * @return 新增后的id
     */
    @ApiOperation("新增型号")
    @PostMapping("/model")
    public Result<Long> saveModel(@RequestBody ItemModelDTO dto) {
        //从ThreadLocal取当前商家id
        Long shopId = BaseContext.getShopId();
        return Result.success(itemService.saveModel(dto, shopId));
    }

    /**
     * 修改型号
     *
     * @param dto 型号参数
     */
    @ApiOperation("修改型号")
    @PutMapping("/model")
    public Result<Void> updateModel(@RequestBody ItemModelDTO dto) {
        Long shopId = BaseContext.getShopId();
        itemService.updateModel(dto, shopId);
        return Result.success();
    }

    /**
     * 删除型号
     *
     * @param id 型号id
     */
    @ApiOperation("删除型号")
    @DeleteMapping("/model/{id}")
    public Result<Void> deleteModel(@PathVariable Long id) {
        Long shopId = BaseContext.getShopId();
        itemService.deleteModel(id, shopId);
        return Result.success();
    }

    /**
     * 查询某型号下的机器列表
     *
     * @param modelId 型号id
     * @return 机器列表
     */
    @ApiOperation("查询机器列表")
    @GetMapping("/list")
    public Result<List<Item>> listItems(@RequestParam Long modelId) {
        Long shopId = BaseContext.getShopId();
        return Result.success(itemService.listItems(modelId, shopId));
    }

    /**
     * 新增机器
     *
     * @param dto 机器参数
     * @return 新增后的id
     */
    @ApiOperation("新增机器")
    @PostMapping
    public Result<Long> saveItem(@RequestBody ItemDTO dto) {
        Long shopId = BaseContext.getShopId();
        return Result.success(itemService.saveItem(dto, shopId));
    }

    /**
     * 修改机器
     *
     * @param dto 机器参数
     */
    @ApiOperation("修改机器")
    @PutMapping
    public Result<Void> updateItem(@RequestBody ItemDTO dto) {
        Long shopId = BaseContext.getShopId();
        itemService.updateItem(dto, shopId);
        return Result.success();
    }
}
