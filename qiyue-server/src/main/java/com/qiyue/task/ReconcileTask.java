package com.qiyue.task;

import com.qiyue.model.vo.ReconcileResultVO;
import com.qiyue.service.ReconcileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 日终对账任务
 *
 * 为什么要用分布式锁：
 *   如果应用部署了多个实例，每个实例的 @Scheduled 都会触发，
 *   同一时刻多个对账任务一起跑，会重复读库、重复报警。
 *   用 Redisson 锁保证同一时刻只有一个实例在执行。
 *
 * 注意：这里 tryLock 传了固定租期 30 分钟，Redisson 的看门狗不会启用
 *   （看门狗只在 leaseTime 传 -1 时才生效）。
 *   对账实测跑不到 30 分钟，固定租期够用；真跑超了锁会自动释放，两个实例可能重叠。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReconcileTask {

    private final ReconcileService reconcileService;
    private final RedissonClient redissonClient;

    /** 分布式锁的 key */
    private static final String LOCK_KEY = "qiyue:lock:reconcile";

    /**
     * 每天 1 点执行三项对账
     *
     * 调用方：Spring 定时任务，cron 0 0 1 * * ?（每天 1:00:00）
     * 用 Redisson 锁保证多实例只有一个在跑：等 0 秒（抢不到直接放弃）、租期 30 分钟（固定，不续期）
     * 只读业务表、只打日志，不改数据；要修数据得走 ReconcileController 手动触发
     * 抢不到锁直接 return，不报错
     */
    @Scheduled(cron = "0 0 1 * * ?")
    public void dailyReconcile() {
        //1、先抢锁，抢不到说明别的实例在跑，直接跳过
        RLock lock = redissonClient.getLock(LOCK_KEY);
        boolean locked = false;
        try {
            locked = lock.tryLock(0, 30, TimeUnit.MINUTES);
            if (!locked) {
                log.info("【日终对账】其他实例正在执行，本实例跳过");
                return;
            }

            log.info("【日终对账】开始");

            //2、三项对账
            ReconcileResultVO depositResult = reconcileService.reconcileDeposit();
            reportIfAbnormal(depositResult);

            ReconcileResultVO bookingResult = reconcileService.reconcileBooking();
            reportIfAbnormal(bookingResult);

            ReconcileResultVO logResult = reconcileService.reconcileDepositLog();
            reportIfAbnormal(logResult);

            //3、汇总
            int totalAbnormal = depositResult.getAbnormalCount()
                    + bookingResult.getAbnormalCount()
                    + logResult.getAbnormalCount();

            if (totalAbnormal == 0) {
                log.info("【日终对账】完成，全部正常");
            } else {
                log.error("【日终对账】完成，发现 {} 条异常，需要人工核查", totalAbnormal);
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("【日终对账】获取锁被中断", e);
        } catch (Exception e) {
            log.error("【日终对账】执行失败", e);
        } finally {
            //4、释放锁（只有自己持有才释放）
            if (locked && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 有异常就报警
     * 真实环境应该发邮件/钉钉/企业微信，这里只打错误日志
     *
     * @param result 对账结果
     */
    private void reportIfAbnormal(ReconcileResultVO result) {
        if (result.getHealthy()) {
            return;
        }
        log.error("【对账异常】{}: 共 {} 条", result.getCheckName(), result.getAbnormalCount());
        for (String detail : result.getDetails()) {
            log.error("  - {}", detail);
        }
    }
}
