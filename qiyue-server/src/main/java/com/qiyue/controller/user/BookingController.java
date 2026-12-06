package com.qiyue.controller.user;

import com.qiyue.common.result.Result;
import com.qiyue.model.vo.CalendarVO;
import com.qiyue.model.vo.ItemModelVO;
import com.qiyue.service.BookingService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 会员端 · 档期查询
 */
@Slf4j
@Api(tags = "会员端-档期查询")
@RestController
@RequestMapping("/user/booking")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /**
     * 查询某台机器的可租日历
     *
     * @param itemId 机器id
     * @param start  起始日，格式 yyyy-MM-dd
     * @param end    结束日，格式 yyyy-MM-dd（不含这天）
     * @return 日历信息
     */
    @ApiOperation("查询机器可租日历（结束日不含）")
    @GetMapping("/calendar/{itemId}")
    public Result<CalendarVO> getCalendar(
            @PathVariable Long itemId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate start,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        return Result.success(bookingService.getCalendar(itemId, start, end));
    }

    /**
     * 查询某型号下所有机器的可租情况
     *
     * @param modelId 型号id
     * @param start   起始日
     * @param end     结束日
     * @return 每台机器的日历
     */
    @ApiOperation("查询型号下各机器的可租情况")
    @GetMapping("/calendar/model/{modelId}")
    public Result<List<CalendarVO>> getModelCalendar(
            @PathVariable Long modelId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate start,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        return Result.success(bookingService.getModelCalendar(modelId, start, end));
    }

    /**
     * 查询首页可租型号列表
     *
     * @param start 起始日
     * @param end   结束日
     * @return 型号列表（带实时可租数量）
     */
    @ApiOperation("查询可租型号列表（带实时可租数量）")
    @GetMapping("/models")
    public Result<List<ItemModelVO>> listAvailableModels(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate start,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        return Result.success(bookingService.listAvailableModels(start, end));
    }
}
