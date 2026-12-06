package com.qiyue.config;

import com.qiyue.interceptor.AuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 配置：注册拦截器。
 * <p><b>拦截路径为什么在 addPathPatterns 里写，而不是在拦截器里判断</b>：
 * 路径匹配交给框架做更可靠；拦截器里再判断一次是防御性的双保险。
 * <p><b>排除路径说明</b>：
 * <ul>
 *   <li>{@code /admin/login}、{@code /user/login}、{@code /user/sendCode} —— 登录本身不需要 token</li>
 *   <li>{@code /doc.html}、{@code /webjars/**}、{@code /v3/**}、{@code /swagger-resources/**} —— 接口文档</li>
 * </ul>
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    // AuthInterceptor 是 Spring 容器里的 Bean，通过构造器注入；final 表示它不会被替换
    private final AuthInterceptor authInterceptor;

    /**
     * 注册拦截器。只在应用启动时执行一次，不是每个请求都执行。
     * @param registry Spring MVC 传进来的拦截器登记表，类型是 InterceptorRegistry
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)   // 把 authInterceptor 登记进去
                // 只拦这两个前缀；/** 表示该前缀下的任意多层路径
                .addPathPatterns("/admin/**", "/user/**")
                // 白名单：命中这些路径就不拦
                .excludePathPatterns(
                        "/admin/login",           // 商家登录，这时候还没有 token
                        "/user/login",            // 会员登录，用验证码换 token
                        "/user/sendCode",         // 发验证码，登录前调用
                        "/doc.html",              // Knife4j 文档首页
                        "/webjars/**",            // 文档静态资源
                        "/v3/**",                 // OpenAPI 3 接口描述
                        "/swagger-resources/**",  // 旧版 Swagger 资源
                        "/favicon.ico"            // 浏览器图标
                );
    }
}
