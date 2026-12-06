package com.qiyue.mq;

/**
 * 消息队列常量
 * 命名规则：qiyue.{业务}.{用途}
 */
public class MqConstants {

    // ==================== 订单超时取消 ====================
    /**
     * 延迟交换机
     * 消息先进延迟队列等 15 分钟，到期变死信后走这个交换机
     */
    public static final String ORDER_DELAY_EXCHANGE = "qiyue.order.delay.exchange";

    /** 延迟队列（故意不配消费者，只用来等时间） */
    public static final String ORDER_DELAY_QUEUE = "qiyue.order.delay.queue";

    /** 延迟队列的路由键 */
    public static final String ORDER_DELAY_ROUTING_KEY = "qiyue.order.delay";

    /** 死信交换机（延迟到期的消息走这里） */
    public static final String ORDER_DLX_EXCHANGE = "qiyue.order.dlx.exchange";

    /** 超时处理队列（真正被消费的队列） */
    public static final String ORDER_TIMEOUT_QUEUE = "qiyue.order.timeout.queue";

    /** 超时处理队列的路由键 */
    public static final String ORDER_TIMEOUT_ROUTING_KEY = "qiyue.order.timeout";

    /** 重试队列（处理失败后等 30 秒再回来） */
    public static final String ORDER_RETRY_QUEUE = "qiyue.order.retry.queue";

    /** 重试队列的路由键 */
    public static final String ORDER_RETRY_ROUTING_KEY = "qiyue.order.retry";

    /** 最终失败队列（重试耗尽或消息读不懂，人工处理） */
    public static final String ORDER_FAILED_QUEUE = "qiyue.order.failed.queue";

    /** 最终失败队列的路由键 */
    public static final String ORDER_FAILED_ROUTING_KEY = "qiyue.order.failed";

    /** 消息头：当前重试次数 */
    public static final String HEADER_RETRY_COUNT = "x-retry-count";

    /** 最大重试次数 */
    public static final int MAX_RETRY_COUNT = 3;

    /** 延迟时间：订单超时未支付（毫秒） */
    public static final long ORDER_DELAY_MS = 15 * 60 * 1000L;

    /** 重试延迟：30 秒 */
    public static final long ORDER_RETRY_DELAY_MS = 30 * 1000L;

    // ==================== 归还提醒 / 逾期检测 ====================

    /**
     * 归还提醒交换机
     * 取件后固定 2 小时提醒用户；到 endDate 当天结束开始算逾期
     */
    public static final String RETURN_DELAY_EXCHANGE = "qiyue.return.delay.exchange";

    /** 归还提醒延迟队列（等 2 小时） */
    public static final String RETURN_REMIND_QUEUE = "qiyue.return.remind.queue";

    /** 归还提醒的路由键 */
    public static final String RETURN_REMIND_ROUTING_KEY = "qiyue.return.remind";

    /** 逾期检测延迟队列（等到应归还时间） */
    public static final String RETURN_OVERDUE_QUEUE = "qiyue.return.overdue.queue";

    /** 逾期检测的路由键 */
    public static final String RETURN_OVERDUE_ROUTING_KEY = "qiyue.return.overdue";

    /** 归还提醒的死信交换机 */
    public static final String RETURN_DLX_EXCHANGE = "qiyue.return.dlx.exchange";

    /** 提醒消息的处理队列 */
    public static final String RETURN_REMIND_HANDLE_QUEUE = "qiyue.return.remind.handle.queue";

    /** 提醒处理的路由键 */
    public static final String RETURN_REMIND_HANDLE_ROUTING_KEY = "qiyue.return.remind.handle";

    /** 逾期消息的处理队列 */
    public static final String RETURN_OVERDUE_HANDLE_QUEUE = "qiyue.return.overdue.handle.queue";

    /** 逾期处理的路由键 */
    public static final String RETURN_OVERDUE_HANDLE_ROUTING_KEY = "qiyue.return.overdue.handle";

    /** 归还提醒提前量：2 小时（毫秒） */
    public static final long RETURN_REMIND_AHEAD_MS = 2 * 60 * 60 * 1000L;
}
