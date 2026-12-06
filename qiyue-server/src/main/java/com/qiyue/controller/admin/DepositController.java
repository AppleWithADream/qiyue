package com.qiyue.controller.admin;

import com.qiyue.common.result.Result;
import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.DepositLog;
import com.qiyue.service.DepositService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商家端 · 押金管理
 * 归还验收时由商家操作：押金全额解冻 或 扣减后解冻
 */
@Slf4j
@Api(tags = "商家端-押金管理")
@RestController
@RequestMapping("/admin/deposit")
@RequiredArgsConstructor
public class DepositController {

    private final DepositService depositService;

    /**
     * 查询订单押金
     *
     * @param orderId 订单id
     * @return 押金记录
     */
    @ApiOperation("查询订单押金")
    @GetMapping("/{orderId}")
    public Result<Deposit> get(@PathVariable Long orderId) {
        return Result.success(depositService.getByOrderId(orderId));
    }

    /**
     * 查询押金流水
     *
     * @param orderId 订单id
     * @return 流水列表
     */
    @ApiOperation("查询押金流水")
    @GetMapping("/{orderId}/logs")
    public Result<List<DepositLog>> logs(@PathVariable Long orderId) {
        return Result.success(depositService.listLogs(orderId));
    }

    /**
     * 全额解冻押金（验收完好）
     *
     * @param orderId 订单id
     * @param remark  备注
     * @return 空
     */
    @ApiOperation("全额解冻押金（验收完好）")
    @PostMapping("/{orderId}/unfreeze")
    public Result<Void> unfreeze(@PathVariable Long orderId,
                                 @RequestParam(required = false) String remark) {
        depositService.unfreezeAll(orderId, remark == null ? "归还验收完好，全额退还" : remark);
        return Result.success();
    }

    /**
     * 扣减压金并解冻剩余（验收有损坏）
     *
     * @param orderId 订单id
     * @param deduct  扣减金额
     * @param reason  扣减原因
     * @return 空
     */
    @ApiOperation("扣减压金并退回剩余（验收有损坏）")
    @PostMapping("/{orderId}/deduct")
    public Result<Void> deduct(@PathVariable Long orderId,
                               @RequestParam BigDecimal deduct,
                               @RequestParam(required = false) String reason) {
        depositService.deductAndUnfreeze(orderId, deduct,
                reason == null ? "归还验收有损坏" : reason);
        return Result.success();
    }
}
