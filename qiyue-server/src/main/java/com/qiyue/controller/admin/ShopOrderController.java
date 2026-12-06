package com.qiyue.controller.admin;

import com.qiyue.common.context.BaseContext;
import com.qiyue.common.result.Result;
import com.qiyue.model.dto.DisputeDealDTO;
import com.qiyue.model.dto.ReturnCheckDTO;
import com.qiyue.model.entity.Dispute;
import com.qiyue.model.vo.OrderVO;
import com.qiyue.service.DisputeService;
import com.qiyue.service.OrderService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 商家端 · 订单履约
 * 取件、验收、工单处理
 */
@Slf4j
@Api(tags = "商家端-订单履约")
@RestController
@RequestMapping("/admin/order")
@RequiredArgsConstructor
public class ShopOrderController {

    private final OrderService orderService;
    private final DisputeService disputeService;

    /**
     * 查询本店订单列表
     *
     * @param status 状态，不传查全部
     * @return 订单列表
     */
    @ApiOperation("查询本店订单列表")
    @GetMapping("/list")
    public Result<List<OrderVO>> list(@RequestParam(required = false) Integer status) {
        Long shopId = BaseContext.getShopId();
        return Result.success(orderService.listShopOrders(shopId, status));
    }

    /**
     * 确认取件
     *
     * @param orderId 订单id
     * @return 空
     */
    @ApiOperation("确认取件（订单转使用中）")
    @PostMapping("/{orderId}/take")
    public Result<Void> take(@PathVariable Long orderId) {
        Long shopId = BaseContext.getShopId();
        orderService.takeItem(orderId, shopId);
        return Result.success();
    }

    /**
     * 归还验收
     *
     * @param dto 验收参数
     * @return 空
     */
    @ApiOperation("归还验收（完好则完成订单并退押金；损坏则开工单）")
    @PostMapping("/check")
    public Result<Void> check(@RequestBody ReturnCheckDTO dto) {
        Long shopId = BaseContext.getShopId();
        orderService.checkReturn(dto, shopId);
        return Result.success();
    }

    /**
     * 查询订单的未结案工单
     *
     * @param orderId 订单id
     * @return 工单，没有则返回 null
     */
    @ApiOperation("查询订单未结案工单")
    @GetMapping("/{orderId}/dispute")
    public Result<Dispute> getDispute(@PathVariable Long orderId) {
        return Result.success(disputeService.getUnclosed(orderId));
    }

    /**
     * 工单结案
     *
     * @param dto 结案参数
     * @return 空
     */
    @ApiOperation("工单结案（结案后自动扣押金并退剩余）")
    @PostMapping("/dispute/close")
    public Result<Void> closeDispute(@RequestBody DisputeDealDTO dto) {
        disputeService.close(dto);
        return Result.success();
    }
}
