package com.qiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.exception.BizException;
import com.qiyue.mapper.DepositLogMapper;
import com.qiyue.mapper.DepositMapper;
import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.DepositLog;
import com.qiyue.service.DepositService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 押金服务实现类
 *
 * 核心设计：三个金额字段 + 流水表 + 幂等键
 *   恒定校验：frozenAmount + deductedAmount + refundedAmount = amount
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DepositServiceImpl implements DepositService {

    private final DepositMapper depositMapper;
    private final DepositLogMapper depositLogMapper;

    /**
     * 创建押金记录（只建账，不冻钱）
     *
     * 调用方：OrderServiceImpl.submit，下单时调用
     * 写 deposit 表；order_id 上有唯一索引，一单只能有一笔
     * 并发重复下单时靠这条唯一索引抛 DuplicateKeyException，不会出现两笔押金
     *
     * @param orderId 订单id，Long；来自 submit 里刚插入的订单主键
     * @param amount  押金金额，BigDecimal；来自 item_model.deposit_amount，下单时抄进订单的
     * @return 押金记录主键id
     */
    @Override
    public Long create(Long orderId, BigDecimal amount) {
        //1、组装押金记录
        Deposit deposit = new Deposit();
        // 押金记录一创建就是"未冻结"，钱一分没动
        // 金额来自型号配置，不是前端传的
        deposit.setOrderId(orderId);                      // 对应哪一单，有唯一索引保证一单只有一条
        deposit.setAmount(amount);                        // 押金总额，比如 500，取型号里配的
        deposit.setFrozenAmount(BigDecimal.ZERO);         // 当前冻结中，支付时才填
        deposit.setDeductedAmount(BigDecimal.ZERO);       // 已扣减，验收/结案时才动
        deposit.setRefundedAmount(BigDecimal.ZERO);       // 已退回，解冻时才动
        deposit.setStatus(Deposit.NOT_FROZEN);            // 状态 1，未冻结
        deposit.setCreateTime(LocalDateTime.now());
        deposit.setUpdateTime(LocalDateTime.now());

        //2、入库（order_id 上有唯一索引，一单只能有一笔押金）
        depositMapper.insert(deposit);
        log.info("创建押金记录：orderId={}, amount={}, depositId={}", orderId, amount, deposit.getId());
        return deposit.getId();
    }

    /**
     * 冻结押金：把整笔押金从“未冻结”划到“冻结中”
     *
     * @param orderId 订单id，Long 类型；由 OrderServiceImpl#pay 传进来，值就是订单主键
     *               会员调 pay 接口只传了路径上的订单id，冻结多少钱是从押金记录里读的，不信任前端
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void freeze(Long orderId) {
        //1、查押金记录
        Deposit deposit = getByOrderId(orderId);
        if (deposit == null) {
            throw new BizException("押金记录不存在");
        }

        //2、已经冻结过就不重复冻（幂等）
        if (deposit.getStatus() == Deposit.FROZEN) {
            log.info("押金已冻结，跳过：orderId={}", orderId);
            return;
        }
        if (deposit.getStatus() != Deposit.NOT_FROZEN) {
            throw new BizException("押金状态异常，无法冻结：" + deposit.getStatus());
        }

        //3、更新押金状态    整笔冻结：冻结额直接等于押金总额
        //   业务上押金没有"冻一部分"的场景，要么全冻，要么不冻
        deposit.setFrozenAmount(deposit.getAmount());
        //   状态 1 未冻结 → 2 冻结中
        deposit.setStatus(Deposit.FROZEN);
        //   冻结时间，后面查流水、排查问题要看
        deposit.setFreezeTime(LocalDateTime.now());
        deposit.setUpdateTime(LocalDateTime.now());

        depositMapper.updateById(deposit);

        //4、记一笔流水
        //  幂等键 {orderId}:FREEZE，同一单只能冻一次，最后靠 deposit_log 的唯一索引 uk_log_idempotent 兜底
        writeLog(deposit, DepositLog.FREEZE, deposit.getAmount(),
                orderId + ":FREEZE", deposit.getFrozenAmount(), "支付成功，冻结押金");

        log.info("冻结押金成功：orderId={}, amount={}", orderId, deposit.getAmount());
    }

    /**
     * 解冻押金（全额退回）
     *
     * 调用方：OrderServiceImpl.checkReturn（验收完好且没逾期）、
     *   DisputeServiceImpl.settleDeposit（结案不扣钱）、
     *   DepositController.unfreeze（POST /admin/deposit/{orderId}/unfreeze，商家手动操作）
     * 写 deposit 表（refundedAmount、status→REFUNDED、settleTime），再写一条 UNFREEZE 流水
     * 幂等：已 REFUNDED 直接返回；状态不是 FROZEN 抛异常，不改任何数据
     * 流水幂等键是 {orderId}:UNFREEZE，重复插入会被唯一索引挡住
     *
     * @param orderId 订单id，Long；来自调用方的订单主键
     * @param remark  备注，String；写进押金流水，说明为什么退
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unfreezeAll(Long orderId, String remark) {
        //1、查押金
        Deposit deposit = getByOrderId(orderId);
        if (deposit == null) {
            throw new BizException("押金记录不存在");
        }

        //2、已经解冻过就跳过（幂等）
        if (deposit.getStatus() == Deposit.REFUNDED) {
            log.info("押金已解冻，跳过：orderId={}", orderId);
            return;
        }
        //3、必须处于冻结中才能解冻
        if (deposit.getStatus() != Deposit.FROZEN) {
            throw new BizException("押金不在冻结状态，无法解冻：" + deposit.getStatus());
        }

        //4、全额退回
        BigDecimal refundAmount = deposit.getFrozenAmount();                       // refundAmount 这次退多少，BigDecimal；全额退 = 冻结额原样
        deposit.setRefundedAmount(deposit.getRefundedAmount().add(refundAmount));  // 已退回额累加，BigDecimal；0 + 500 = 500
        deposit.setFrozenAmount(BigDecimal.ZERO);                                  // 冻结额清零，钱已经退走
        deposit.setStatus(Deposit.REFUNDED);                                       // 状态置 3 已解冻，Integer
        deposit.setSettleTime(LocalDateTime.now());                                // 结算时间，LocalDateTime；这单就这一次
        deposit.setUpdateTime(LocalDateTime.now());                                // 更新时间，LocalDateTime
        depositMapper.updateById(deposit);                                         // 写回押金记录

        //5、记流水
        writeLog(deposit, DepositLog.UNFREEZE, refundAmount,
                orderId + ":UNFREEZE", BigDecimal.ZERO, remark);

        //6、校验账是否平
        checkBalance(deposit);

        log.info("解冻押金成功：orderId={}, refund={}", orderId, refundAmount);
    }

    /**
     * 扣一部分押金，剩下的退回
     *
     * 调用方有三个：
     *   1. OrderServiceImpl.checkReturn：验收完好但有逾期，扣逾期费
     *   2. DisputeServiceImpl.settleDeposit：工单结案，扣协商金额
     *   3. DepositController.deduct：商家手动扣款（POST /admin/deposit/{orderId}/deduct）
     * 写 deposit 表（deductedAmount、frozenAmount、status→DEDUCTED、settleTime），
     *   再写一条 DEDUCT 流水，剩余大于 0 时再加一条 UNFREEZE 流水
     * 状态不是 FROZEN 会抛异常，不改任何数据
     *
     * @param orderId 订单id，Long；三个调用方都传订单主键
     * @param deduct  要扣的钱，BigDecimal；checkReturn 传算出来的逾期费，
     *                settleDeposit 传 dto.agreeAmount，DepositController 传 URL 参数 deduct
     * @param reason  扣减原因，String；调用方拼好的中文，会写进押金流水
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deductAndUnfreeze(Long orderId, BigDecimal deduct, String reason) {
        //1、校验扣减金额
        if (deduct == null || deduct.signum() <= 0) {
            throw new BizException("扣减金额必须大于0");
        }

        //2、查押金
        Deposit deposit = getByOrderId(orderId);
        if (deposit == null) {
            throw new BizException("押金记录不存在");
        }
        if (deposit.getStatus() != Deposit.FROZEN) {
            throw new BizException("押金不在冻结状态，无法扣减：" + deposit.getStatus());
        }
        if (deduct.compareTo(deposit.getFrozenAmount()) > 0) {                   // frozenAmount 冻结额，BigDecimal；扣的钱不能超过冻结的钱
            throw new BizException("扣减金额超过冻结金额");
        }

        //3、扣减
        //  下面四个 set 只改内存对象，不写库；真正写库是紧接着那条 UPDATE
        //  还要改内存的原因：第 5 步的 remain 和最后的 checkBalance 读的都是这个对象
        deposit.setDeductedAmount(deposit.getDeductedAmount().add(deduct));      // 已扣减额累加，BigDecimal；0 + 180 = 180
        deposit.setFrozenAmount(deposit.getFrozenAmount().subtract(deduct));     // 已冻结额递减，BigDecimal；500 - 180 = 320
        deposit.setStatus(Deposit.DEDUCTED);                                     // 状态置 4 已扣减，Integer；扣过就停在这
        deposit.setUpdateTime(LocalDateTime.now());                              // 更新时间，LocalDateTime；不自动填

        int updated = depositMapper.update(null, Wrappers.<Deposit>lambdaUpdate()
                .eq(Deposit::getId, deposit.getId())                             // 按押金主键定位这一行
                .eq(Deposit::getStatus, Deposit.FROZEN)                          // 状态写进 where，并发时后到那条命中 0 行
                .setSql("deducted_amount = deducted_amount + " + deduct)         // 金额让数据库自己加，不在 Java 里算好再覆盖
                .setSql("frozen_amount = frozen_amount - " + deduct)             // 减也让数据库算，基于列自身的值
                .set(Deposit::getStatus, Deposit.DEDUCTED)                       // 状态改成 4
                .set(Deposit::getUpdateTime, LocalDateTime.now()));              // 更新时间

        if (updated == 0) {                                                      // 0 行 = 状态已不是 2，被别人抢先处理过
            throw new BizException("押金已处理过，请勿重复操作");
        }

        //4、记一条扣减流水
        writeLog(deposit, DepositLog.DEDUCT, deduct,                             // DEDUCT 类型，金额是这次扣的钱
                orderId + ":DEDUCT",                                             // 幂等键固定，一单只扣一次，不带时间戳
                deposit.getFrozenAmount(),                                       // afterFrozen 扣完的冻结额，320
                reason);                                                         // 调用方传的原因，如"逾期 1 天，扣除逾期费 180 元"

        //5、剩余部分退回
        BigDecimal remain = deposit.getFrozenAmount();                           // remain 扣完还剩多少，BigDecimal；等于 500 - 180 = 320
        if (remain.signum() > 0) {                                               // 大于 0 才退，扣光了就跳过
            deposit.setRefundedAmount(deposit.getRefundedAmount().add(remain));  // 已退回额累加，BigDecimal；0 + 320 = 320
            deposit.setFrozenAmount(BigDecimal.ZERO);                            // 冻结额清零
            deposit.setSettleTime(LocalDateTime.now());                          // 结算时间，LocalDateTime；这单就这一次
            deposit.setUpdateTime(LocalDateTime.now());                          // 更新时间，LocalDateTime
            depositMapper.updateById(deposit);                                   // 写库；同一事务已锁住这行，用 updateById 安全

            writeLog(deposit, DepositLog.UNFREEZE, remain,                       // 再记一条解冻流水，金额是退回的部分
                    orderId + ":UNFREEZE",                                       // 幂等键固定，一单一次
                    BigDecimal.ZERO,                                             // afterFrozen 退完是 0
                    "扣减后剩余退回");                                             // 备注，写进流水
        }

        //6、校验账是否平
        checkBalance(deposit);                                                   // 校验 amount = frozen + deducted + refunded，不平抛异常

        log.info("扣减押金：orderId={}, deduct={}, refund={}", orderId, deduct, remain);
    }

    /**
     * 按订单查押金
     *
     * @param orderId 订单id
     * @return 押金记录
     */
    @Override
    public Deposit getByOrderId(Long orderId) {
        return depositMapper.getByOrderId(orderId);
    }

    /**
     * 按订单查流水
     *
     * @param orderId 订单id
     * @return 流水列表
     */
    @Override
    public List<DepositLog> listLogs(Long orderId) {
        return depositLogMapper.listByOrder(orderId);
    }

    /**
     * 写一笔押金流水
     *
     * 调用方：freeze（FREEZE）、unfreezeAll（UNFREEZE）、deductAndUnfreeze（DEDUCT 加一条 UNFREEZE）
     * 写 deposit_log 表；靠 idempotent_key 的唯一索引做幂等
     * 重复键会抛 DuplicateKeyException，这里吞掉只打日志、不往上抛
     *   所以“消息重投不会退两次钱”是靠这条唯一索引兜的，不是靠业务判断
     *
     * @param deposit       押金实体，Deposit；提供 depositId、orderId
     * @param type          流水类型，int；DepositLog.FREEZE / UNFREEZE / DEDUCT
     * @param amount        本次变动金额，BigDecimal
     * @param idempotentKey 幂等键，String；FREEZE/UNFREEZE 用固定键，DEDUCT 带 nanoTime
     * @param afterFrozen   变动后的冻结额，BigDecimal；写进流水，方便事后还原余额
     * @param remark        备注，String
     */
    private void writeLog(Deposit deposit, int type, BigDecimal amount,
                          String idempotentKey, BigDecimal afterFrozen, String remark) {
        // 一条流水 = 一次押金变动，每次动钱都要记一条，方便事后追
        DepositLog logEntity = new DepositLog();
        logEntity.setDepositId(deposit.getId());        // 哪条押金记录，deposit 表的主键
        logEntity.setOrderId(deposit.getOrderId());     // 哪一单，冗余存一份，按订单查流水不用 join
        logEntity.setType(type);                        // 类型：FREEZE 冻结 / UNFREEZE 解冻 / DEDUCT 扣减
        logEntity.setAmount(amount);                    // 本次变动了多少钱，不是变动后的总额
        logEntity.setIdempotentKey(idempotentKey);      // 幂等键，靠唯一索引挡住重复插入
        logEntity.setAfterFrozen(afterFrozen);          // 变动之后的冻结额，事后能还原每一步状态
        logEntity.setRemark(remark);                    // 人话说明，如"支付成功，冻结押金"
        logEntity.setCreateTime(LocalDateTime.now());

        try {
            depositLogMapper.insert(logEntity);
        } catch (DuplicateKeyException e) {
            //  幂等键重复 = 这个操作已经记过账了，直接跳过
            //  这正是"消息重投不会退两次钱"的实现方式
            log.warn("流水已存在，跳过：key={}", idempotentKey);
        }
    }

    /**
     * 校验押金账是否平：frozen + deducted + refunded 必须等于 amount
     *
     * 调用方：unfreezeAll、deductAndUnfreeze，每次改完金额都校验一次
     * 纯校验不写库；不平就抛 BizException，让事务整个回滚
     * 这是最后一道闸：前面任何一步算错，这里都会把事务拦下来
     *
     * @param deposit 押金实体，Deposit；字段是内存里刚改完的值，不是重新查库
     */
    private void checkBalance(Deposit deposit) {
        BigDecimal sum = deposit.getFrozenAmount()                       // 冻结中的钱，还押着
                .add(deposit.getDeductedAmount())                        // 加上已经扣掉的
                .add(deposit.getRefundedAmount());                       // 加上已经退回的

        if (sum.compareTo(deposit.getAmount()) != 0) {
            //  账不平说明有 bug，必须暴露出来而不是掩盖
            log.error("押金账不平！orderId={}, amount={}, frozen={}, deducted={}, refunded={}, sum={}",
                    deposit.getOrderId(), deposit.getAmount(), deposit.getFrozenAmount(),
                    deposit.getDeductedAmount(), deposit.getRefundedAmount(), sum);
            throw new BizException("押金账不平，请联系管理员");
        }
    }
}
