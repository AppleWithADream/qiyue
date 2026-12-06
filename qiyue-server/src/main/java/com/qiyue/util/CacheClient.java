package com.qiyue.util;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.qiyue.common.constant.CacheConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * 缓存工具类
 *
 * 解决三个经典问题：
 *   1. 缓存穿透：查不存在的数据，请求全打到数据库
 *   2. 缓存击穿：热点 key 过期瞬间，大量请求同时打到数据库
 *   3. 缓存雪崩：大量 key 同时过期
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheClient {

    private final StringRedisTemplate redisTemplate;

    /**
     * 普通查询：先查缓存，没有就查库并回填
     * 带空值缓存（防穿透）和随机 TTL（防雪崩）
     *
     * 调用方：ItemServiceImpl.getModel（型号详情），其他读多写少的查询也能复用
     * 只读写 Redis，不写数据库
     * 返回值 null 有两种含义：缓存里记着“不存在”，或者库里真没有。调用方不用区分
     *
     * @param keyPrefix  key 前缀，String；调用方传 CacheConstant.ITEM_MODEL_KEY
     * @param id         业务id，ID（泛型）；拼在 key 后面，一般就是主键
     * @param type       返回类型，Class<R>；JSON 反序列化用
     * @param dbFallback 查库逻辑，Function<ID,R>；一般是 mapper::selectById
     * @param ttl        缓存基准时长，Long
     * @param unit       时长单位，TimeUnit；配合 ttl 用
     * @return 查询结果，可能是 null
     */
    public <R, ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type,
                                          Function<ID, R> dbFallback,
                                          Long ttl, TimeUnit unit) {
        String key = keyPrefix + id;

        //1、查缓存
        String json = redisTemplate.opsForValue().get(key);

        //2、缓存里有正常值，直接返回
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toBean(json, type);
        }

        //3、缓存里是空串，说明之前查过但不存在 → 直接返回 null，不查库（防穿透）
        if (json != null) {
            return null;
        }

        //4、缓存没有，查数据库
        R result = dbFallback.apply(id);

        //5、数据库也没有 → 缓存空值，TTL 设短（防穿透）
        if (result == null) {
            redisTemplate.opsForValue().set(key, CacheConstant.NULL_VALUE,
                    Duration.ofMinutes(CacheConstant.NULL_TTL_MINUTES));
            return null;
        }

        //6、数据库有 → 回填缓存，TTL 加随机值（防雪崩）
        //  为什么要随机：如果一批 key 同时设置同样的 TTL，它们会同时过期，
        //  那一瞬间所有请求都打到数据库，就是雪崩
        long randomTtl = ttl + (long) (Math.random() * 600);
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(result),
                randomTtl, unit);

        return result;
    }

    /**
     * 带互斥锁的查询：防缓存击穿
     * 热点 key 过期时，只让一个线程去重建缓存，其他线程等待后读缓存
     *
     * @param keyPrefix  key 前缀
     * @param id         业务id
     * @param type       返回类型
     * @param dbFallback 查库逻辑
     * @param ttl        缓存时长
     * @param unit       时长单位
     * @param <R>        返回类型
     * @param <ID>       id 类型
     * @return 查询结果
     */
    public <R, ID> R queryWithMutex(String keyPrefix, ID id, Class<R> type,
                                    Function<ID, R> dbFallback,
                                    Long ttl, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = CacheConstant.REBUILD_LOCK_KEY + id;

        //1、查缓存
        String json = redisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toBean(json, type);
        }
        if (json != null) {
            return null;
        }

        //2、缓存没有，尝试抢锁重建
        //  SETNX 成功 = 我是负责重建的那个线程
        Boolean locked = redisTemplate.opsForValue()
                .setIfAbsent(lockKey, "1", Duration.ofSeconds(10));

        if (Boolean.FALSE.equals(locked)) {
            //3、抢锁失败 → 说明别人在重建，等一会儿再查缓存
            sleepQuietly(50);
            //  递归重试，没有次数上限：重建线程一直失败、或锁一直被别的请求占着，
            //  就会一直递归下去，最终栈溢出。要做成有限次得自己加计数器
            return queryWithMutex(keyPrefix, id, type, dbFallback, ttl, unit);
        }

        try {
            //4、抢到锁，二次检查缓存（可能别人已经建好了）
            json = redisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(json)) {
                return JSONUtil.toBean(json, type);
            }

            //5、查库
            R result = dbFallback.apply(id);

            //6、数据库没有，缓存空值
            if (result == null) {
                redisTemplate.opsForValue().set(key, CacheConstant.NULL_VALUE,
                        Duration.ofMinutes(CacheConstant.NULL_TTL_MINUTES));
                return null;
            }

            //7、回填缓存
            long randomTtl = ttl + (long) (Math.random() * 600);
            redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(result),
                    randomTtl, unit);
            return result;

        } finally {
            //8、释放锁
            //  注意：这里没做"判断是不是自己的锁"，
            //  因为 TTL 10 秒足够重建，且即使误删也是删自己的锁（同一业务）
            //  严格做法应该用 Lua 脚本比对 value，本项目场景简单先不做
            redisTemplate.delete(lockKey);
        }
    }

    /**
     * 写缓存（不查询，只设置）
     *
     * @param key   完整 key
     * @param value 值
     * @param ttl   时长
     * @param unit  单位
     */
    public void set(String key, Object value, Long ttl, TimeUnit unit) {
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), ttl, unit);
    }

    /**
     * 读缓存原值
     *
     * @param key 完整 key
     * @return JSON 字符串，不存在返回 null；空串表示之前查过但不存在
     */
    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    /**
     * 缓存空值（防穿透）
     *
     * @param key 完整 key
     */
    public void setNull(String key) {
        redisTemplate.opsForValue().set(key, CacheConstant.NULL_VALUE,
                Duration.ofMinutes(CacheConstant.NULL_TTL_MINUTES));
    }

    /**
     * 删缓存
     *
     * @param key 完整 key
     */
    public void delete(String key) {
        redisTemplate.delete(key);
    }

    /**
     * 按模式批量删（用 SCAN，不用 KEYS）
     *
     * 调用方：OrderServiceImpl.evictCalendarCache、DisputeServiceImpl.finishOrder
     * 只删 Redis key，不碰数据库
     * KEYS 会阻塞 Redis 单线程，key 多时整个 Redis 卡死；SCAN 按 count 1000 分批遍历，
     *   把一次长阻塞拆成多次短阻塞
     *
     * @param pattern 匹配模式，String；如 "qiyue:cache:calendar:5:*"
     */
    public void deleteByPattern(String pattern) {
        try (org.springframework.data.redis.core.Cursor<byte[]> cursor =
                     redisTemplate.execute((org.springframework.data.redis.core.RedisCallback<
                             org.springframework.data.redis.core.Cursor<byte[]>>) connection ->
                             connection.scan(org.springframework.data.redis.core.ScanOptions
                                     .scanOptions().match(pattern).count(1000).build()))) {
            if (cursor == null) {
                return;
            }
            while (cursor.hasNext()) {
                redisTemplate.delete(new String(cursor.next()));
            }
        }
    }

    /**
     * 安静地睡一会儿，被打断也不抛异常
     *
     * @param millis 毫秒
     */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
