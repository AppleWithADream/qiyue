package com.qiyue.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import springfox.documentation.builders.ApiInfoBuilder;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.service.ApiInfo;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;

/**
 * Knife4j / Swagger 配置。
 * <p>访问地址：http://localhost:8090/doc.html
 * <p><b>注意</b>：springfox 3.0.0 在 Spring Boot 2.6+ 下必须配
 * {@code spring.mvc.pathmatch.matching-strategy=ant_path_matcher}，
 * 否则启动会抛 NPE（已在 application.yml 里配好）。
 */
@Configuration
public class Knife4jConfig {

    @Bean
    public Docket adminDocket() {
        return new Docket(DocumentationType.OAS_30)
                .groupName("商家端")
                .apiInfo(apiInfo("器约 · 商家端"))
                .select()
                // 只扫带 @Api 注解且路径以 /admin 开头的接口
                .apis(RequestHandlerSelectors.basePackage("com.qiyue.controller"))
                .paths(PathSelectors.ant("/admin/**"))
                .build();
    }

    @Bean
    public Docket userDocket() {
        return new Docket(DocumentationType.OAS_30)
                .groupName("会员端")
                .apiInfo(apiInfo("器约 · 会员端"))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.qiyue.controller"))
                .paths(PathSelectors.ant("/user/**"))
                .build();
    }

    private ApiInfo apiInfo(String title) {
        return new ApiInfoBuilder()
                .title(title)
                .description("装备租赁履约平台接口文档")
                .version("1.0")
                .build();
    }
}
