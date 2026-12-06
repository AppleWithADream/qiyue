package com.qiyue.mq;

import com.qiyue.model.entity.RentOrder;
import com.qiyue.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 归还提醒消费者
 * 收到消息说明“取件后 2 小时到了”，给用户推个提醒
 * 注意：不是“离应归还还有 2 小时”，提醒时机是取件时间 + 2 小时
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReturnRemindListener {

    private final OrderService orderService;

    /**
     * 处理归还提醒
     *
     * 调用方：Spring AMQP 监听 RETURN_REMIND_HANDLE_QUEUE，消息来自 ReturnRemindProducer.sendRemind
     * 不写库：只查订单状态，符合条件就打一条提醒日志
     * 查不到订单、状态不是使用中，都直接 return，不抛异常
     * 但这里没有 basicAck()：项目配的是手动确认（acknowledge-mode: manual），
     *   处理完消息也不会被确认，会一直挂在队列里，还占着 prefetch=1 的那一个名额
     * 这是代码本身的缺口，注释只能如实记下来
     *
     * @param orderId 订单id，Long；Spring AMQP 从消息体反序列化注入
     */
    @RabbitListener(queues = MqConstants.RETURN_REMIND_HANDLE_QUEUE)
    public void handle(Long orderId) {
        log.info("收到归还提醒消息：orderId={}", orderId);

        //1、查订单，已归还的就不用提醒了
        RentOrder order = orderService.getById(orderId);
        if (order == null) {
            log.warn("订单不存在，忽略提醒：orderId={}", orderId);
            return;
        }

        //2、只有"使用中"才需要提醒
        if (order.getStatus() != RentOrder.IN_USE) {
            log.info("订单状态不是使用中，跳过提醒：orderId={}, status={}",
                    orderId, order.getStatus());
            return;
        }

        //3、这里真实环境调推送服务（短信/推送/站内信）
        //  本项目只打日志，因为没接通知渠道
        log.info("【归还提醒】订单 {} 将于 {} 到期，请及时归还",
                order.getOrderNo(), order.getEndDate());
    }
}
