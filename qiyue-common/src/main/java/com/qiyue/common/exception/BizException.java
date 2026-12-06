package com.qiyue.common.exception;

/**
 * 业务异常。
 * <p>凡是可以预期的错误（参数不对、状态不允许、没有权限）都抛这个，
 * 由全局异常处理器统一转成 {@code Result}。
 * <p>不继承 {@code RuntimeException} 之外的东西，因为要能穿过 {@code @Transactional} 触发回滚。
 */
public class BizException extends RuntimeException {

    /** 错误码，默认 400 */
    private final int code;

    public BizException(String msg) {
        super(msg);
        this.code = 400;
    }

    public BizException(int code, String msg) {
        super(msg);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
