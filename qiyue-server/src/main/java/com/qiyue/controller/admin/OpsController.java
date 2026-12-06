package com.qiyue.controller.admin;

import com.qiyue.common.result.Result;
import com.qiyue.task.OverdueScanTask;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家端 · 运维接口
 * 手动触发定时任务，用于验证和紧急补算
 */
@Slf4j
@Api(tags = "商家端-运维")
@RestController
@RequestMapping("/admin/ops")
@RequiredArgsConstructor
public class OpsController {

    private final OverdueScanTask overdueScanTask;

    /**
     * 手动触发逾期扫描
     * 正常是每天凌晨 2 点自动跑，这里是手动补算
     *
     * @return 空
     */
    @ApiOperation("手动触发逾期扫描（正常每天2点自动跑）")
    @PostMapping("/scan-overdue")
    public Result<Void> scanOverdue() {
        overdueScanTask.scanOverdue();
        return Result.success();
    }

    /**
     * 手动触发超时未支付扫描
     * 正常是每天凌晨 3 点自动跑
     *
     * @return 空
     */
    @ApiOperation("手动触发超时未支付扫描（正常每天3点自动跑）")
    @PostMapping("/scan-timeout")
    public Result<Void> scanTimeout() {
        overdueScanTask.scanTimeoutUnpaid();
        return Result.success();
    }
}
