package com.qiyue.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.qiyue.common.constant.CacheConstant;
import com.qiyue.common.exception.BizException;
import com.qiyue.mapper.BookingDayMapper;
import com.qiyue.mapper.ItemMapper;
import com.qiyue.mapper.ItemModelMapper;
import com.qiyue.model.entity.BookingDay;
import com.qiyue.model.entity.Item;
import com.qiyue.model.entity.ItemModel;
import com.qiyue.model.vo.CalendarVO;
import com.qiyue.model.vo.ItemModelVO;
import com.qiyue.service.BookingService;
import com.qiyue.util.CacheClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 档期服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final ItemMapper itemMapper;
    private final ItemModelMapper itemModelMapper;
    private final BookingDayMapper bookingDayMapper;
    //  缓存工具
    private final CacheClient cacheClient;

    /**
     * 查询某台机器在某个区间的可租日历
     *
     * 调用方：BookingController.getCalendar（GET /user/booking/calendar/{itemId}）
     * 先查 Redis，再查 booking_day 表，最后回填缓存（TTL 10 分钟）
     * 机器不存在时往缓存写空值（防穿透），然后抛异常
     * 缓存命中空串时直接抛“装备不存在”，不会去查库
     *
     * @param itemId 机器id，Long；来自路径变量 @PathVariable
     * @param start  起始日（含），LocalDate；来自 URL 参数 @RequestParam，格式 yyyy-MM-dd
     * @param end    结束日（不含），LocalDate；同上，查询区间是 [start, end)
     * @return 日历对象，含可租日期、被占日期、全部可租标记
     */
    @Override
    public CalendarVO getCalendar(Long itemId, LocalDate start, LocalDate end) {
        //1、校验日期区间
        checkDateRange(start, end);

        //2、先查缓存
        //  key 组成：前缀 + 机器id + 起止日期，日期不同就是不同的 key
        String cacheKey = CacheConstant.CALENDAR_KEY
                + itemId + ":" + start + ":" + end;
        String cached = cacheClient.get(cacheKey);
        if (cached != null) {
            if (cached.isEmpty()) {
                //  空串 = 之前查过不存在
                throw new BizException("装备不存在");
            }
            return JSONUtil.toBean(cached, CalendarVO.class);
        }

        //3、查机器
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            //  缓存空值防穿透
            cacheClient.setNull(cacheKey);
            throw new BizException("装备不存在");
        }

        //3、查型号（为了拿型号名）
        ItemModel model = itemModelMapper.selectById(item.getModelId());

        //4、查这段时间被占用的日期
        //  注意：区间是半开区间 [start, end)，SQL 条件为 date >= start AND date < end
        List<BookingDay> booked = bookingDayMapper.listByItemAndRange(itemId, start, end);

        //5、组装日历
        CalendarVO vo = buildCalendar(item, model, start, end, booked);

        //6、写缓存
        //  TTL 设 10 分钟，比型号详情短——因为档期变化频繁，
        //  缓存太久会导致用户看到"可租"但实际已被订
        cacheClient.set(cacheKey, vo,
                CacheConstant.CALENDAR_TTL_MINUTES,
                TimeUnit.MINUTES);

        return vo;
    }

    /**
     * 查询某型号下所有机器的可租情况
     *
     * 调用方：BookingController.getModelCalendar（GET /user/booking/calendar/model/{modelId}）
     * 不走缓存，每次都直接查库：一台机器一次 listByItemAndRange，型号下几台就查几次
     * 只统计物理可租的机器（维修中、停租的不参与）
     *
     * @param modelId 型号id，Long；来自路径变量 @PathVariable
     * @param start   起始日（含），LocalDate；来自 URL 参数 @RequestParam
     * @param end     结束日（不含），LocalDate；查询区间 [start, end)
     * @return 每台机器一个 CalendarVO
     */
    @Override
    public List<CalendarVO> getModelCalendar(Long modelId, LocalDate start, LocalDate end) {
        //1、校验日期区间
        checkDateRange(start, end);

        //2、查型号
        ItemModel model = itemModelMapper.selectById(modelId);
        if (model == null) {
            throw new BizException("型号不存在");
        }

        //3、查这个型号下所有"可租"的机器
        //  注意：维修中、停租的机器不参与，它们物理上就不可租
        List<Item> items = itemMapper.listAvailableByModel(modelId);

        //4、逐台组装日历
        List<CalendarVO> result = new ArrayList<>(items.size());
        for (Item item : items) {
            //4.1、查这段时间被占用的日期
            List<BookingDay> booked = bookingDayMapper.listByItemAndRange(item.getId(), start, end);
            //4.2、组装日历
            result.add(buildCalendar(item, model, start, end, booked));
        }
        return result;
    }

    /**
     * 查询首页可租型号列表
     *
     * 调用方：BookingController.listAvailableModels（GET /user/booking/models）
     * 不走缓存，每台机器都调一次 countOccupied，型号多、机器多时这是 N×M 次查询
     * 失败只可能是日期校验异常，不读也不写任何数据
     *
     * @param start 起始日（含），LocalDate；来自 URL 参数 @RequestParam
     * @param end   结束日（不含），LocalDate；查询区间 [start, end)
     * @return 每个型号的机器总数 + 这段时间真能租的数量
     */
    @Override
    public List<ItemModelVO> listAvailableModels(LocalDate start, LocalDate end) {
        //1、校验日期区间
        checkDateRange(start, end);

        //2、查所有上架的型号
        List<ItemModel> models = itemModelMapper.selectList(
                Wrappers.<ItemModel>lambdaQuery().eq(ItemModel::getStatus, 1));

        //3、逐个型号统计"这段时间真的能租的机器数"
        List<ItemModelVO> result = new ArrayList<>(models.size());
        for (ItemModel model : models) {
            ItemModelVO vo = BeanUtil.copyProperties(model, ItemModelVO.class);

            //3.1、该型号下物理可租的机器
            List<Item> items = itemMapper.listAvailableByModel(model.getId());

            //3.2、逐台检查这段时间有没有被占满
            int availableCount = 0;
            for (Item item : items) {
                int occupied = bookingDayMapper.countOccupied(item.getId(), start, end);
                //  区间内一天都没被占，才算是"这段时间可租"
                if (occupied == 0) {
                    availableCount++;
                }
            }

            vo.setTotalCount(items.size());        // 物理可租的机器总数
            vo.setAvailableCount(availableCount);  // 这段时间真的能租的台数
            result.add(vo);
        }
        return result;
    }

    /**
     * 组装日历对象（纯内存计算，不查库）
     *
     * 调用方：getCalendar、getModelCalendar，都是本类内部私有调用
     * 把 booked 里的日期摊成 Set，然后从 start 逐天走到 end 前一天
     * allAvailable 的判定：整段区间一个被占的日期都没有，才算全部可租
     *
     * @param item   机器实体，Item；调用方查出来传进来
     * @param model  型号实体，ItemModel；可能为 null（型号被删了），所以下面做了判空
     * @param start  起始日（含），LocalDate
     * @param end    结束日（不含），LocalDate
     * @param booked 这段区间内已被占用的记录，List<BookingDay>；来自 listByItemAndRange
     * @return 日历对象
     */
    private CalendarVO buildCalendar(Item item, ItemModel model, LocalDate start, LocalDate end,
                                     List<BookingDay> booked) {
        //1、把被占用的日期收集成集合，方便判断
        Set<LocalDate> occupiedSet = new HashSet<>();
        for (BookingDay day : booked) {
            occupiedSet.add(day.getDate());
        }

        //2、逐日判断可租还是被占
        //  可租日期列表
        List<LocalDate> availableDates = new ArrayList<>();
        //  被占日期列表
        List<LocalDate> occupiedDates = new ArrayList<>();
        //  当前日期指针
        LocalDate cursor = start;
        //  循环遍历日期区间
        while (cursor.isBefore(end)) {              // 判断 cursor 是否早于 end（不含 end 那天）
            if (occupiedSet.contains(cursor)) {     // 判断占用集合里有没有这一天
                occupiedDates.add(cursor);
            } else {
                availableDates.add(cursor);
            }
            cursor = cursor.plusDays(1);            // 加一天，返回新对象，必须重新赋值
        }

        //3、组装返回对象
        CalendarVO vo = new CalendarVO();
        vo.setItemId(item.getId());
        vo.setSerialNo(item.getSerialNo());
        vo.setModelName(model == null ? null : model.getName());
        vo.setStart(start);
        vo.setEnd(end);
        vo.setAvailableDates(availableDates);
        vo.setOccupiedDates(occupiedDates);
        vo.setAvailableDays(availableDates.size());

        //4、整段区间一天都没被占，才算"全部可租"
        vo.setAllAvailable(occupiedDates.isEmpty());

        return vo;
    }

    /**
     * 校验日期区间
     * 半开区间 [start, end)，所以 end 必须晚于 start
     *
     * @param start 起始日
     * @param end   结束日
     */
    private void checkDateRange(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BizException("请选择起止日期");
        }
        if (!start.isBefore(end)) {
            throw new BizException("结束日期必须晚于开始日期");
        }
        //  区间太长会拖慢查询，限制最多 90 天
        if (ChronoUnit.DAYS.between(start, end) > 90) {
            throw new BizException("一次最多查询90天");
        }
    }
}
