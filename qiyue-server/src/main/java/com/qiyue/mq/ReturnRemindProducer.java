package com.qiyue.mq;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 归还提醒 / 逾期检测的消息生产者
 *
 * 发消息的时机：商家确认取件时（订单转使用中）
 * 因为那时才知道"实际什么时候开始用"
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReturnRemindProducer {

    private final RabbitTemplate rabbitTemplate;

    /**
     * 发送归还提醒消息
     * 现状是“取件后 2 小时”提醒一次：延迟固定 2 小时，由队列 TTL 控制
     * 不是“到期前 2 小时”。要按到期时间提醒，得用 order.getEndDate() 算延迟，改这里和队列 TTL
     *
     * @param orderId 订单id
     */
    public void sendRemind(Long orderId) {
        rabbitTemplate.convertAndSend(
                MqConstants.RETURN_DELAY_EXCHANGE,
                MqConstants.RETURN_REMIND_ROUTING_KEY,
                orderId);
        log.info("已发送归还提醒消息：orderId={}，2小时后提醒", orderId);
    }

    /**
     * 发送逾期检测消息（到应归还日期的当天结束时触发）
     *
     * 调用方：OrderServiceImpl.takeItem，事务提交后（afterCommit）调用
     * 只发消息，消息体是 orderId，延迟时长写在消息属性里
     * 用消息级 TTL 而不是队列 TTL：每个订单的 endDate 不同，队列 TTL 只能固定一个值
     * 消息级 TTL 有队头阻塞的缺点，但这个场景晚几分钟检测不算错
     *
     * @param orderId 订单id，Long；来自 takeItem 的订单主键
     * @param endDate 应归还日期，LocalDate；来自 order.getEndDate()，延迟算到这天 23:59:59
     */
    public void sendOverdueCheck(Long orderId, LocalDate endDate) {
        //1、算延迟时长：从"now"到"endDate 当天 23:59:59"
        //  为什么是当天结束：租到 18 号，18 号一整天都算租期内，19 号才算逾期
        LocalDateTime deadline = endDate.atTime(LocalTime.MAX);
        long delayMs = Duration.between(LocalDateTime.now(), deadline).toMillis();

        //2、已经过了期限，立即检测
        if (delayMs <= 0) {
            delayMs = 1000L;
        }

        //3、发消息时带上消息级 TTL
        final long ttl = delayMs;
        rabbitTemplate.convertAndSend(
                MqConstants.RETURN_DELAY_EXCHANGE,
                MqConstants.RETURN_OVERDUE_ROUTING_KEY,
                orderId,
                message -> {
                    message.getMessageProperties().setExpiration(String.valueOf(ttl));
                    return message;
                });

        log.info("已发送逾期检测消息：orderId={}，{} 毫秒后检测", orderId, ttl);
    }
}
