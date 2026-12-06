package com.qiyue.common.result;

import lombok.Data;

import java.io.Serializable;

/**
 * 统一返回结果。
 * <p>所有接口都返回这个结构，前端只认三个字段：code / msg / data。
 *
 * @param <T> 业务数据类型
 */
@Data
public class Result<T> implements Serializable {

    /** 成功码 */
    public static final int SUCCESS = 200;
    /** 业务失败码（参数错误、状态不允许等） */
    public static final int BIZ_ERROR = 400;
    /** 未登录 */
    public static final int UNAUTHORIZED = 401;
    /** 无权限 */
    public static final int FORBIDDEN = 403;
    /** 系统异常 */
    public static final int SYSTEM_ERROR = 500;

    /** 状态码 */
    private int code;
    /** 提示信息 */
    private String msg;
    /** 业务数据 */
    private T data;

    private Result(int code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    public static <T> Result<T> success() {
        return new Result<>(SUCCESS, "ok", null);
    }

    public static <T> Result<T> success(T data) {
        return new Result<>(SUCCESS, "ok", data);
    }

    public static <T> Result<T> success(String msg, T data) {
        return new Result<>(SUCCESS, msg, data);
    }

    public static <T> Result<T> fail(String msg) {
        return new Result<>(BIZ_ERROR, msg, null);
    }

    public static <T> Result<T> fail(int code, String msg) {
        return new Result<>(code, msg, null);
    }

    /** 业务判断用：这个结果是不是成功 */
    public boolean isSuccess() {
        return this.code == SUCCESS;
    }
}
