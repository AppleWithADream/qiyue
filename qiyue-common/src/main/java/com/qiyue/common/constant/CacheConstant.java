package com.qiyue.common.constant;

/**
 * Redis 缓存相关的常量
 */
public class CacheConstant {

    /** 装备型号详情缓存前缀，完整 key：qiyue:cache:itemmodel:{id} */
    public static final String ITEM_MODEL_KEY = "qiyue:cache:itemmodel:";

    /** 可租日历缓存前缀，完整 key：qiyue:cache:calendar:{itemId}:{start}:{end} */
    public static final String CALENDAR_KEY = "qiyue:cache:calendar:";

    /** 热租榜（ZSet），成员是型号id，分数是租赁次数 */
    public static final String HOT_MODEL_KEY = "qiyue:hot:model";

    /** 空值缓存的占位符（防穿透用） */
    public static final String NULL_VALUE = "";

    /** 型号详情缓存时长（分钟） */
    public static final long ITEM_MODEL_TTL_MINUTES = 30L;

    /** 日历缓存时长（分钟） */
    public static final long CALENDAR_TTL_MINUTES = 10L;

    /** 空值缓存时长（分钟），要短，否则数据补上了还查不到 */
    public static final long NULL_TTL_MINUTES = 2L;

    /** 重建缓存时的互斥锁前缀 */
    public static final String REBUILD_LOCK_KEY = "qiyue:lock:rebuild:";
}
