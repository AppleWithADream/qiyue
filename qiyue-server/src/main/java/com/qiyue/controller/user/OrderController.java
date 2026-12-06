package com.qiyue.controller.user;

import com.qiyue.common.context.BaseContext;
import com.qiyue.common.result.Result;
import com.qiyue.model.dto.RentOrderDTO;
import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.DepositLog;
import com.qiyue.model.vo.OrderSubmitVO;
import com.qiyue.model.vo.OrderVO;
import com.qiyue.service.DepositService;
import com.qiyue.service.OrderService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 会员端 · 订单
 */
@Slf4j
@Api(tags = "会员端-订单")
@RestController
@RequestMapping("/user/order")
@RequiredArgsConstructor
public class OrderController {
    // 订单服务
    private final OrderService orderService;
    // 押金服务
    private final DepositService depositService;

    /**
     * 创建租赁订单
     *
     * @param dto 下单参数
     * @return 订单信息
     */
    @ApiOperation("下单（核心：抢占档期，冲突时只会有一个人成功）")
    @PostMapping("/submit")
    public Result<OrderSubmitVO> submit(@RequestBody RentOrderDTO dto) {
        //从ThreadLocal取当前会员id
        Long memberId = BaseContext.getMemberId();
        return Result.success(orderService.submit(dto, memberId));
    }

    /**
     * 模拟支付
     *
     * @param orderId 订单id
     * @return 空
     */
    @ApiOperation("模拟支付（扣租金 + 冻结押金）")
    @PostMapping("/pay/{orderId}")
    public Result<Void> pay(@PathVariable Long orderId) {
        // 从ThreadLocal取当前会员id
        Long memberId = BaseContext.getMemberId();
        orderService.pay(orderId, memberId);
        return Result.success();
    }

    /**
     * 申请归还
     *
     * @param orderId 订单id
     * @return 空
     */
    @ApiOperation("申请归还（订单转待验收）")
    @PostMapping("/return/{orderId}")
    public Result<Void> applyReturn(@PathVariable Long orderId) {
        Long memberId = BaseContext.getMemberId();
        orderService.applyReturn(orderId, memberId);
        return Result.success();
    }

    /**
     * 查询我的订单列表
     *
     * @param status 状态，不传查全部
     * @return 订单列表
     */
    @ApiOperation("查询我的订单列表")
    @GetMapping("/list")
    public Result<List<OrderVO>> list(@RequestParam(required = false) Integer status) {
        Long memberId = BaseContext.getMemberId();
        return Result.success(orderService.listMyOrders(memberId, status));
    }

    /**
     * 查询订单详情
     *
     * @param orderId 订单id
     * @return 订单详情
     */
    @ApiOperation("查询订单详情")
    @GetMapping("/{orderId}")
    public Result<OrderVO> detail(@PathVariable Long orderId) {
        Long memberId = BaseContext.getMemberId();
        return Result.success(orderService.getDetail(orderId, memberId));
    }

    /**
     * 查询订单的押金信息
     *
     * @param orderId 订单id
     * @return 押金记录
     */
    @ApiOperation("查询订单押金")
    @GetMapping("/{orderId}/deposit")
    public Result<Deposit> deposit(@PathVariable Long orderId) {
        Long memberId = BaseContext.getMemberId();
        //先校验订单归属，再查押金
        orderService.getDetail(orderId, memberId);
        return Result.success(depositService.getByOrderId(orderId));
    }

    /**
     * 查询订单的押金流水
     *
     * @param orderId 订单id
     * @return 流水列表
     */
    @ApiOperation("查询押金流水")
    @GetMapping("/{orderId}/deposit/logs")
    public Result<List<DepositLog>> depositLogs(@PathVariable Long orderId) {
        Long memberId = BaseContext.getMemberId();
        orderService.getDetail(orderId, memberId);
        return Result.success(depositService.listLogs(orderId));
    }
}
