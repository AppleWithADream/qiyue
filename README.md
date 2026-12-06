# 器约 · 摄影设备租赁履约平台

器约面向按天出租摄影器材的门店。会员可以按型号和日期查到具体设备，完成下单、模拟支付和归还。商家通过工作台完成交付、验收、损坏工单、押金结算和对账。

**技术栈**　JDK 17、Spring Boot 2.7、MyBatis-Plus、MySQL 8.0、Redis、RabbitMQ、Redisson

[本地演示前端](demo-web/README.md) · [关键实现](#关键实现) · [本机联调](#本机联调)

![器约业务总图，展示订单从待支付、取件和归还到验收结算的状态流转](docs/器约-业务图解/00-全项目总图.png)

## 验证记录

| 场景 | 观察到的结果 |
| --- | --- |
| 同一设备的档期争抢 | 14 个独立会员账号并发预订同一台设备的同一段 3 天档期，**1 个成功、13 个被业务拒绝**。数据库复核为 **1 笔新增订单、3 条档期**，三条档期均归属这一单。 |
| 待支付订单超时 | 向超时队列投递 1 条消息后，订单从待支付变为已取消，该订单的档期记录**剩 0 条**。 |
| 损坏工单结案 | 押金冻结 **500 元**，结案后扣减 **120 元**、退回 **380 元**，该订单进入已完成。 |

以上是本机功能联调记录。并发用例验证同一设备、同一租期的档期冲突和数据库落盘结果。

## 关键实现

| 问题 | 处理方式 | 源码入口 |
| --- | --- | --- |
| 同一台机器不能在同一天租给两个人 | 租期按起始日含、归还日不含拆为逐日档期，使用 `(item_id, date)` 联合唯一索引约束占用。订单、档期和待冻结押金在同一事务写入，任一天冲突就回滚本次下单。 | [下单事务](qiyue-server/src/main/java/com/qiyue/service/impl/OrderServiceImpl.java#L112) · [档期表](qiyue-server/src/main/resources/db/qiyue.sql#L76) |
| 支付和超时取消可能同时发生 | 两条路径均以待支付为条件更新订单。支付成功后冻结押金，取消后释放档期并作废未冻结的押金。下单提交后投递 15 分钟延迟消息，超时任务还有定时扫描补偿。 | [支付](qiyue-server/src/main/java/com/qiyue/service/impl/OrderServiceImpl.java#L253) · [超时取消](qiyue-server/src/main/java/com/qiyue/service/impl/OrderServiceImpl.java#L310) |
| 验收、工单和押金状态需要一致 | 商家取件后，会员申请归还，订单进入待验收。完好验收走全额解冻或按逾期费扣减。发现损坏时保留冻结并创建工单。结案事务结算押金，再推进符合完成条件的订单。冻结、扣减和退回分别写流水。 | [验收](qiyue-server/src/main/java/com/qiyue/service/impl/OrderServiceImpl.java#L623) · [工单结案](qiyue-server/src/main/java/com/qiyue/service/impl/DisputeServiceImpl.java#L126) · [押金扣减](qiyue-server/src/main/java/com/qiyue/service/impl/DepositServiceImpl.java#L177) |
| 发现账务与档期数据不一致 | 对账分别核对押金余额、订单占用档期、流水与余额。日终任务用 Redisson 锁控制多实例执行。型号热租榜用 Redis ZSet，支持从 MySQL 已完成订单重建。 | [对账](qiyue-server/src/main/java/com/qiyue/service/impl/ReconcileServiceImpl.java) · [日终任务](qiyue-server/src/main/java/com/qiyue/task/ReconcileTask.java#L45) |

## 演示路径

演示时用同一笔订单走完履约流程。会员在「装备 → 看设备与档期」选择设备，再下单和模拟支付。商家在「履约」确认取件，会员在「我的订单」申请归还，商家再验收。最后到「账务」核对订单对应的冻结余额、退回金额和流水。

会员通过本地验证码登录，登录态保存在 Redis。商家使用演示库中的账号，后端校验 JWT。演示页连接本机 Java 服务，业务数据来自后端。页面入口见 [前端说明](demo-web/README.md)。

### AI 辅助开发

我用 Codex 辅助搭建会员端和商家工作台，通过现有 Controller 核对接口路径、登录身份和订单操作。试用时发现，看某个型号下有哪些设备、哪些日期可租，需要先打开下单界面。我据此调整演示顺序，将设备台账、单机日历和下单确认拆开，商家端也为履约、工单、账务提供独立入口。

前端以原生 HTML、CSS 和 JavaScript 实现。浏览器经本机 Node 代理访问 Java 服务，后端连接失败时会在登录前显示连接状态。可以对照 [设备与档期页面](demo-web/equipment.mjs)、[订单页面](demo-web/orders.mjs) 和 [代理路由](demo-web/server.mjs) 看具体实现。

## 本机联调

1. 启动 MySQL、Redis 和 RabbitMQ。已有演示库直接使用。仅在空白演示库执行 [建库和种子脚本](qiyue-server/src/main/resources/db/qiyue.sql)，脚本包含 `DROP TABLE`。
2. 设置 `QIYUE_DB_PASSWORD` 和 `QIYUE_JWT_SECRET`。服务默认使用本机 MySQL、Redis 和 RabbitMQ，连接参数可以在本地配置中覆盖。新建演示库时，先为种子商家设置自己的演示口令。密码列按 [PasswordUtil.encode](qiyue-common/src/main/java/com/qiyue/common/util/PasswordUtil.java#L33) 写入哈希。

   ```sql
   USE qiyue;
   SET @demo_password = '换成本机演示口令';
   UPDATE shop SET password = SHA2(CONCAT(@demo_password, 'qiyue-2026'), 256) WHERE id = 1;
   SELECT phone FROM shop WHERE id = 1;
   ```

3. 在项目根目录打包并运行。也可在 IDEA 启动 `com.qiyue.QiyueApplication`。

   ```powershell
   $env:QIYUE_DB_PASSWORD = '填入本机 MySQL 密码'
   $env:QIYUE_JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
   mvn -pl qiyue-server -am package
   java -jar qiyue-server/build-out/qiyue-server-1.0-SNAPSHOT.jar
   ```

4. 在 `demo-web` 目录执行 `node server.mjs`（Node.js 18+），再打开 [演示前端](http://127.0.0.1:4176/)。前端默认转发到本机 8090，接口调试见 [Knife4j](http://127.0.0.1:8090/doc.html)。

## 当前边界

- 支付、押金冻结与退款是模拟记账。支付按待支付状态竞争，付款截止时间尚未作为独立校验。验收现场补算逾期费用时使用验收当天日期。
- 超时取消监听器显式 ACK，失败消息可进入重试或最终失败队列。归还提醒当前只写日志，提醒和逾期监听器还缺少显式 ACK。
- 完好验收或损坏结案后可能仍有占用档期，由对账报告。当前对账也会把未冻结押金纳入检查。损坏工单结案后可通过重建刷新热租榜。
- 设备与主要履约操作校验门店归属。商家押金、工单查询和结案仍缺逐单门店校验，运维入口按全库工作。
- 商家口令目前使用固定盐 SHA-256，仅用于本机演示。
