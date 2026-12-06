package com.qiyue.mq;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 订单超时消息生产者
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderTimeoutProducer {

    private final RabbitTemplate rabbitTemplate;

    /**
     * 发送订单超时延迟消息
     * 消息进延迟队列，等 15 分钟后变成死信，被超时消费者收到
     *
     * 调用方：OrderServiceImpl.submit，事务提交后（afterCommit）调用
     * 只发一条 MQ 消息，消息体就是 orderId，不写库
     * 发送失败只记日志、不抛出：定时任务 scanTimeoutUnpaid 每天兜底
     *
     * @param orderId 订单id，Long；来自 submit 里新插入的订单主键
     */
    public void send(Long orderId) {
        //1、构造关联数据，让 confirm 回调能对上具体是哪个订单
        CorrelationData correlationData = new CorrelationData("order-timeout:" + orderId);

        //2、发送消息（消息体只有订单id，不带整个订单对象）
        //  为什么只放id：消息越大越慢；订单状态可能已经变了，带对象反而误导
        rabbitTemplate.convertAndSend(
                MqConstants.ORDER_DELAY_EXCHANGE,
                MqConstants.ORDER_DELAY_ROUTING_KEY,
                orderId,
                correlationData);

        log.info("已发送订单超时延迟消息：orderId={}，15分钟后检查支付状态", orderId);
    }
}
