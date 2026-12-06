package com.qiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.mapper.BookingDayMapper;
import com.qiyue.mapper.DepositLogMapper;
import com.qiyue.mapper.DepositMapper;
import com.qiyue.mapper.RentOrderMapper;
import com.qiyue.model.entity.BookingDay;
import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.DepositLog;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.model.vo.ReconcileResultVO;
import com.qiyue.service.ReconcileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 对账服务：查“代码写错了但没报错”的账
 *
 * 三项检查、涉及四张表（deposit、deposit_log、rent_order、booking_day）：
 *   1.押金内部：frozen + deducted + refunded 必须等于 amount
 *   2.订单和档期：已取消、已完成的订单不该还占着 booking_day
 *   3.流水和余额：冻结流水合计 = 押金总额；解冻 + 扣减 + 仍在冻结 = 押金总额
 *
 * 已知误报：还没冻结的押金（状态常量叫 NOT_FROZEN，值是 1）只有应收额，
 * 冻结、扣减、退回三个字段全是 0。这种记录会被第 1 项和第 3 项都报出来：
 *   第 1 项：0 + 0 + 0 不等于应收额
 *   第 3 项：冻结流水合计 0 也不等于应收额
 * 这是规则本身的问题，不是数据错了。
 *
 * 这三个方法都被 ReconcileController 手动触发，也被 ReconcileTask 每天凌晨 1 点跑一次
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReconcileServiceImpl implements ReconcileService {

    private final DepositMapper depositMapper;
    private final DepositLogMapper depositLogMapper;
    private final RentOrderMapper rentOrderMapper;
    private final BookingDayMapper bookingDayMapper;

    /**
     * 押金账平对账：每条押金记录的三个金额加起来必须等于总额
     * 公式 frozen + deducted + refunded = amount，用的是 compareTo != 0，差一分也记为异常
     *
     * @return 对账结果，类型 ReconcileResultVO，含检查项名、检查条数、异常条数、异常明细
     */
    @Override
    public ReconcileResultVO reconcileDeposit() {
        ReconcileResultVO result = new ReconcileResultVO();
        result.setCheckName("押金账平");

        //1、查出所有押金
        List<Deposit> deposits = depositMapper.selectList(null);
        result.setTotalChecked(deposits.size());

        //2、逐条校验
        for (Deposit d : deposits) {
            //  sum 是这条押金三个金额的合计，BigDecimal 类型：冻结中 + 已扣减 + 已退回
            BigDecimal sum = d.getFrozenAmount()
                    .add(d.getDeductedAmount())
                    .add(d.getRefundedAmount());

            if (sum.compareTo(d.getAmount()) != 0) {
                result.addAbnormal(String.format(
                        "押金id=%d, orderId=%d: 总额=%s, 冻结=%s+扣减=%s+退回=%s=%s, 差额=%s",
                        d.getId(), d.getOrderId(), d.getAmount(),
                        d.getFrozenAmount(), d.getDeductedAmount(), d.getRefundedAmount(),
                        sum, d.getAmount().subtract(sum)));
            }
        }

        result.setAbnormalCount(result.getDetails().size());
        result.setHealthy(result.getAbnormalCount() == 0);

        log.info("【对账-押金账平】检查 {} 条，异常 {} 条",
                result.getTotalChecked(), result.getAbnormalCount());
        return result;
    }

    /**
     * 订单与档期一致性对账：已取消、已完成的订单不该还占着档期
     * 每条 booking_day 都要能找到一个“还活着”的订单，否则就是漏释放
     *
     * @return 对账结果，类型 ReconcileResultVO，异常明细里会写出档期id和对应订单
     */
    @Override
    public ReconcileResultVO reconcileBooking() {
        ReconcileResultVO result = new ReconcileResultVO();
        result.setCheckName("订单与档期一致性");

        //1、查出所有档期占用
        List<BookingDay> bookings = bookingDayMapper.selectList(null);
        result.setTotalChecked(bookings.size());

        //2、缓存订单状态，避免重复查库
        //  key 是订单id（Long），value 是订单状态（Integer）；一单占多天会有多条档期，只查一次库
        Map<Long, Integer> orderStatusCache = new HashMap<>();

        //3、逐条校验：档期对应的订单，不能是已取消/已完成
        for (BookingDay b : bookings) {
            Long orderId = b.getOrderId();
            if (orderId == null) {
                continue;
            }

            Integer status = orderStatusCache.get(orderId);
            if (status == null) {
                RentOrder order = rentOrderMapper.selectById(orderId);
                if (order == null) {
                    //  档期指向一个不存在的订单 → 孤儿档期
                    result.addAbnormal(String.format(
                            "档期id=%d (itemId=%d, date=%s) 指向不存在的订单 orderId=%d",
                            b.getId(), b.getItemId(), b.getDate(), orderId));
                    continue;
                }
                status = order.getStatus();
                orderStatusCache.put(orderId, status);
            }

            //  订单已取消或已完成，还占着档期 → 异常
            if (status == RentOrder.CANCELLED || status == RentOrder.FINISHED) {
                result.addAbnormal(String.format(
                        "档期id=%d (itemId=%d, date=%s) 属于订单%d（状态=%d，已取消/已完成），应已释放",
                        b.getId(), b.getItemId(), b.getDate(), orderId, status));
            }
        }

        result.setAbnormalCount(result.getDetails().size());
        result.setHealthy(result.getAbnormalCount() == 0);

        log.info("【对账-订单与档期】检查 {} 条，异常 {} 条",
                result.getTotalChecked(), result.getAbnormalCount());
        return result;
    }

    /**
     * 流水与押金余额对账：流水加总要能还原出押金现在的余额
     * 两条校验：冻结流水合计 = 押金总额；解冻 + 扣减 + 还在冻结 = 押金总额
     *
     * @return 对账结果，类型 ReconcileResultVO
     */
    @Override
    public ReconcileResultVO reconcileDepositLog() {
        ReconcileResultVO result = new ReconcileResultVO();
        result.setCheckName("流水与押金余额");

        //1、查出所有押金
        List<Deposit> deposits = depositMapper.selectList(null);
        result.setTotalChecked(deposits.size());

        for (Deposit d : deposits) {
            //2、查这笔押金的全部流水
            List<DepositLog> logs = depositLogMapper.selectList(
                    Wrappers.<DepositLog>lambdaQuery().eq(DepositLog::getDepositId, d.getId()));

            //3、按类型汇总
            //  三个都是 BigDecimal，从 0 开始累加：freezeSum 冻结合计、unfreezeSum 解冻合计、deductSum 扣减合计
            BigDecimal freezeSum = BigDecimal.ZERO;
            BigDecimal unfreezeSum = BigDecimal.ZERO;
            BigDecimal deductSum = BigDecimal.ZERO;
            for (DepositLog log : logs) {
                if (log.getType() == DepositLog.FREEZE) {
                    freezeSum = freezeSum.add(log.getAmount());
                } else if (log.getType() == DepositLog.UNFREEZE) {
                    unfreezeSum = unfreezeSum.add(log.getAmount());
                } else if (log.getType() == DepositLog.DEDUCT) {
                    deductSum = deductSum.add(log.getAmount());
                }
            }

            //4、校验：冻结流水总额 = 押金总额
            if (freezeSum.compareTo(d.getAmount()) != 0) {
                result.addAbnormal(String.format(
                        "押金id=%d: 冻结流水合计=%s, 押金总额=%s, 差额=%s",
                        d.getId(), freezeSum, d.getAmount(), d.getAmount().subtract(freezeSum)));
                continue;
            }

            //5、校验：解冻流水 + 扣减流水 + 当前冻结 = 押金总额
            //  outSum 是“已经出去的钱 + 还冻着的钱”，BigDecimal 类型，应该正好等于押金总额
            BigDecimal outSum = unfreezeSum.add(deductSum).add(d.getFrozenAmount());
            if (outSum.compareTo(d.getAmount()) != 0) {
                result.addAbnormal(String.format(
                        "押金id=%d: 解冻=%s + 扣减=%s + 冻结中=%s = %s, 押金总额=%s",
                        d.getId(), unfreezeSum, deductSum, d.getFrozenAmount(),
                        outSum, d.getAmount()));
            }
        }

        result.setAbnormalCount(result.getDetails().size());
        result.setHealthy(result.getAbnormalCount() == 0);

        log.info("【对账-流水与余额】检查 {} 条，异常 {} 条",
                result.getTotalChecked(), result.getAbnormalCount());
        return result;
    }
}
