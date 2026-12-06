package com.qiyue.service;

import com.qiyue.model.dto.RentOrderDTO;
import com.qiyue.model.dto.ReturnCheckDTO;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.model.vo.OrderSubmitVO;
import com.qiyue.model.vo.OrderVO;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订单服务
 */
public interface OrderService {

    /**
     * 创建租赁订单（核心：抢档期）
     *
     * @param dto      下单参数
     * @param memberId 会员id
     * @return 订单信息
     */
    OrderSubmitVO submit(RentOrderDTO dto, Long memberId);

    /**
     * 模拟支付
     * 扣租金 + 冻结押金 + 发超时延迟消息
     *
     * @param orderId  订单id
     * @param memberId 会员id
     */
    void pay(Long orderId, Long memberId);

    /**
     * 处理超时订单（MQ 消费者调用）
     * 仍是待支付的订单会被取消并释放档期
     *
     * @param orderId 订单id
     */
    void handleTimeout(Long orderId);

    /**
     * 商家确认取件
     * 订单从"已支付"转为"使用中"
     *
     * @param orderId 订单id
     * @param shopId  商家id（校验归属）
     */
    void takeItem(Long orderId, Long shopId);

    /**
     * 会员申请归还
     * 订单从"使用中"转为"待验收"
     *
     * @param orderId  订单id
     * @param memberId 会员id
     */
    void applyReturn(Long orderId, Long memberId);

    /**
     * 商家验收（核心：三套状态机的交汇点）
     *   完好 → 押金全额解冻 → 订单完成
     *   损坏 → 开工单 → 等工单结案后才扣减押金
     *
     * @param dto    验收参数
     * @param shopId 商家id
     */
    void checkReturn(ReturnCheckDTO dto, Long shopId);

    /**
     * 查询会员自己的订单列表
     *
     * @param memberId 会员id
     * @param status   状态，null 查全部
     * @return 订单列表
     */
    List<OrderVO> listMyOrders(Long memberId, Integer status);

    /**
     * 查询订单详情
     *
     * @param orderId  订单id
     * @param memberId 会员id（用于校验归属）
     * @return 订单详情
     */
    OrderVO getDetail(Long orderId, Long memberId);

    /**
     * 商家查询订单列表
     *
     * @param shopId 商家id
     * @param status 状态，null 查全部
     * @return 订单列表
     */
    List<OrderVO> listShopOrders(Long shopId, Integer status);

    /**
     * 按id查订单（内部调用用，不校验归属）
     *
     * @param orderId 订单id
     * @return 订单
     */
    RentOrder getById(Long orderId);

    /**
     * 计算并保存逾期费
     * 由逾期检测消费者或定时兜底调用
     *
     * @param orderId 订单id
     * @return 算出的逾期费
     */
    BigDecimal calcAndSaveOverdueFee(Long orderId);
}
