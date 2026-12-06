package com.qiyue.interceptor;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qiyue.common.constant.CommonConstant;
import com.qiyue.common.context.BaseContext;
import com.qiyue.common.result.Result;
import com.qiyue.common.util.JwtUtil;
import com.qiyue.config.QiyueProperties;
import com.qiyue.model.entity.Member;
import com.qiyue.service.MemberService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;

/**
 * 登录校验拦截器
 * 商家端校验jwt，会员端校验redis中的登录态
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final QiyueProperties properties;
    private final MemberService memberService;
    private final ObjectMapper objectMapper;

    /**
     * 校验登录状态，通过后把身份写进 ThreadLocal
     *
     * 调用方：Spring MVC 的拦截器链，WebMvcConfig 把它注册在 /admin/** 和 /user/** 上
     * 两条分支：/admin 解 JWT 拿 shopId；/user 查 Redis 登录态拿 memberId
     * 身份只写 BaseContext（ThreadLocal），不写库、不写 Redis（会员续期是在 getByToken 里做的）
     * 失败时返回 false 并自己写响应：HTTP 状态码给的是 200，业务码才是 401，
     *   因为拦截器里抛的异常进不了 GlobalExceptionHandler，只能自己写 response
     *
     * @param request  HttpServletRequest，Servlet 容器传入；uri 和 token 头都从这里取
     * @param response HttpServletResponse，Servlet 容器传入；失败时往它写 JSON
     * @param handler  本次请求对应的处理器，这里不用
     * @return true 放行；false 表示已经写出 401 响应，请求到此为止
     * @throws Exception 写响应输出流时可能抛 IO 异常
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws Exception {

        //1、获取请求路径和令牌
        String uri = request.getRequestURI();
        String token = request.getHeader(CommonConstant.TOKEN_HEADER);

        try {
            //2、商家端：校验jwt
            if (uri.startsWith("/admin")) {
                if (StrUtil.isBlank(token)) {
                    return writeUnauthorized(response, "未登录");
                }
                //2.1、解析令牌，取出商家id
                Long shopId = JwtUtil.parseId(properties.getJwt().getSecretKey(), token);
                //2.2、存入ThreadLocal
                BaseContext.setShopId(shopId);
                return true;
            }

            //3、会员端：校验redis中的登录态
            if (uri.startsWith("/user")) {
                if (StrUtil.isBlank(token)) {
                    return writeUnauthorized(response, "未登录");
                }
                //3.1、按令牌查会员（顺带续期）
                Member member = memberService.getByToken(token);
                if (member == null) {
                    return writeUnauthorized(response, "登录已过期，请重新登录");
                }
                //3.2、存入ThreadLocal
                BaseContext.setMemberId(member.getId());
                return true;
            }

            //4、其他路径（接口文档等）直接放行
            return true;

        } catch (Exception ex) {
            //5、令牌签名错误或已过期，按未登录处理
            log.debug("鉴权失败 uri={}, 原因={}", uri, ex.getMessage());
            return writeUnauthorized(response, "登录已失效，请重新登录");
        }
    }

    /**
     * 请求结束后清理 ThreadLocal
     *
     * 调用方：Spring MVC 在请求处理完成后回调。注意 preHandle 返回 false 时不会走到这里，
     *   但那条路本来就没往 ThreadLocal 写东西，所以不用补清理
     * 清的是 BaseContext 里的 shopId 和 memberId 两个值
     * 不清的后果：Tomcat 线程会被复用，下一个请求读到上一个用户的身份，就是串号
     *
     * @param request  HttpServletRequest，这里不用
     * @param response HttpServletResponse，这里不用
     * @param handler  本次请求的处理器，这里不用
     * @param ex       请求处理过程中抛出的异常，可能为 null，这里不用
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        //清理ThreadLocal，防止线程复用导致用户身份串号
        BaseContext.clear();
    }

    /**
     * 向前端写出未登录的响应
     * 拦截器里抛出的异常进不了全局异常处理器，所以要自己写response
     *
     * @param response 响应对象
     * @param msg      提示信息
     * @return false
     * @throws Exception
     */
    private boolean writeUnauthorized(HttpServletResponse response, String msg) throws Exception {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        Result<Void> body = Result.fail(Result.UNAUTHORIZED, msg);
        response.getOutputStream().write(
                objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
        return false;
    }
}
