package com.qiyue.util;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 全局唯一订单号生成器
 * 用 Redis 自增保证多实例下不重复，格式：日期前缀 + 当天自增序号
 *
 * 为什么不用时间戳：
 *   只使用当前时间戳时，同一毫秒内的并发订单可能撞号。
 *   Redis 的 INCR 是原子操作，天然不重复。
 */
@Component
@RequiredArgsConstructor
public class OrderNoWorker {

    private final StringRedisTemplate redisTemplate;

    /** 日期格式化，用于 key 和前缀 */
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 生成订单号
     * 格式：QY + yyyyMMdd + 6 位序号，如 QY20261109000001
     *
     * @return 订单号
     */
    public String nextOrderNo() {
        //1、拼当天的 key，每天一个计数器
        String today = LocalDateTime.now().format(DAY_FORMAT);
        String key = "qiyue:order:no:" + today;

        //2、自增（Redis 的 INCR 是原子操作）
        Long seq = redisTemplate.opsForValue().increment(key);

        //3、给计数器设置过期时间（7 天），避免 key 无限累积
        //  只在第一次创建时设置，避免每次都重置过期时间
        if (seq != null && seq == 1L) {
            redisTemplate.expire(key, Duration.ofDays(7));
        }

        //4、拼成订单号，序号补足 6 位
        return "QY" + today + String.format("%06d", seq == null ? 1L : seq);
    }
}
