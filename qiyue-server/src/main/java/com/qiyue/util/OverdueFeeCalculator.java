package com.qiyue.util;

import com.qiyue.config.QiyueProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 逾期费计算器
 *
 * 费率只有两档：
 *   逾期 1 天以内（含 1 天） → 日租金 × 1.5
 *   逾期超过 1 天           → 日租金 × 2.0
 *
 * 费用 = 日租金 × 费率 × 逾期天数，天数越多总价越高，没有封顶。
 * 配置里的 level2-days: 3 代码没用到，别被它误导。
 *
 * 费率从配置文件读，改费率不用改代码。
 */
@Component
@RequiredArgsConstructor
public class OverdueFeeCalculator {

    // 配置
    private final QiyueProperties properties;

    /**
     * 计算逾期费
     *
     * 调用方：OrderServiceImpl.calcAndSaveOverdueFee（定时扫描）、calcOverdueAtReturn（验收）
     * 纯计算，不查库、不写库
     * 逾期天数按自然日算：ChronoUnit.DAYS.between(应还日, 实际日)，当天还就不算逾期
     *
     * @param shouldReturnDate 应归还日期，LocalDate；订单的 endDate
     * @param actualReturnDate 实际归还日期，LocalDate；传 null 表示按今天 LocalDate.now()
     * @param dayPrice         日租金，BigDecimal；来自 item_model.day_price
     * @return 逾期费，BigDecimal；没逾期返回 0
     */
    public BigDecimal calc(LocalDate shouldReturnDate, LocalDate actualReturnDate,
                           BigDecimal dayPrice) {
        //1、算逾期天数
        LocalDate actual = (actualReturnDate == null) ? LocalDate.now() : actualReturnDate;
        // 逾期天数：实际日 - 应还日
        long overdueDays = ChronoUnit.DAYS.between(shouldReturnDate, actual);

        //2、没逾期，返回 0
        if (overdueDays <= 0) {
            return BigDecimal.ZERO;
        }

        //3、按阶梯费率算
        // cfg 逾期计费配置，类型 QiyueProperties.Overdue；来自 application.yml 的 qiyue.overdue 那一段
        QiyueProperties.Overdue cfg = properties.getOverdue();
        // rate 费率，BigDecimal；日租金的倍数，取 1.5 或 2.0
        BigDecimal rate;

        // overdueDays 逾期天数，int；由调用方算好传进来，这里不管怎么算出来的
        if (overdueDays <= cfg.getLevel1Days()) {                   // level1Days 配置是 1，即逾期不超过 1 天
            //3.1、第一档：超 1 天内
            rate = BigDecimal.valueOf(cfg.getLevel1Rate());          // 1.5 倍；用 valueOf 不用 new，new BigDecimal(1.5) 会变成 1.5000000000000002
        } else {
            //3.2、第二档：超 1 天以上
            rate = BigDecimal.valueOf(cfg.getLevel2Rate());          // 2.0 倍
        }

        //4、逾期费 = 日租金 × 费率 × 逾期天数
        //  保留两位小数，四舍五入
        return dayPrice.multiply(rate)                               // dayPrice 日租金，BigDecimal，从型号表查的；先乘费率
                .multiply(BigDecimal.valueOf(overdueDays))           // 再乘天数；int 要先转成 BigDecimal 才能乘
                .setScale(2, RoundingMode.HALF_UP);                  // 保留 2 位小数，第 3 位四舍五入；钱不能带 3 位小数

    }

    /**
     * 算逾期天数
     *
     * 调用方：calcAndSaveOverdueFee、checkReturn 拼押金流水描述、日志打印
     * 纯计算；和 calc 用同一套口径，保证“算出来的费用”和“文案里的天数”对得上
     *
     * @param shouldReturnDate 应归还日期，LocalDate；订单的 endDate
     * @param actualReturnDate 实际归还日期，LocalDate；null 表示按今天
     * @return 逾期天数，long；没逾期返回 0，不会返回负数
     */
    public long overdueDays(LocalDate shouldReturnDate, LocalDate actualReturnDate) {
        LocalDate actual = (actualReturnDate == null) ? LocalDate.now() : actualReturnDate;
        long days = ChronoUnit.DAYS.between(shouldReturnDate, actual);
        return Math.max(days, 0);
    }
}
