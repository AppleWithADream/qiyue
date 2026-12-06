package com.qiyue.controller.admin;

import com.qiyue.common.result.Result;
import com.qiyue.model.vo.ReconcileResultVO;
import com.qiyue.service.HotModelService;
import com.qiyue.service.ReconcileService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 商家端 · 对账与运维
 *
 * 对账正常每天凌晨 1 点自动跑，这些接口是手动触发，
 * 用于验证和紧急排查。
 */
@Slf4j
@Api(tags = "商家端-对账")
@RestController
@RequestMapping("/admin/reconcile")
@RequiredArgsConstructor
public class ReconcileController {

    private final ReconcileService reconcileService;
    private final HotModelService hotModelService;

    /**
     * 押金账平对账
     *
     * @return 对账结果
     */
    @ApiOperation("押金账平对账（检查三个金额之和是否等于总额）")
    @GetMapping("/deposit")
    public Result<ReconcileResultVO> reconcileDeposit() {
        return Result.success(reconcileService.reconcileDeposit());
    }

    /**
     * 订单与档期一致性对账
     *
     * @return 对账结果
     */
    @ApiOperation("订单与档期一致性对账（检查已取消/已完成订单是否还占档期）")
    @GetMapping("/booking")
    public Result<ReconcileResultVO> reconcileBooking() {
        return Result.success(reconcileService.reconcileBooking());
    }

    /**
     * 流水与押金余额对账
     *
     * @return 对账结果
     */
    @ApiOperation("流水与押金余额对账（检查流水加总是否与余额一致）")
    @GetMapping("/deposit-log")
    public Result<ReconcileResultVO> reconcileDepositLog() {
        return Result.success(reconcileService.reconcileDepositLog());
    }

    /**
     * 重建热租榜
     *
     * @return 空
     */
    @ApiOperation("重建热租榜（从历史订单重新统计）")
    @PostMapping("/rebuild-hot")
    public Result<Void> rebuildHot() {
        hotModelService.rebuild();
        return Result.success();
    }
}
