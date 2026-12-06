package com.qiyue.mq;

import com.qiyue.model.entity.RentOrder;
import com.qiyue.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 逾期检测消费者
 * 收到消息说明"到应归还时间了"，检查订单有没有还
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReturnOverdueListener {

    private final OrderService orderService;

    /**
     * 处理逾期检测
     *
     * 调用方：Spring AMQP 监听 RETURN_OVERDUE_HANDLE_QUEUE，消息来自 ReturnRemindProducer.sendOverdueCheck
     * 调 calcAndSaveOverdueFee 写 rent_order 的 overdue_fee 字段，不动押金
     * 查不到订单、状态不是使用中，都直接 return，不抛异常
     * 但这里没有 basicAck()：项目配的是手动确认（acknowledge-mode: manual），
     *   处理完消息也不会被确认，会一直挂在队列里，还占着 prefetch=1 的那一个名额
     * 这是代码本身的缺口，注释只能如实记下来
     *
     * @param orderId 订单id，Long；Spring AMQP 从消息体反序列化注入
     */
    @RabbitListener(queues = MqConstants.RETURN_OVERDUE_HANDLE_QUEUE)
    public void handle(Long orderId) {
        log.info("收到逾期检测消息：orderId={}", orderId);

        //1、查订单
        RentOrder order = orderService.getById(orderId);
        if (order == null) {
            log.warn("订单不存在，忽略：orderId={}", orderId);
            return;
        }

        //2、只有"使用中"才算逾期（已归还的不算）
        if (order.getStatus() != RentOrder.IN_USE) {
            log.info("订单状态不是使用中，无需计逾期：orderId={}, status={}",
                    orderId, order.getStatus());
            return;
        }

        //3、算逾期费并写回订单
        orderService.calcAndSaveOverdueFee(orderId);

        log.warn("【逾期检测】订单 {} 已逾期，逾期费 {} 元",
                order.getOrderNo(), order.getOverdueFee());
    }
}
