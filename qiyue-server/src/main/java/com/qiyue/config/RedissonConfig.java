package com.qiyue.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 配置
 *
 * 为什么用 Redisson 而不是自己写 SETNX：
 *   1. 有看门狗（watchdog）：业务没跑完自动续期锁，不会出现"锁过期但业务还在跑"
 *   2. 可重入：同一线程可以重复加锁
 *   3. 解锁是 Lua 脚本，保证"判断是不是自己的锁 + 删除"原子
 *
 * 版本说明：用 3.13.6（和黑马点评一致，本地仓库有，且兼容 Spring Boot 2.7）
 */
@Configuration
public class RedissonConfig {

    @Value("${spring.redis.host}")
    private String host;

    @Value("${spring.redis.port}")
    private String port;

    @Value("${spring.redis.database:1}")
    private int database;

    /**
     * 单机模式 Redisson 客户端
     *
     * @return 客户端
     */
    @Bean
    public RedissonClient redissonClient() {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database);
        return Redisson.create(config);
    }
}
