package com.qiyue.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 业务自定义配置（对应 application.yml 里的 {@code qiyue.*}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "qiyue")
public class QiyueProperties {

    private Jwt jwt = new Jwt();
    private Booking booking = new Booking();
    private Overdue overdue = new Overdue();

    @Data
    public static class Jwt {
        /** 签名密钥 */
        private String secretKey;
        /** 有效期（分钟） */
        private long ttlMinutes = 720;
    }

    @Data
    public static class Booking {
        /** 订单超时未支付自动取消的分钟数 */
        private int payTimeoutMinutes = 15;
        /** 到期前几小时提醒 */
        private int remindBeforeHours = 2;
    }

    @Data
    public static class Overdue {
        /** 第 1 档：超过几天开始按 level1Rate 计费 */
        private int level1Days = 1;
        /** 第 1 档费率（相对日租金） */
        private double level1Rate = 1.5;
        /** 第 2 档：超过几天开始按 level2Rate 计费 */
        private int level2Days = 3;
        /** 第 2 档费率 */
        private double level2Rate = 2.0;
    }
}
