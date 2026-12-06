package com.qiyue.service;

import com.qiyue.model.vo.HotModelVO;

import java.util.List;

/**
 * 热租榜服务
 * 用 Redis ZSet 实现：成员是型号id，分数是租赁次数
 */
public interface HotModelService {

    /**
     * 记一次租赁（订单完成时调用）
     * ZINCRBY 给分数 +1
     *
     * @param modelId 型号id
     */
    void recordRent(Long modelId);

    /**
     * 查热租榜前 N 名
     *
     * @param topN 前几名
     * @return 榜单
     */
    List<HotModelVO> topN(int topN);

    /**
     * 查某个型号的热度排名
     *
     * @param modelId 型号id
     * @return 排名，从 1 开始；不在榜上返回 null
     */
    Long rank(Long modelId);

    /**
     * 重建榜单（从数据库统计历史订单）
     * 用于榜单数据丢失或需要校正时
     */
    void rebuild();
}
