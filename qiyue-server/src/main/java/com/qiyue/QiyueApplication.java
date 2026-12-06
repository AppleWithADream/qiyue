package com.qiyue;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * 器约启动类。
 * <p>本机演示默认监听 8090 端口。
 * <p>{@code @EnableScheduling} 是给日终对账和逾期兜底扫描用的。
 */
@SpringBootApplication
@EnableTransactionManagement
@EnableScheduling
@MapperScan("com.qiyue.mapper")
public class QiyueApplication {

    public static void main(String[] args) {
        SpringApplication.run(QiyueApplication.class, args);
    }
}
