package com.qiyue.common.constant;

/**
 * 通用常量。
 * <p>放"到处都要用"的东西，业务常量按模块各自建类，不要全塞这里。
 */
public class CommonConstant {

    /** 请求头里的 token 字段名 */
    public static final String TOKEN_HEADER = "token";

    /** Redis key 前缀：登录态 */
    public static final String REDIS_LOGIN_PREFIX = "qiyue:login:";
    /** Redis key 前缀：验证码 */
    public static final String REDIS_CODE_PREFIX = "qiyue:code:";
    /** Redis key 前缀：验证码发送限流 */
    public static final String REDIS_CODE_LIMIT_PREFIX = "qiyue:code:limit:";
    /** Redis key 前缀：可租日历缓存 */
    public static final String REDIS_CALENDAR_PREFIX = "qiyue:calendar:";
    /** Redis key 前缀：装备型号详情缓存 */
    public static final String REDIS_ITEMMODEL_PREFIX = "qiyue:itemmodel:";
    /** Redis key 前缀：日订单号 */
    public static final String REDIS_ORDER_NO_PREFIX = "qiyue:order:";

    /** 登录态有效期（分钟） */
    public static final long LOGIN_TTL_MINUTES = 60L * 12;
    /** 验证码有效期（分钟） */
    public static final long CODE_TTL_MINUTES = 5L;
    /** 验证码发送间隔（秒） */
    public static final long CODE_SEND_INTERVAL_SECONDS = 60L;
    /** 同一手机号每天最多发几次验证码 */
    public static final long CODE_SEND_DAILY_LIMIT = 10L;
}
