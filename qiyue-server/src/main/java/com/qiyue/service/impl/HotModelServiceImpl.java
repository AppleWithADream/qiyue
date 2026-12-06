package com.qiyue.service.impl;

import com.qiyue.common.constant.CacheConstant;
import com.qiyue.mapper.ItemMapper;
import com.qiyue.mapper.ItemModelMapper;
import com.qiyue.mapper.RentOrderMapper;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.entity.RentOrder;
import com.qiyue.model.vo.HotModelVO;
import com.qiyue.service.HotModelService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 热租榜实现类
 *
 * 为什么用 ZSet：
 *   ZSet 的成员唯一（型号id不会重复），分数可累加（ZINCRBY），
 *   取排行榜直接 ZREVRANGE，这些都是原生支持，不用自己算。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotModelServiceImpl implements HotModelService {

    // 依赖
    private final StringRedisTemplate redisTemplate;
    private final ItemModelMapper itemModelMapper;
    private final ItemMapper itemMapper;
    private final RentOrderMapper rentOrderMapper;

    /**
     * 记一次租赁：热租榜上的分数 +1
     *
     * 调用方：OrderServiceImpl.checkReturn，验收完好、订单真正完成时
     * 只改 Redis 的 ZSet，不写库
     * modelId 为 null 直接返回，不报错
     *
     * @param modelId 型号id，Long；来自 item.getModelId()，不是订单里的 itemId
     */
    @Override
    public void recordRent(Long modelId) {
        if (modelId == null) {
            return;
        }
        //ZINCRBY：给这个成员的分数 +1，成员不存在就创建
        redisTemplate.opsForZSet().incrementScore(
                CacheConstant.HOT_MODEL_KEY,       // ZSet 的 key，就是 "qiyue:hot:model"
                String.valueOf(modelId),           // member，型号id 转成字符串
                1);                                // 分数加多少
        log.debug("热租榜计数 +1：modelId={}", modelId);
    }

    /**
     * 查热租榜前 N 名
     *
     * 调用方：HotModelController.topN，会员端首页
     * 只读 Redis 加一次批量查 item_model，不写任何数据
     * 型号被删了但还在榜上会跳过，所以返回条数可能少于 topN
     *
     * @param topN 前几名，int；来自 URL 参数，默认 10。Controller 没校验范围，
     *             传 0 或负数时 topN-1 变成负下标，Redis 负下标表示从末尾倒数，会返回整个榜单
     * @return 榜单，按分数从高到低；没有数据返回空列表
     */
    @Override
    public List<HotModelVO> topN(int topN) {
        //1、从 ZSet 倒序取前 N 名（分数高的在前）
        Set<ZSetOperations.TypedTuple<String>> tuples =
                redisTemplate.opsForZSet()
                        .reverseRangeWithScores(CacheConstant.HOT_MODEL_KEY, 0, topN - 1);

        if (tuples == null || tuples.isEmpty()) {
            return new ArrayList<>();
        }

        //2、取出型号id和分数
        List<Long> modelIds = new ArrayList<>();
        Map<Long, Long> scoreMap = new java.util.HashMap<>();
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            if (tuple.getValue() == null) {
                continue;
            }
            Long modelId = Long.valueOf(tuple.getValue());
            modelIds.add(modelId);
            scoreMap.put(modelId, tuple.getScore() == null ? 0L : tuple.getScore().longValue());
        }

        if (modelIds.isEmpty()) {
            return new ArrayList<>();
        }

        //3、批量查型号信息（一次查询，不要在循环里查）
        List<ItemModel> models = itemModelMapper.selectBatchIds(modelIds);
        Map<Long, ItemModel> modelMap = models.stream()
                .collect(Collectors.toMap(ItemModel::getId, Function.identity()));

        //4、组装 VO，按榜单顺序
        List<HotModelVO> result = new ArrayList<>(modelIds.size());
        long rank = 1;
        for (Long modelId : modelIds) {
            ItemModel model = modelMap.get(modelId);
            if (model == null) {
                //  型号被删了但榜单里还有，跳过
                continue;
            }
            HotModelVO vo = new HotModelVO();
            vo.setRank(rank++);
            vo.setModelId(modelId);
            vo.setModelName(model.getName());
            vo.setBrand(model.getBrand());
            vo.setDayPrice(model.getDayPrice());
            vo.setDepositAmount(model.getDepositAmount());
            vo.setRentCount(scoreMap.get(modelId));
            result.add(vo);
        }
        return result;
    }

    /**
     * 查某个型号的排名
     *
     * @param modelId 型号id
     * @return 排名，从 1 开始；不在榜上返回 null
     */
    @Override
    public Long rank(Long modelId) {
        //ZREVRANK 返回从 0 开始的下标，+1 才是排名
        Long index = redisTemplate.opsForZSet()
                .reverseRank(CacheConstant.HOT_MODEL_KEY, String.valueOf(modelId));
        return index == null ? null : index + 1;
    }

    /**
     * 重建榜单：先清空 ZSet，再按数据库里已完成订单重新统计
     *
     * 调用方：ReconcileController.rebuild（运维接口，路径见该类），没有定时任务
     * 先删 Redis 的 ZSet，再查 rent_order（status=5），逐单查 item 拿 modelId，最后批量写回 ZSet
     * 中间失败会留下空榜或半截榜：清空和写回不在一个事务里，Redis 也回滚不了
     *   要修只能重新点一次 rebuild
     */
    @Override
    public void rebuild() {
        log.info("开始重建热租榜");

        //1、先清空旧榜单
        redisTemplate.delete(CacheConstant.HOT_MODEL_KEY);

        //2、查所有已完成订单
        List<RentOrder> orders = rentOrderMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<RentOrder>()
                        .eq("status", RentOrder.FINISHED));

        if (orders.isEmpty()) {
            log.info("没有已完成订单，榜单为空");
            return;
        }

        //3、按型号统计次数
        Map<Long, Long> countMap = new java.util.HashMap<>();
        for (RentOrder order : orders) {
            //  订单里存的是 itemId，要先查机器才能拿到 modelId
            Item item = itemMapper.selectById(order.getItemId());
            if (item == null) {
                continue;
            }
            countMap.merge(item.getModelId(), 1L, Long::sum);
        }

        //4、批量写入 ZSet
        for (Map.Entry<Long, Long> entry : countMap.entrySet()) {
            redisTemplate.opsForZSet().add(
                    CacheConstant.HOT_MODEL_KEY,
                    String.valueOf(entry.getKey()),
                    entry.getValue());
        }

        log.info("热租榜重建完成，共 {} 个型号", countMap.size());
    }
}
