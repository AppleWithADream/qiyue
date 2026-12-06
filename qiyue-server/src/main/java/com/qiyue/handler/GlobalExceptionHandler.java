package com.qiyue.handler;

import com.qiyue.common.exception.BizException;
import com.qiyue.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理。
 * <p>作用：不让任何异常信息（堆栈、SQL、类名）泄露给前端，统一转成 {@code Result}。
 * <p><b>为什么 {{@code @RestControllerAdvice}} 只处理异常不够</b>：
 * 它接不住拦截器里抛的异常（拦截器在进入 Controller 之前执行），
 * 所以拦截器的错误自己要写回 response，见 {@code AuthInterceptor}。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常：可以预期的错误，按普通提示返回 */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBizException(BizException e) {
        log.warn("业务异常：{}", e.getMessage());
        return Result.fail(e.getCode(), e.getMessage());
    }

    /** 参数校验失败（@Valid 触发） */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public Result<Void> handleValidException(Exception e) {
        String msg = "参数校验失败";
        if (e instanceof MethodArgumentNotValidException ex) {
            FieldError err = ex.getBindingResult().getFieldError();
            if (err != null) {
                msg = err.getDefaultMessage();
            }
        } else if (e instanceof BindException ex) {
            FieldError err = ex.getBindingResult().getFieldError();
            if (err != null) {
                msg = err.getDefaultMessage();
            }
        }
        log.warn("参数校验失败：{}", msg);
        return Result.fail(Result.BIZ_ERROR, msg);
    }

    /** 兜底：所有没被上面接住的异常 */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        // 完整堆栈只进日志，不给前端
        log.error("系统异常", e);
        return Result.fail(Result.SYSTEM_ERROR, "系统繁忙，请稍后再试");
    }
}
