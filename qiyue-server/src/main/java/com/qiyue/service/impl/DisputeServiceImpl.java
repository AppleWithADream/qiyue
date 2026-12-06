package com.qiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.constant.CacheConstant;
import com.qiyue.common.exception.BizException;
import com.qiyue.mapper.DepositMapper;
import com.qiyue.mapper.DisputeMapper;
import com.qiyue.mapper.RentOrderMapper;
import com.qiyue.model.dto.DisputeDealDTO;
import com.qiyue.model.entity.Dispute;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.service.DepositService;
import com.qiyue.service.DisputeService;
import com.qiyue.util.CacheClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 争议工单服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DisputeServiceImpl implements DisputeService {

    // 注入Mapper
    private final DepositMapper depositMapper;
    // 争议工单Mapper
    private final DisputeMapper disputeMapper;
    // 租金订单Mapper
    private final RentOrderMapper rentOrderMapper;
    // 押金服务
    private final DepositService depositService;
    // 缓存工具
    private final CacheClient cacheClient;

    /**
     * 创建争议工单
     *
     * 调用方：OrderServiceImpl.checkReturn，验收结论是“损坏”时调用
     * 只写 dispute 表，不动订单、不动押金
     * 同一订单只能有一个未结案工单：已有就抛异常，不落库
     *
     * @param orderId     订单id，Long；来自 checkReturn 的订单主键
     * @param type        工单类型，Integer；目前只有 Dispute.TYPE_DAMAGE（损坏）
     * @param claimAmount 索赔金额，BigDecimal；来自 ReturnCheckDTO.claimAmount，商家在验收页填的
     * @param description 损坏描述，String；来自 ReturnCheckDTO.damageDesc，可为空
     * @return 工单主键id
     */
    @Override
    public Long create(Long orderId, Integer type, BigDecimal claimAmount, String description) {
        //1、校验订单存在
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、同一订单只能有一个未结案的工单
        Dispute exist = getUnclosed(orderId);
        if (exist != null) {
            throw new BizException("该订单已有未结案的工单：" + exist.getId());
        }

        //3、组装工单
        Dispute dispute = new Dispute();                             // dispute 工单实体，Dispute；准备 insert
        dispute.setOrderId(orderId);                                 // orderId 哪一单，Long；来自 checkReturn 传的订单主键
        dispute.setType(type);                                       // type 工单类型，Integer；1 损坏 / 2 逾期 / 3 其他，目前只用到 1
        dispute.setClaimAmount(claimAmount);                         // claimAmount 索赔金额，BigDecimal；商家验收页填的，可能为 null
        dispute.setStatus(Dispute.PENDING);                          // status 工单状态，Integer；1 待处理，结案才改 3
        dispute.setDescription(description);                         // description 损坏描述，String；商家填的，可能为 null
        dispute.setCreateTime(LocalDateTime.now());                  // createTime 创建时间，LocalDateTime
        dispute.setUpdateTime(LocalDateTime.now());                  // updateTime 更新时间，LocalDateTime

        //4、入库
        disputeMapper.insert(dispute);
        log.info("创建争议工单：id={}, orderId={}, claimAmount={}", dispute.getId(), orderId, claimAmount);
        return dispute.getId();
    }

    /**
     * 按订单查未结案的工单
     *
     * @param orderId 订单id
     * @return 工单，没有返回 null
     */
    @Override
    public Dispute getUnclosed(Long orderId) {
        return disputeMapper.getUnclosedByOrderId(orderId);
    }

    /**
     * 按id查工单
     *
     * @param id 工单id
     * @return 工单
     */
    @Override
    public Dispute getById(Long id) {
        Dispute dispute = disputeMapper.selectById(id);
        if (dispute == null) {
            throw new BizException("工单不存在");
        }
        return dispute;
    }

    /**
     * 处理工单：结案 + 扣押金 + 完成订单，三步在同一个事务里
     *
     * 这是 R2 和 R3 的落地点：
     *   R2 押金要扣减前，工单必须已结案 → 这里先结案再扣减，顺序正确
     *   R3 工单结案后，押金必须跟着变 → 结案后立刻调押金扣减
     *
     * 调用方：ShopOrderController.closeDispute（POST /admin/order/dispute/close）
     * 写 dispute 表，再由 settleDeposit 写 deposit/deposit_log，最后 finishOrder 改 rent_order
     * 任何一步抛异常，前面的一起回滚，不会出现“工单结了但押金没扣”
     * 已结案的工单直接返回，不重复扣钱
     *
     * @param dto 结案参数，DisputeDealDTO；来自请求体 @RequestBody，字段 id、agreeAmount、result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void close(DisputeDealDTO dto) {
        //1、校验参数
        if (dto.getId() == null) {
            throw new BizException("工单id不能为空");
        }

        //2、查工单
        Dispute dispute = getById(dto.getId());

        //3、已结案的不能再结（幂等）
        if (dispute.getStatus() == Dispute.CLOSED) {
            log.info("工单已结案，跳过：id={}", dto.getId());
            return;
        }

        //4、校验同意金额不超过索赔金额
        BigDecimal agreeAmount = dto.getAgreeAmount() == null
                ? (dispute.getClaimAmount() == null ? BigDecimal.ZERO : dispute.getClaimAmount())
                : dto.getAgreeAmount();
        if (agreeAmount.signum() < 0) {
            throw new BizException("同意金额不能为负数");
        }
        if (dispute.getClaimAmount() != null && agreeAmount.compareTo(dispute.getClaimAmount()) > 0) {
            throw new BizException("同意金额不能超过索赔金额");
        }

        //5、工单结案
        dispute.setAgreeAmount(agreeAmount);                                          // agreeAmount 最终赔多少，BigDecimal；协商结果，马上拿它去扣押金
        dispute.setStatus(Dispute.CLOSED);                                            // status 工单状态，Integer；置 3 已结案
        dispute.setResult(dto.getResult() == null ? "双方协商一致" : dto.getResult()); // result 结案说明，String；没传就给默认文案
        dispute.setCloseTime(LocalDateTime.now());                                    // closeTime 结案时间，LocalDateTime
        dispute.setUpdateTime(LocalDateTime.now());                                   // updateTime 更新时间，LocalDateTime

        disputeMapper.updateById(dispute);

        log.info("工单结案：id={}, orderId={}, 同意金额={}", dispute.getId(), dispute.getOrderId(), agreeAmount);

        //6、R3 规则：结案后押金必须跟着变
        //  扣减金额 = 双方同意的金额
        settleDeposit(dispute.getOrderId(), agreeAmount);

        //7、R1 规则闭环：押金结算完，订单才能完成
        //  没有这一步，订单会永远卡在"待验收"
        finishOrder(dispute.getOrderId());
    }

    /**
     * 押金结算完后把订单推到“已完成”
     *
     * 调用方：close，本类内部私有调用
     * 写 rent_order 表（status→5、finishTime），再清这台机器的日历缓存
     * 订单不在“待验收”就跳过，不报错（幂等）
     * 缓存清理失败只记日志：脏读 10 分钟，比订单状态改不回去轻
     *
     * @param orderId 订单id，Long；来自 dispute.getOrderId()
     */
    private void finishOrder(Long orderId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            log.warn("订单不存在，无法完成：orderId={}", orderId);
            return;
        }

        //2、只有"待验收"才能完成（幂等：重复调用不会出错）
        if (order.getStatus() != RentOrder.PENDING_CHECK) {
            log.info("订单状态不是待验收，跳过完成：orderId={}, status={}", orderId, order.getStatus());
            return;
        }

        //3、改状态为已完成
        order.setStatus(RentOrder.FINISHED);
        order.setFinishTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        rentOrderMapper.updateById(order);

        //4、清掉这台机器的日历缓存
        //  工单结案走的是"损坏"分支，验收时没有清过缓存，这里补上
        //  不清的话，用户查日历时会读到旧数据，最长脏读 10 分钟（缓存 TTL）
        try {
            cacheClient.deleteByPattern(
                    CacheConstant.CALENDAR_KEY + order.getItemId() + ":*");
        } catch (Exception e) {
            //  缓存清理失败不影响订单完成，最坏是脏读 10 分钟
            log.error("清理日历缓存失败：itemId={}", order.getItemId(), e);
        }

        log.info("工单结案后订单已完成：orderId={}, orderNo={}", orderId, order.getOrderNo());
    }

    /**
     * 结案后处理押金：有扣减就扣完退剩余，没有就全额退
     *
     * 调用方：close，本类内部私有调用
     * 不直接写表，全部委托给 depositService 的 unfreezeAll 或 deductAndUnfreeze
     * 扣减为 null 或 0 时走全额退，避免“扣 0 元”也写一条 DEDUCT 流水
     *
     * @param orderId      订单id，Long；来自 dispute.getOrderId()
     * @param deductAmount 扣减金额，BigDecimal；来自 dto.agreeAmount，可能为 0
     */
    private void settleDeposit(Long orderId, BigDecimal deductAmount) {
        //1、没有扣减金额，全额解冻
        if (deductAmount == null || deductAmount.signum() <= 0) {
            depositService.unfreezeAll(orderId, "工单结案，未扣减，全额退还");
            return;
        }

        //2、有扣减，扣完退剩余
        depositService.deductAndUnfreeze(orderId, deductAmount,
                "工单结案，扣减 " + deductAmount + " 元");

        //3、如果扣减后押金已全额扣完，状态是"已扣减"，不需要再解冻
        log.info("工单结案后押金处理完成：orderId={}, deduct={}", orderId, deductAmount);
    }
}
