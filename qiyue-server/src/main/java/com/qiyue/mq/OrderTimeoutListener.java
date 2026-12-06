package com.qiyue.mq;

import com.rabbitmq.client.Channel;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 订单超时取消消费者
 *
 * 处理失败时：不 reject，而是主动把消息重新发布到 retry.queue（30秒后自动回到本队列重试）
 * 重试次数记在消息头 x-retry-count 里，超过 3 次进 failed.queue
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderTimeoutListener {

    private final OrderService orderService;
    // RabbitMQ 模板，用来发布消息
    private final RabbitTemplate rabbitTemplate;

    /**
     * 处理超时订单
     *
     * @param orderId     MQ 消息体里的订单id，Long 类型；由 OrderTimeoutProducer.send 发消息时写进去的
     * @param channel     RabbitMQ 通道，Spring AMQP 自动注入，用来手动 ack
     * @param deliveryTag 本次投递的标记，long 类型；Spring AMQP 从消息头注入，ack 时要原样带回去
     * @param retryCount  当前重试次数，Integer 类型；从消息头 x-retry-count 取，第一次进来时为 null
     * @throws IOException 手动 ack 写网络时可能抛
     */
    @RabbitListener(queues = MqConstants.ORDER_TIMEOUT_QUEUE, ackMode = "MANUAL")
    public void handleTimeoutOrder(
            Long orderId,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
            @Header(name = MqConstants.HEADER_RETRY_COUNT, required = false) Integer retryCount)
            throws IOException {

        //当前是第几次处理（第一次进来时消息头里没有这个字段，视为 0）
        int currentRetry = (retryCount == null) ? 0 : retryCount;

        try {
            //1、委托给 Service 处理（跨类调用，@Transactional 才会生效）
            orderService.handleTimeout(orderId);

            //2、处理成功 → 确认
            channel.basicAck(deliveryTag, false);

        } catch (Exception e) {
            log.error("超时订单处理失败（第 {} 次）：orderId={}", currentRetry + 1, orderId, e);

            if (currentRetry < MqConstants.MAX_RETRY_COUNT) {
                //3、还有重试机会 → 丢进重试队列，30 秒后自动回来
                //   nextRetry 是"下一次是第几次重试"，要写进消息头带给下一轮
                //   局部变量被 lambda 捕获，所以声明成 final
                final int nextRetry = currentRetry + 1;

                rabbitTemplate.convertAndSend(
                        MqConstants.ORDER_DLX_EXCHANGE,        // 死信交换机，它绑了 retry 队列
                        MqConstants.ORDER_RETRY_ROUTING_KEY,   // 路由到 qiyue.order.retry.queue
                        orderId,                               // 消息体，还是那个订单 id
                        message -> {                           // MessagePostProcessor：发出去之前改消息
                            message.getMessageProperties()
                                    .setHeader(MqConstants.HEADER_RETRY_COUNT, nextRetry);
                            return message;                    // 必须返回，改完的消息交给客户端发送
                        });
                log.warn("已投递到重试队列（30秒后第 {} 次重试）：orderId={}", nextRetry + 1, orderId);
            } else {
                //4、次数用尽 → 转最终失败队列，人工处理
                rabbitTemplate.convertAndSend(
                        MqConstants.ORDER_DLX_EXCHANGE,
                        MqConstants.ORDER_FAILED_ROUTING_KEY,
                        orderId);
                log.error("重试 {} 次仍失败，转入最终失败队列：orderId={}",
                        MqConstants.MAX_RETRY_COUNT, orderId);
            }

            //5、无论走哪条路，原消息都已处理完毕 → 确认掉
            //  用 basicAck 而不是 basicReject：内容已经复制出去了，
            //  再 reject 会被队列的 DLX 又送一遍，造成重复
            channel.basicAck(deliveryTag, false);
        }
    }
}
