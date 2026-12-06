package com.qiyue.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 订单超时取消的 MQ 配置
 *
 * 继承自旧项目苍穹外卖的"TTL + 死信"方案，但做了一处改进：
 *   旧项目把延迟时间写死在队列参数里，改时间要删队列重启；
 *   这里保持同样方案（消息级 TTL 会有队头阻塞问题），但在常量里集中管理。
 */
@Configuration
public class MqConfig {

    /**
     * 延迟交换机
     *
     * @return 直连交换机
     */
    @Bean
    public DirectExchange orderDelayExchange() {
        return new DirectExchange(MqConstants.ORDER_DELAY_EXCHANGE, true, false);
    }

    /**
     * 延迟队列：消息进来等 15 分钟，到期变死信
     *
     * @return 队列
     */
    @Bean
    public Queue orderDelayQueue() {
        return QueueBuilder.durable(MqConstants.ORDER_DELAY_QUEUE)
                .ttl((int) MqConstants.ORDER_DELAY_MS)
                .deadLetterExchange(MqConstants.ORDER_DLX_EXCHANGE)
                .deadLetterRoutingKey(MqConstants.ORDER_TIMEOUT_ROUTING_KEY)
                .build();
    }

    /**
     * 绑定：延迟交换机 → 延迟队列
     *
     * @param orderDelayQueue    延迟队列
     * @param orderDelayExchange 延迟交换机
     * @return 绑定关系
     */
    @Bean
    public Binding orderDelayBinding(Queue orderDelayQueue, DirectExchange orderDelayExchange) {
        return BindingBuilder.bind(orderDelayQueue)
                .to(orderDelayExchange)
                .with(MqConstants.ORDER_DELAY_ROUTING_KEY);
    }

    /**
     * 死信交换机
     *
     * @return 直连交换机
     */
    @Bean
    public DirectExchange orderDlxExchange() {
        return new DirectExchange(MqConstants.ORDER_DLX_EXCHANGE, true, false);
    }

    /**
     * 超时处理队列（真正被消费的队列）
     * 配了死信：处理失败重试耗尽后进最终失败队列
     *
     * @return 队列
     */
    @Bean
    public Queue orderTimeoutQueue() {
        return QueueBuilder.durable(MqConstants.ORDER_TIMEOUT_QUEUE)
                .deadLetterExchange(MqConstants.ORDER_DLX_EXCHANGE)
                .deadLetterRoutingKey(MqConstants.ORDER_FAILED_ROUTING_KEY)
                .build();
    }

    /**
     * 绑定：死信交换机 → 超时处理队列
     *
     * @param orderTimeoutQueue 超时队列
     * @param orderDlxExchange  死信交换机
     * @return 绑定关系
     */
    @Bean
    public Binding orderTimeoutBinding(Queue orderTimeoutQueue, DirectExchange orderDlxExchange) {
        return BindingBuilder.bind(orderTimeoutQueue)
                .to(orderDlxExchange)
                .with(MqConstants.ORDER_TIMEOUT_ROUTING_KEY);
    }

    /**
     * 重试队列：等 30 秒后自动回到超时队列
     * 故意不配消费者，它的唯一作用就是"让消息等一会儿"
     *
     * @return 队列
     */
    @Bean
    public Queue orderRetryQueue() {
        return QueueBuilder.durable(MqConstants.ORDER_RETRY_QUEUE)
                .ttl((int) MqConstants.ORDER_RETRY_DELAY_MS)
                .deadLetterExchange(MqConstants.ORDER_DLX_EXCHANGE)
                .deadLetterRoutingKey(MqConstants.ORDER_TIMEOUT_ROUTING_KEY)
                .build();
    }

    /**
     * 绑定：死信交换机 → 重试队列
     *
     * @param orderRetryQueue  重试队列
     * @param orderDlxExchange 死信交换机
     * @return 绑定关系
     */
    @Bean
    public Binding orderRetryBinding(Queue orderRetryQueue, DirectExchange orderDlxExchange) {
        return BindingBuilder.bind(orderRetryQueue)
                .to(orderDlxExchange)
                .with(MqConstants.ORDER_RETRY_ROUTING_KEY);
    }

    /**
     * 最终失败队列：重试次数用尽后进这里，等人工处理
     *
     * @return 队列
     */
    @Bean
    public Queue orderFailedQueue() {
        return QueueBuilder.durable(MqConstants.ORDER_FAILED_QUEUE).build();
    }

    /**
     * 绑定：死信交换机 → 最终失败队列
     *
     * @param orderFailedQueue 失败队列
     * @param orderDlxExchange 死信交换机
     * @return 绑定关系
     */
    @Bean
    public Binding orderFailedBinding(Queue orderFailedQueue, DirectExchange orderDlxExchange) {
        return BindingBuilder.bind(orderFailedQueue)
                .to(orderDlxExchange)
                .with(MqConstants.ORDER_FAILED_ROUTING_KEY);
    }

    /**
     * JSON 消息转换器
     * 不配的话用的是 Java 序列化，消息体是二进制，管理台看不懂，也不跨语言
     *
     * @param objectMapper Jackson 对象映射器
     * @return 消息转换器
     */
    @Bean
    public MessageConverter messageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
