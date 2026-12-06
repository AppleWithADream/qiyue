package com.qiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.constant.CacheConstant;
import com.qiyue.common.exception.BizException;
import com.qiyue.config.QiyueProperties;
import com.qiyue.mapper.BookingDayMapper;
import com.qiyue.mapper.DepositMapper;
import com.qiyue.mapper.ItemMapper;
import com.qiyue.mapper.ItemModelMapper;
import com.qiyue.mapper.RentOrderMapper;
import com.qiyue.mapper.ShopMapper;
import com.qiyue.model.dto.RentOrderDTO;
import com.qiyue.model.dto.ReturnCheckDTO;
import com.qiyue.model.entity.BookingDay;
import com.qiyue.model.entity.Deposit;
import com.qiyue.model.entity.Dispute;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.model.entity.Shop;
import com.qiyue.model.vo.OrderSubmitVO;
import com.qiyue.model.vo.OrderVO;
import com.qiyue.mq.OrderTimeoutProducer;
import com.qiyue.mq.ReturnRemindProducer;
import com.qiyue.service.DepositService;
import com.qiyue.service.DisputeService;
import com.qiyue.service.HotModelService;
import com.qiyue.service.OrderService;
import com.qiyue.util.OrderNoWorker;
import com.qiyue.util.OverdueFeeCalculator;
import com.qiyue.util.CacheClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 订单服务实现类
 * 下单是这个项目最核心的业务：要同时保证"订单落库"和"档期占用"两件事原子完成
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    // 订单表操作，对应 rent_order 表：查订单、改状态、条件更新
    private final RentOrderMapper rentOrderMapper;

    // 档期表操作，对应 booking_day 表：一天一行，下单插、取消删
    private final BookingDayMapper bookingDayMapper;

    // 机器表操作，对应 item 表：查这台机器存不存在、状态是不是可租
    private final ItemMapper itemMapper;

    // 型号表操作，对应 item_model 表：主要拿来取日租金和押金
    private final ItemModelMapper itemModelMapper;

    // 店铺表操作，对应 shop 表：拼订单 VO 时查店铺名
    private final ShopMapper shopMapper;

    // 押金表操作，对应 deposit 表：只在作废未支付订单时直接改，其余走 depositService
    private final DepositMapper depositMapper;

    // 押金业务：冻结、解冻、扣减都在它里面，它自己管状态校验和流水
    private final DepositService depositService;

    // 工单业务：验收发现损坏时开工单，结案后由它推订单完成
    private final DisputeService disputeService;

    // 订单号生成器：下单时生成 orderNo，保证不重复
    private final OrderNoWorker orderNoWorker;

    // 超时消息发送：下单事务提交后发延迟消息，到点没支付就自动取消
    private final OrderTimeoutProducer orderTimeoutProducer;

    // 归还相关消息发送：取件后发归还提醒，同时按 endDate 发逾期检测
    private final ReturnRemindProducer returnRemindProducer;

    // 逾期费计算器：按逾期天数 × 日租金 × 倍率算钱
    private final OverdueFeeCalculator overdueFeeCalculator;

    // 热租榜：订单真正完成时给型号 +1 分
    private final HotModelService hotModelService;

    // Redis 缓存工具：下单、取消、完成之后删这台机器的日历缓存
    private final CacheClient cacheClient;

    // 项目配置：取 booking.payTimeoutMinutes，告诉前端多少分钟内要付款
    private final QiyueProperties properties;

    /**
     * 创建租赁订单：插订单 + 占档期，两件事在同一个事务里，要么都成要么都回滚
     *
     * @param dto      前端提交的下单参数，类型 RentOrderDTO，四个字段 itemId/startDate/endDate/remark
     *                 来源：HTTP 请求体 JSON，OrderController#submit 的 @RequestBody 反序列化而来，不是数据库查的
     * @param memberId 下单会员的 id，类型 Long
     *                 来源：BaseContext.getMemberId() 读 ThreadLocal，值由 AuthInterceptor 校验令牌通过后写入
     * @return 订单提交结果，类型 OrderSubmitVO，含订单id、订单号、租金、押金、总金额、状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderSubmitVO submit(RentOrderDTO dto, Long memberId) {
        //1、校验参数
        checkParam(dto);

        //2、查机器，校验存在且可租
        Item item = itemMapper.selectById(dto.getItemId());
        if (item == null) {
            throw new BizException("装备不存在");
        }
        if (item.getStatus() == null || item.getStatus() != 1) {
            throw new BizException("该装备当前不可租（维修中或已停租）");
        }

        //3、查型号，拿价格
        ItemModel model = itemModelMapper.selectById(item.getModelId());
        if (model == null || model.getStatus() == null || model.getStatus() != 1) {
            throw new BizException("该型号已下架");
        }

        //4、算天数和金额
        //1、算租几天：半开区间，12-06 到 12-31 算 25 天，不是 26 天
        long dayCount = ChronoUnit.DAYS.between(dto.getStartDate(), dto.getEndDate());

        //2、算租金：日租金 × 天数，用 BigDecimal 是为了金额不丢精度
        BigDecimal itemAmount = model.getDayPrice().multiply(BigDecimal.valueOf(dayCount));

        //3、取押金：型号里配多少就是多少，不按天算
        BigDecimal depositAmount = model.getDepositAmount();

        //5、拼订单实体：前端给的(机器、日期、备注) + 库里查的(店铺、金额) + 系统生成(订单号、状态、时间)
        RentOrder order = new RentOrder();
        order.setOrderNo(orderNoWorker.nextOrderNo());      // 订单号，Redis 发号，格式 QY+日期+6位序号
        order.setMemberId(memberId);                        // 下单人，从登录态取，不是前端传的
        order.setShopId(item.getShopId());                  // 店铺，从机器上取，防止前端拿别家的机器下单
        order.setItemId(item.getId());                      // 租的是具体哪一台，不是型号
        order.setStartDate(dto.getStartDate());             // 起租日，含这一天
        order.setEndDate(dto.getEndDate());                 // 归还日，不含这一天（半开区间）
        order.setDayCount((int) dayCount);                  // 共几天，等于后面插 booking_day 的行数
        order.setItemAmount(itemAmount);                    // 租金快照，型号以后改价不影响这单
        order.setDepositAmount(depositAmount);              // 押金快照，同上
        order.setOverdueFee(BigDecimal.ZERO);               // 逾期费初始 0，后面算出来再改
        order.setStatus(RentOrder.PENDING_PAY);             // 状态 1，待支付
        order.setRemark(dto.getRemark());                   // 用户备注，可以不填
        order.setCreateTime(LocalDateTime.now());           // 创建时间，手动塞，项目没配自动填充
        order.setUpdateTime(LocalDateTime.now());           // 更新时间，同上

        //6、插入订单，拿到自增id
        rentOrderMapper.insert(order);

        //7、按天拆行占档期：租 2 天就拆成 2 行，一天一行
        //  这里是防超订的核心：唯一索引 (item_id, date) 会让重复插入直接失败

        //   days 是还没插库的档期行，List<BookingDay>
        List<BookingDay> days = new ArrayList<>();
        //   cursor 是游标，LocalDate 类型，从起租日开始往后走
        LocalDate cursor = dto.getStartDate();

        //   半开区间：走到归还日前一天就停。12-05 到 12-07 只插 12-05、12-06
        while (cursor.isBefore(dto.getEndDate())) {
            BookingDay day = new BookingDay();
            day.setItemId(item.getId());          // 哪台机器，来自上面查出来的 item
            day.setDate(cursor);                  // 哪一天，就是当前游标
            day.setOrderId(order.getId());        // 被哪个订单占的，id 是上一步 insert 回填的自增主键
            day.setStatus(1);                     // 固定写 1，这个字段查询时没人读，属于历史遗留
            day.setCreateTime(LocalDateTime.now());
            days.add(day);                        // 先攒进列表，不在这里插库
            cursor = cursor.plusDays(1);          // 游标往后挪一天
        }

        //8、逐条插入，靠 uk_item_date 唯一索引挡并发
        //   索引是 (item_id, date)，同一台机器同一天只能存在一条记录
        try {
            for (BookingDay day : days) {
                bookingDayMapper.insert(day);
            }
        } catch (DuplicateKeyException e) {
            //  唯一索引冲突 = 这几天里有人在同时抢，事务会整体回滚
            //  注意：这里必须把数据库异常翻译成人话，不能让 500 堆栈直接抛给前端
            log.warn("档期冲突，订单回滚：itemId={}, {} ~ {}", item.getId(), dto.getStartDate(), dto.getEndDate());
            throw new BizException("所选日期已被他人预订，请换个时间或换台机器");
        }

        //8、创建押金记录（此时未冻结，支付时才冻）
        depositService.create(order.getId(), depositAmount);

        //8.1、删掉这台机器的日历缓存
        //  日历缓存 TTL 10 分钟，不删的话下一个用户看到的还是“这几天可租”，其实已经被自己订走了
        cacheClient.deleteByPattern(
                CacheConstant.CALENDAR_KEY + item.getId() + ":*");

        //9、事务提交后再发延迟消息
        //   为什么不直接发：消息比 commit 早，消费者可能查不到这笔订单
        //   （事务没提交，别的连接看不见），handleTimeout 会把"查不到"当成
        //   "订单已删除"直接 return，这条消息就白发了

        //  orderIdForMsg 是订单 id 的副本：匿名内部类只能捕获 final 变量
        final Long orderIdForMsg = order.getId();

        //  TransactionSynchronizationManager：Spring 的事务钩子管理器，
        //    把代码挂到事务的某个阶段执行；afterCommit 就是"提交成功后"这个阶段
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // 走到这里说明事务已经提交，订单已经落库，可以安全发消息了
                // 事务回滚就不会进来，所以回滚时不用补发
                orderTimeoutProducer.send(orderIdForMsg);
            }
        });

        log.info("下单成功：orderNo={}, itemId={}, {} ~ {}, 金额={}",
                order.getOrderNo(), item.getId(), dto.getStartDate(), dto.getEndDate(), itemAmount);

        //10、封装返回：前端拿这些字段跳订单详情页、做倒计时
        OrderSubmitVO vo = new OrderSubmitVO();
        vo.setId(order.getId());                 // 订单主键，后续支付、查详情都要用它
        vo.setOrderNo(order.getOrderNo());       // 订单号，页面标题展示
        vo.setStartDate(order.getStartDate());   // 起租日，含这一天
        vo.setEndDate(order.getEndDate());       // 归还日，不含这一天
        vo.setDayCount(order.getDayCount());     // 租几天
        vo.setItemAmount(itemAmount);            // 租金
        vo.setDepositAmount(depositAmount);      // 押金
        vo.setTotalAmount(itemAmount.add(depositAmount));  // 总价 = 租金 + 押金，现场算，库里不存
        vo.setStatus(order.getStatus());          // 状态 1 待支付
        vo.setCreateTime(order.getCreateTime());  // 下单时间
        vo.setPayTimeoutMinutes(properties.getBooking().getPayTimeoutMinutes()); // 多少分钟内要付款，前端拿去倒计时
        return vo;
    }

    /**
     * 模拟支付：把订单从待支付改成已支付，并冻结押金
     *
     * 调用方：OrderController.pay（POST /user/order/pay/{orderId}）
     * 写 rent_order 表（status、payTime），再由 freeze 写 deposit 表
     * 两个都写成功才提交；freeze 抛异常，订单状态跟着回滚，不会出现“已支付但押金没冻”
     * 和超时取消抢状态靠第 4 步的条件更新：谁先把 status 从 1 改走谁赢，另一边 updated=0
     *
     * @param orderId  订单id，Long；来自路径变量 @PathVariable
     * @param memberId 会员id，Long；来自 BaseContext.getMemberId()，是 AuthInterceptor 查 Redis 登录态拿到的
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void pay(Long orderId, Long memberId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、校验归属
        if (!order.getMemberId().equals(memberId)) {
            throw new BizException("无权操作他人的订单");
        }

        //3、校验状态：只有待支付才能支付
        if (order.getStatus() != RentOrder.PENDING_PAY) {
            throw new BizException("订单状态不是待支付，无法支付");
        }

        //4、条件更新：只有数据库里还是"待支付"，才能改成"已支付"
        //   update(null, wrapper)：第一个参数传 null，表示不走实体，
        //     set 全部写在 wrapper 里（传实体会用实体里的非空字段做 set）
        //   eq(id, orderId)          —— 更新哪一单
        //   eq(status, PENDING_PAY)  —— 关键：只有状态还是待支付才更新
        //   set(status, PAID)        —— 改成已支付
        //   set(payTime, now)        —— 记支付时间
        //   set(updateTime, now)     —— 显式更新（库里有 ON UPDATE，这里是双保险）
        LocalDateTime now = LocalDateTime.now();
        int updated = rentOrderMapper.update(null, Wrappers.<RentOrder>lambdaUpdate()
                .eq(RentOrder::getId, orderId)
                .eq(RentOrder::getStatus, RentOrder.PENDING_PAY)
                .set(RentOrder::getStatus, RentOrder.PAID)
                .set(RentOrder::getPayTime, now)
                .set(RentOrder::getUpdateTime, now));
        // updated 是影响行数。等于 0 说明没更新到：
        //   要么状态已经不是待支付（被超时取消抢先改了 6，或者已经付过了）
        if (updated == 0) {
            throw new BizException("订单状态不是待支付，无法支付");
        }

        //5、抢到状态后再冻结押金；冻结失败，已支付状态也跟着事务回滚
        depositService.freeze(orderId);

        log.info("支付成功：orderId={}, orderNo={}, 租金={}, 押金={}",
                order.getId(), order.getOrderNo(), order.getItemAmount(), order.getDepositAmount());
    }

    /**
     * 处理超时订单：仍是待支付的订单会被取消并释放档期
     *
     * 调用方：OrderTimeoutListener.handleTimeoutOrder，消息来自 OrderTimeoutProducer.send 在下单提交后发的延迟消息
     * 写 rent_order（status→6）、删 booking_day 行、清日历缓存、作废 deposit 记录
     * 失败抛异常，消费者据此决定重试还是转失败队列；事务回滚后什么都没改
     * 订单不存在直接 return 不抛异常：消费者会 ack，不会无限重试
     *
     * @param orderId 订单id，Long；来自 MQ 消息体，Producer 在下单事务提交后写进去的
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleTimeout(Long orderId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);

        //2、订单不存在，忽略（可能被物理删除了）
        if (order == null) {
            log.warn("订单不存在，忽略：orderId={}", orderId);
            return;
        }

        //3、状态已变更，不用取消
        //  已支付的订单和重复投递的取消消息都在这里跳过
        if (order.getStatus() != RentOrder.PENDING_PAY) {
            log.info("订单状态已变更，无需取消：orderId={}, status={}", orderId, order.getStatus());
            return;
        }

        //4、只有数据库里仍是待支付，才能取消订单
        //  如果支付先改了状态，这里更新不到订单，后面不能再释放档期或作废押金
        int updated = rentOrderMapper.update(null, Wrappers.<RentOrder>lambdaUpdate()
                .eq(RentOrder::getId, orderId)
                .eq(RentOrder::getStatus, RentOrder.PENDING_PAY)
                .set(RentOrder::getStatus, RentOrder.CANCELLED)
                .set(RentOrder::getCancelReason, "订单超时未支付，自动取消")
                .set(RentOrder::getUpdateTime, LocalDateTime.now()));
        if (updated == 0) {
            log.info("订单状态已变更，无需取消：orderId={}", orderId);
            return;
        }

        //5、释放档期（删掉这个订单占的 booking_day 行）
        bookingDayMapper.delete(
                Wrappers.<BookingDay>lambdaQuery().eq(BookingDay::getOrderId, orderId));

        //5.1、清掉这台机器的日历缓存
        //  为什么要清：档期行已经删了，但 Redis 里可能还缓存着"这几天不可租"，
        //  不清的话用户要在 TTL（10分钟）内一直看到错误的日历
        evictCalendarCache(order.getItemId());

        //6、处理押金
        //  未支付的订单押金还没冻结，直接把押金记录作废（金额归零）
        //  否则会出现"账不平"：amount=500，但 frozen+deducted+refunded=0
        cancelDeposit(orderId);

        log.info("订单超时已取消并释放档期：orderId={}, orderNo={}", orderId, order.getOrderNo());
    }

    /**
     * 清掉某台机器的全部日历缓存
     *
     * 调用方：submit（下单后）、handleTimeout（取消后），都是本类内部私有调用
     * 只删 Redis key，不碰数据库
     * 失败只记日志、不抛出：最坏是日历脏读 10 分钟，比让订单主流程回滚轻
     *
     * 日历缓存的 key 是 qiyue:cache:calendar:{itemId}:{start}:{end}，
     * 同一台机器查不同日期区间会有多个 key，所以要用模式匹配批量删。
     *
     * 用 SCAN 不用 KEYS：KEYS 是 O(N) 全库扫描，会阻塞 Redis 单线程；
     * SCAN 分批遍历，把一次长阻塞拆成多次短阻塞。
     *
     * @param itemId 机器id，Long；为空时直接跳过，不报错
     */
    private void evictCalendarCache(Long itemId) {
        if (itemId == null) {
            return;
        }
        try {
            cacheClient.deleteByPattern(
                    CacheConstant.CALENDAR_KEY + itemId + ":*");
        } catch (Exception e) {
            //  缓存清理失败不能影响订单取消，只记日志
            //  最坏情况是日历脏读 10 分钟，比订单取消失败轻得多
            log.error("清理日历缓存失败：itemId={}", itemId, e);
        }
    }

    /**
     * 作废未支付订单的押金记录
     *
     * 调用方：handleTimeout，本类内部私有调用
     * 只改 deposit 表的 amount（置 0），不改 rent_order、不写流水
     * 押金已冻结时跳过：那是资金操作，得走解冻流程，不能在这里直接抹掉
     *
     * @param orderId 订单id，Long；来自 handleTimeout 的入参
     */
    private void cancelDeposit(Long orderId) {                        // orderId 订单id，Long，来自 handleTimeout
        //1、查押金
        Deposit deposit = depositMapper.getByOrderId(orderId);        // deposit 押金实体，Deposit，一单一条
        if (deposit == null) {
            return;                                                    // 没记录直接跳过
        }

        //2、只在"未冻结"状态才作废
        if (deposit.getStatus() != Deposit.NOT_FROZEN) {               // status 押金状态，Integer，1未冻结 2冻结中 3已解冻 4已扣减
            log.warn("押金已冻结，跳过作废：orderId={}, status={}", orderId, deposit.getStatus());
            return;                                                    // 已冻结的要走解冻流程，不能在这抹掉
        }

        //3、金额归零，让账重新平
        deposit.setAmount(BigDecimal.ZERO);                            // amount 押金总额，BigDecimal，下单时抄自型号 depositAmount（如500）
        deposit.setFrozenAmount(BigDecimal.ZERO);                      // frozenAmount 已冻结额，BigDecimal，本来0
        deposit.setDeductedAmount(BigDecimal.ZERO);                    // deductedAmount 已扣减额，BigDecimal，本来0
        deposit.setRefundedAmount(BigDecimal.ZERO);                    // refundedAmount 已退回额，BigDecimal，本来0
        deposit.setUpdateTime(LocalDateTime.now());                    // updateTime 更新时间，LocalDateTime，不自动填
        depositMapper.updateById(deposit);                             // 按主键更新，只写非 null 字段

        log.info("未支付订单的押金记录已作废：orderId={}", orderId);
    }

    /**
     * 查询会员自己的订单列表
     *
     * @param memberId 会员id
     * @param status   状态，null 查全部
     * @return 订单列表
     */
    @Override
    public List<OrderVO> listMyOrders(Long memberId, Integer status) {
        //1、查订单
        List<RentOrder> orders = rentOrderMapper.selectList(
                Wrappers.<RentOrder>lambdaQuery()
                        .eq(RentOrder::getMemberId, memberId)
                        .eq(status != null, RentOrder::getStatus, status)
                        .orderByDesc(RentOrder::getId));

        //2、转成 VO
        List<OrderVO> result = new ArrayList<>(orders.size());
        for (RentOrder order : orders) {
            result.add(toVO(order));
        }
        return result;
    }

    /**
     * 查询订单详情
     *
     * @param orderId  订单id
     * @param memberId 会员id
     * @return 订单详情
     */
    @Override
    public OrderVO getDetail(Long orderId, Long memberId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、校验归属
        if (!order.getMemberId().equals(memberId)) {
            throw new BizException("无权查看他人的订单");
        }

        //3、转 VO
        return toVO(order);
    }

    /**
     * 订单实体转 VO
     *
     * @param order 订单
     * @return VO
     */
    private OrderVO toVO(RentOrder order) {
        OrderVO vo = new OrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setItemId(order.getItemId());
        vo.setShopId(order.getShopId());
        vo.setStartDate(order.getStartDate());
        vo.setEndDate(order.getEndDate());
        vo.setDayCount(order.getDayCount());
        vo.setItemAmount(order.getItemAmount());
        vo.setDepositAmount(order.getDepositAmount());
        vo.setOverdueFee(order.getOverdueFee());
        vo.setStatus(order.getStatus());
        vo.setStatusText(statusText(order.getStatus()));
        vo.setCancelReason(order.getCancelReason());
        vo.setRemark(order.getRemark());
        vo.setCreateTime(order.getCreateTime());
        vo.setPayTime(order.getPayTime());
        vo.setTakeTime(order.getTakeTime());
        vo.setReturnTime(order.getReturnTime());
        vo.setFinishTime(order.getFinishTime());

        //补充机器和型号信息
        Item item = itemMapper.selectById(order.getItemId());
        if (item != null) {
            vo.setSerialNo(item.getSerialNo());
            ItemModel model = itemModelMapper.selectById(item.getModelId());
            if (model != null) {
                vo.setModelName(model.getName());
            }
        }

        //补充商家信息
        Shop shop = shopMapper.selectById(order.getShopId());
        if (shop != null) {
            vo.setShopName(shop.getName());
            vo.setShopAddress(shop.getAddress());
        }

        //补充押金状态
        Deposit deposit = depositMapper.getByOrderId(order.getId());
        if (deposit != null) {
            vo.setDepositStatus(deposit.getStatus());
        }
        return vo;
    }

    /**
     * 商家确认取件：订单从“已支付”推到“使用中”
     *
     * 调用方：ShopOrderController.take（POST /admin/order/{orderId}/take）
     * 写 rent_order 表：status→3、takeTime→当前时间
     * 同时登记两条延迟消息（归还提醒 2 小时、逾期检测按 endDate），都在事务提交后才发
     * 失败抛异常，状态不动，消息也不会发（afterCommit 根本不会执行）
     *
     * @param orderId 订单id，Long；来自路径变量 @PathVariable
     * @param shopId  商家id，Long；来自 BaseContext.getShopId()，是 AuthInterceptor 解 JWT 写进去的
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void takeItem(Long orderId, Long shopId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、校验归属
        if (!order.getShopId().equals(shopId)) {
            throw new BizException("无权操作其他店铺的订单");
        }

        //3、只有"已支付"才能取件
        if (order.getStatus() != RentOrder.PAID) {
            throw new BizException("订单当前状态不允许取件：" + statusText(order.getStatus()));
        }

        //4、转为使用中
        order.setStatus(RentOrder.IN_USE);
        order.setTakeTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        rentOrderMapper.updateById(order);

        //5、发归还提醒和逾期检测消息（事务提交后再发）
        final Long oid = orderId;                                          // oid 订单id，Long，拷一份给匿名内部类用（内部类只能捕获不变量）
        final LocalDate endDate = order.getEndDate();                      // endDate 应归还日期，LocalDate，来自查出来的订单
        TransactionSynchronizationManager.registerSynchronization(         // 注册事务同步回调，挂到当前事务上
                new TransactionSynchronization() {                             // 匿名实现，接口里全是 default 空方法，只覆盖要用的
                    @Override
                    public void afterCommit() {                                // 事务提交成功后才执行，避免消费者查不到订单
                        returnRemindProducer.sendRemind(oid);                  // 发归还提醒，队列TTL 2小时
                        returnRemindProducer.sendOverdueCheck(oid, endDate);   // 发逾期检测，消息级TTL算到 endDate 当天23:59:59
                    }
                });

        log.info("商家确认取件：orderId={}, orderNo={}", orderId, order.getOrderNo());
    }

    /**
     * 会员申请归还：订单从“使用中”推到“待验收”
     *
     * 调用方：OrderController.applyReturn（POST /user/order/return/{orderId}）
     * 写 rent_order 表：status→4、returnTime→当前时间
     * 只推状态，不算钱、不开工单、不碰押金，那些都在商家验收时做
     * 失败抛异常，状态不动
     *
     * @param orderId  订单id，Long；来自路径变量 @PathVariable
     * @param memberId 会员id，Long；来自 BaseContext.getMemberId()，是 AuthInterceptor 查 Redis 登录态拿到的
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyReturn(Long orderId, Long memberId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、校验归属
        if (!order.getMemberId().equals(memberId)) {
            throw new BizException("无权操作他人的订单");
        }

        //3、只有"使用中"才能申请归还
        if (order.getStatus() != RentOrder.IN_USE) {
            throw new BizException("订单当前状态不允许归还：" + statusText(order.getStatus()));
        }

        //4、转为待验收
        order.setStatus(RentOrder.PENDING_CHECK);
        order.setReturnTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        rentOrderMapper.updateById(order);

        log.info("会员申请归还：orderId={}, orderNo={}", orderId, order.getOrderNo());
    }

    /**
     * 商家验收：订单、押金、工单三套状态机在这里交汇
     *
     * 完好 → 押金结算完（有逾期先扣逾期费）→ 订单完成
     * 损坏 → 开工单 → 订单停在待验收，等工单结案再扣押金（R1：订单完成前押金必须结算完）
     *
     * @param dto    验收参数，类型 ReturnCheckDTO，五个字段 orderId/result/damageDesc/claimAmount/photo
     *               来源：HTTP 请求体 JSON，ShopOrderController#check 的 @RequestBody 反序列化而来
     * @param shopId 操作店铺的 id，类型 Long
     *               来源：BaseContext.getShopId() 读 ThreadLocal，值由 AuthInterceptor 解析商家 JWT 后写入，不是前端传的
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void checkReturn(ReturnCheckDTO dto, Long shopId) {
        //1、校验参数
        if (dto.getOrderId() == null) {
            throw new BizException("订单id不能为空");
        }
        if (dto.getResult() == null || (dto.getResult() != 1 && dto.getResult() != 2)) {
            throw new BizException("验收结论只能是 1（完好）或 2（有损坏）");
        }

        //2、查订单
        RentOrder order = rentOrderMapper.selectById(dto.getOrderId());
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //3、校验归属
        if (!order.getShopId().equals(shopId)) {
            throw new BizException("无权操作其他店铺的订单");
        }

        //4、只有"待验收"才能验收
        if (order.getStatus() != RentOrder.PENDING_CHECK) {
            throw new BizException("订单当前状态不允许验收：" + statusText(order.getStatus()));
        }

        //5、分两种情况处理
        if (dto.getResult() == 1) {
            //5.1、先算逾期费（如果逾期了）
            //  逾期费从押金里扣，所以必须排在解冻前面
            //  overdueFee 是逾期费，BigDecimal 类型，由 calcOverdueAtReturn 按“逾期天数 × 日租金 × 倍率”算出来
            BigDecimal overdueFee = calcOverdueAtReturn(order);

            if (overdueFee.signum() > 0) {
                //5.1.1、有逾期费：从押金里扣，剩余退回
                //  deductAndUnfreeze 三个参数：orderId 订单id、overdueFee 要扣的钱（BigDecimal）、最后一个串是写进押金流水的原因
                depositService.deductAndUnfreeze(order.getId(), overdueFee,
                        "逾期 " + overdueFeeCalculator.overdueDays(order.getEndDate(), null)
                                + " 天，扣除逾期费 " + overdueFee + " 元");
            } else {
                //5.1.2、没逾期：全额解冻
                depositService.unfreezeAll(order.getId(), "归还验收完好，全额退还");
            }

            //5.2、押金结算完，订单才能完成（R1 规则）
            order.setStatus(RentOrder.FINISHED);
            order.setFinishTime(LocalDateTime.now());
            order.setUpdateTime(LocalDateTime.now());
            rentOrderMapper.updateById(order);

            //5.2.1、热租榜计数 +1（只在订单真正完成时计数）
            recordHotRank(order.getItemId());

            //5.2.2、清掉这台机器的日历缓存
            //  订单完成后这台机器在租期内仍然是"已占"状态（档期行没删），
            //  但用户查日历时应该看到真实的占用情况，所以清一次让下次查询重新算
            evictCalendarCache(order.getItemId());

            log.info("验收完好，订单完成：orderId={}, orderNo={}, 逾期费={}",
                    order.getId(), order.getOrderNo(), overdueFee);

        } else {
            //5.3、有损坏：开工单，订单停在待验收
            //  注意：这里不能直接扣押金，必须等工单结案（R2 规则）
            if (dto.getClaimAmount() == null || dto.getClaimAmount().signum() <= 0) {
                throw new BizException("有损坏时必须填写索赔金额");
            }
            if (dto.getClaimAmount().compareTo(order.getDepositAmount()) > 0) {
                throw new BizException("索赔金额不能超过押金");
            }

            disputeService.create(order.getId(), Dispute.TYPE_DAMAGE,
                    dto.getClaimAmount(), dto.getDamageDesc());
            //  create 四个参数：orderId 订单id、TYPE_DAMAGE 工单类型、claimAmount 索赔金额、damageDesc 损坏描述
            //  索赔金额和描述都来自 dto，也就是商家在验收页面填的表单

            log.warn("验收发现损坏，已开工单待协商：orderId={}, 索赔={}",
                    order.getId(), dto.getClaimAmount());
        }
    }

    /**
     * 商家查询订单列表
     *
     * @param shopId 商家id
     * @param status 状态，null 查全部
     * @return 订单列表
     */
    @Override
    public List<OrderVO> listShopOrders(Long shopId, Integer status) {
        //1、查订单
        List<RentOrder> orders = rentOrderMapper.selectList(
                Wrappers.<RentOrder>lambdaQuery()
                        .eq(RentOrder::getShopId, shopId)
                        .eq(status != null, RentOrder::getStatus, status)
                        .orderByDesc(RentOrder::getId));

        //2、转成 VO
        List<OrderVO> result = new ArrayList<>(orders.size());
        for (RentOrder order : orders) {
            result.add(toVO(order));
        }
        return result;
    }

    /**
     * 按id查订单（内部调用用，不校验归属）
     *
     * @param orderId 订单id
     * @return 订单
     */
    @Override
    public RentOrder getById(Long orderId) {
        return rentOrderMapper.selectById(orderId);
    }

    /**
     * 计算并保存逾期费（暂算，只写回订单，不扣钱）
     *
     * 调用方：OverdueScanTask.scanOverdue（每天 2 点兜底扫描）、ReturnOverdueListener.handle（MQ 到点触发）
     * 写 rent_order 表的 overdue_fee 字段，不动押金、不写流水
     * 订单不在“使用中/待验收”时直接返回，不写库、不抛异常
     * 逾期费 = 日租金 × 费率 × 逾期天数，费率按阶梯：超 1 天内 1.5 倍，超 1 天以上 2 倍
     *
     * @param orderId 订单id，Long；来自定时任务扫出来的订单id
     * @return 逾期费，BigDecimal；状态不对时返回订单已有的值或 0
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal calcAndSaveOverdueFee(Long orderId) {
        //1、查订单
        RentOrder order = rentOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException("订单不存在");
        }

        //2、只有"使用中"或"待验收"才可能逾期
        if (order.getStatus() != RentOrder.IN_USE
                && order.getStatus() != RentOrder.PENDING_CHECK) {
            return order.getOverdueFee() == null ? BigDecimal.ZERO : order.getOverdueFee();
        }

        //3、查型号拿日租金
        Item item = itemMapper.selectById(order.getItemId());
        if (item == null) {
            return BigDecimal.ZERO;
        }
        ItemModel model = itemModelMapper.selectById(item.getModelId());
        if (model == null) {
            return BigDecimal.ZERO;
        }

        //4、算逾期费
        BigDecimal fee = overdueFeeCalculator.calc(
                order.getEndDate(), null, model.getDayPrice());

        //5、写回订单
        order.setOverdueFee(fee);
        order.setUpdateTime(LocalDateTime.now());
        rentOrderMapper.updateById(order);

        log.info("计算逾期费：orderId={}, 逾期天数={}, 费用={}",
                orderId, overdueFeeCalculator.overdueDays(order.getEndDate(), null), fee);
        return fee;
    }

    /**
     * 归还验收时算逾期费
     * 优先采信已有的暂算费：MQ 逾期检测或定时扫描算过的正数，直接用，不重算
     * 没有才现场算，用的是 LocalDate.now()（今天），不是订单里的 returnTime 字段
     *
     * @param order 订单
     * @return 逾期费
     */
    private BigDecimal calcOverdueAtReturn(RentOrder order) {
        //1、先看有没有算过
        if (order.getOverdueFee() != null && order.getOverdueFee().signum() > 0) {
            return order.getOverdueFee();
        }

        //2、没算过，现场算（按今天日期，不是订单里的 returnTime）
        //机器
        Item item = itemMapper.selectById(order.getItemId());
        if (item == null) {
            return BigDecimal.ZERO;
        }
        //型号
        ItemModel model = itemModelMapper.selectById(item.getModelId());
        if (model == null) {
            return BigDecimal.ZERO;
        }

        BigDecimal fee = overdueFeeCalculator.calc(
                order.getEndDate(), LocalDate.now(), model.getDayPrice());

        //3、写回订单，让流水和详情能看到
        if (fee.signum() > 0) {
            order.setOverdueFee(fee);
            rentOrderMapper.updateById(order);
        }
        return fee;
    }

    /**
     * 记一次热租榜计数
     * 先查机器拿型号id，再给 ZSet 加 1
     *
     * @param itemId 机器id
     */
    private void recordHotRank(Long itemId) {
        try {
            Item item = itemMapper.selectById(itemId);
            if (item != null) {
                hotModelService.recordRent(item.getModelId());
            }
        } catch (Exception e) {
            //  热租榜失败不能影响订单完成，只记日志
            log.error("热租榜计数失败：itemId={}", itemId, e);
        }
    }

    /**
     * 订单状态转文字
     *
     * @param status 状态码
     * @return 文字
     */
    private String statusText(Integer status) {
        if (status == null) {
            return "";
        }
        switch (status) {
            case RentOrder.PENDING_PAY:
                return "待支付";
            case RentOrder.PAID:
                return "已支付";
            case RentOrder.IN_USE:
                return "使用中";
            case RentOrder.PENDING_CHECK:
                return "待验收";
            case RentOrder.FINISHED:
                return "已完成";
            case RentOrder.CANCELLED:
                return "已取消";
            default:
                return "未知";
        }
    }

    /**
     * 校验下单参数
     *
     * @param dto 下单参数
     */
    private void checkParam(RentOrderDTO dto) {
        if (dto.getItemId() == null) {
            throw new BizException("请选择要租的装备");
        }
        if (dto.getStartDate() == null || dto.getEndDate() == null) {
            throw new BizException("请选择起止日期");
        }
        if (!dto.getStartDate().isBefore(dto.getEndDate())) {
            throw new BizException("结束日期必须晚于开始日期");
        }
        //  不能租过去的日期
        if (dto.getStartDate().isBefore(LocalDate.now())) {
            throw new BizException("不能预订过去的日期");
        }
        //  区间长度限制
        if (java.time.temporal.ChronoUnit.DAYS.between(dto.getStartDate(), dto.getEndDate()) > 90) {
            throw new BizException("一次最多租90天");
        }
    }
}
