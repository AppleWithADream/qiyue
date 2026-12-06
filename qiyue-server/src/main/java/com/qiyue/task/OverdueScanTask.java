package com.qiyue.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.mapper.RentOrderMapper;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 逾期兜底扫描任务
 *
 * 为什么需要这个：
 *   MQ 延迟消息能准时触发逾期检测，但消息可能丢——
 *   比如 Broker 磁盘满、消息被误删、队列配置被改。
 *   消息丢了，那个订单就永远不会被标记逾期，押金也永远不会被扣。
 *
 * 所以设计成"MQ 为主、定时兜底"：
 *   MQ 负责准时（到点立刻算）
 *   定时任务负责兜住（每天扫一遍，漏掉的补上）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OverdueScanTask {

    private final RentOrderMapper rentOrderMapper;
    private final OrderService orderService;

    /**
     * 每天 2 点扫描还在使用、已经过了应还日期的订单，是 MQ 逾期检测的兜底
     *
     * 调用方：Spring 定时任务，cron 0 0 2 * * ?（每天 2:00:00）
     * 查 rent_order 里 status=使用中 且 end_date 小于今天的订单，逐个调 calcAndSaveOverdueFee
     * 不区分算没算过：算过的也会再算一遍，逾期天数按当天重新数，订单没还金额就继续涨
     * 单条失败只记日志，不中断整批
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void scanOverdue() {
        log.info("【逾期兜底扫描】开始");

        //1、查所有"使用中"且已过应归还日期的订单
        LocalDate today = LocalDate.now();
        List<RentOrder> overdueOrders = rentOrderMapper.selectList(
                Wrappers.<RentOrder>lambdaQuery()
                        .eq(RentOrder::getStatus, RentOrder.IN_USE)
                        .lt(RentOrder::getEndDate, today));

        if (overdueOrders.isEmpty()) {
            log.info("【逾期兜底扫描】没有逾期订单");
            return;
        }

        //2、逐个补算逾期费
        int count = 0;
        for (RentOrder order : overdueOrders) {
            try {
                orderService.calcAndSaveOverdueFee(order.getId());
                count++;
            } catch (Exception e) {
                //  单个订单失败不影响其他订单
                log.error("逾期费计算失败：orderId={}", order.getId(), e);
            }
        }

        log.info("【逾期兜底扫描】完成，处理 {} 单", count);
    }

    /**
     * 每天 3 点扫描待支付但已超时的订单，是超时取消的兜底
     *
     * 调用方：Spring 定时任务，cron 0 0 3 * * ?（每天 3:00:00）
     * 查创建超过 30 分钟还是 status=待支付 的订单，逐个调 handleTimeout，
     *   和 MQ 消费者走的是同一个方法，所以 CAS 抢状态、释放档期、作废押金都复用
     * 单条失败只记日志，不中断整批
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void scanTimeoutUnpaid() {
        log.info("【超时未支付兜底扫描】开始");

        //1、查所有"待支付"且创建超过 30 分钟的订单
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(30);
        List<RentOrder> orders = rentOrderMapper.listTimeoutUnpaid(deadline);

        if (orders.isEmpty()) {
            log.info("【超时未支付兜底扫描】没有需要处理的订单");
            return;
        }

        //2、逐个取消
        int count = 0;
        for (RentOrder order : orders) {
            try {
                orderService.handleTimeout(order.getId());
                count++;
            } catch (Exception e) {
                log.error("超时订单取消失败：orderId={}", order.getId(), e);
            }
        }

        log.info("【超时未支付兜底扫描】完成，处理 {} 单", count);
    }
}
