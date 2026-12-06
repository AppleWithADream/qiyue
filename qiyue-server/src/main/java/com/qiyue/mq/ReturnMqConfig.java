package com.qiyue.mq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 归还提醒与逾期检测的 MQ 配置
 *
 * 和订单超时是同一个套路（TTL + 死信），但这里有两个时间点：
 *   1. 取件后 2 小时       → 提醒用户该还了
 *      注意不是“到期前 2 小时”，延迟是从取件那一刻开始算的
 *   2. endDate 当天结束    → 开始算逾期费
 *
 * 两个延迟队列共用一套死信交换机，用不同路由键分流。
 */
@Configuration
public class ReturnMqConfig {

    /**
     * 归还相关交换机（普通直连交换机）
     *
     * @return 交换机
     */
    @Bean
    public DirectExchange returnDelayExchange() {
        return new DirectExchange(MqConstants.RETURN_DELAY_EXCHANGE, true, false);
    }

    /**
     * 归还提醒延迟队列：等 2 小时
     * 故意不配消费者，只用来等时间
     *
     * @return 队列
     */
    @Bean
    public Queue returnRemindQueue() {
        return QueueBuilder.durable(MqConstants.RETURN_REMIND_QUEUE)
                .ttl((int) MqConstants.RETURN_REMIND_AHEAD_MS)
                .deadLetterExchange(MqConstants.RETURN_DLX_EXCHANGE)
                .deadLetterRoutingKey(MqConstants.RETURN_REMIND_HANDLE_ROUTING_KEY)
                .build();
    }

    /**
     * 绑定：交换机 → 提醒延迟队列
     *
     * @param returnRemindQueue   提醒队列
     * @param returnDelayExchange 交换机
     * @return 绑定
     */
    @Bean
    public Binding returnRemindBinding(Queue returnRemindQueue,
                                       DirectExchange returnDelayExchange) {
        return BindingBuilder.bind(returnRemindQueue)
                .to(returnDelayExchange)
                .with(MqConstants.RETURN_REMIND_ROUTING_KEY);
    }

    /**
     * 逾期检测延迟队列
     * TTL 用默认值（消息级 TTL 由发送时指定），这里设成 1 毫秒兜底
     * 实际延迟时长在发消息时用消息级 TTL 控制
     *
     * @return 队列
     */
    @Bean
    public Queue returnOverdueQueue() {
        return QueueBuilder.durable(MqConstants.RETURN_OVERDUE_QUEUE)
                .deadLetterExchange(MqConstants.RETURN_DLX_EXCHANGE)
                .deadLetterRoutingKey(MqConstants.RETURN_OVERDUE_HANDLE_ROUTING_KEY)
                .build();
    }

    /**
     * 绑定：交换机 → 逾期延迟队列
     *
     * @param returnOverdueQueue  逾期队列
     * @param returnDelayExchange 交换机
     * @return 绑定
     */
    @Bean
    public Binding returnOverdueBinding(Queue returnOverdueQueue,
                                        DirectExchange returnDelayExchange) {
        return BindingBuilder.bind(returnOverdueQueue)
                .to(returnDelayExchange)
                .with(MqConstants.RETURN_OVERDUE_ROUTING_KEY);
    }

    /**
     * 归还提醒的死信交换机
     *
     * @return 交换机
     */
    @Bean
    public DirectExchange returnDlxExchange() {
        return new DirectExchange(MqConstants.RETURN_DLX_EXCHANGE, true, false);
    }

    /**
     * 提醒处理队列（真正被消费）
     *
     * @return 队列
     */
    @Bean
    public Queue returnRemindHandleQueue() {
        return QueueBuilder.durable(MqConstants.RETURN_REMIND_HANDLE_QUEUE).build();
    }

    /**
     * 绑定：死信交换机 → 提醒处理队列
     *
     * @param returnRemindHandleQueue 提醒处理队列
     * @param returnDlxExchange       死信交换机
     * @return 绑定
     */
    @Bean
    public Binding returnRemindHandleBinding(Queue returnRemindHandleQueue,
                                             DirectExchange returnDlxExchange) {
        return BindingBuilder.bind(returnRemindHandleQueue)
                .to(returnDlxExchange)
                .with(MqConstants.RETURN_REMIND_HANDLE_ROUTING_KEY);
    }

    /**
     * 逾期处理队列（真正被消费）
     *
     * @return 队列
     */
    @Bean
    public Queue returnOverdueHandleQueue() {
        return QueueBuilder.durable(MqConstants.RETURN_OVERDUE_HANDLE_QUEUE).build();
    }

    /**
     * 绑定：死信交换机 → 逾期处理队列
     *
     * @param returnOverdueHandleQueue 逾期处理队列
     * @param returnDlxExchange        死信交换机
     * @return 绑定
     */
    @Bean
    public Binding returnOverdueHandleBinding(Queue returnOverdueHandleQueue,
                                              DirectExchange returnDlxExchange) {
        return BindingBuilder.bind(returnOverdueHandleQueue)
                .to(returnDlxExchange)
                .with(MqConstants.RETURN_OVERDUE_HANDLE_ROUTING_KEY);
    }
}
