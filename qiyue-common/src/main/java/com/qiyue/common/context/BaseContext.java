package com.qiyue.common.context;

/**
 * 当前登录用户上下文。
 * <p>拦截器校验完 token 后，把 shopId 或 memberId 放进来；
 * service 层直接用 {@code BaseContext.getShopId()} / {@code getMemberId()} 取，不用层层传参。
 * <p><b>必须记得 remove</b>：ThreadLocal 在线程池里会被复用，
 * 不 remove 会导致下一个请求读到上一个用户的身份（串号），也会造成内存泄漏。
 */
public class BaseContext {

    private static final ThreadLocal<Long> SHOP_ID = new ThreadLocal<>();
    private static final ThreadLocal<Long> MEMBER_ID = new ThreadLocal<>();

    // ---------- 商家端 ----------

    public static void setShopId(Long shopId) {
        SHOP_ID.set(shopId);
    }

    public static Long getShopId() {
        return SHOP_ID.get();
    }

    // ---------- 会员端 ----------

    public static void setMemberId(Long memberId) {
        MEMBER_ID.set(memberId);
    }

    public static Long getMemberId() {
        return MEMBER_ID.get();
    }

    // ---------- 清理 ----------

    /** 请求结束必须调用，否则线程复用会串号 */
    public static void clear() {
        SHOP_ID.remove();
        MEMBER_ID.remove();
    }
}
