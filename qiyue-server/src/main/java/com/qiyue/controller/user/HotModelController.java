package com.qiyue.controller.user;

import com.qiyue.common.result.Result;
import com.qiyue.model.vo.HotModelVO;
import com.qiyue.service.HotModelService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 会员端 · 热租榜
 */
@Slf4j
@Api(tags = "会员端-热租榜")
@RestController
@RequestMapping("/user/hot")
@RequiredArgsConstructor
public class HotModelController {

    private final HotModelService hotModelService;

    /**
     * 查热租榜
     *
     * @param topN 前几名，默认 10
     * @return 榜单
     */
    @ApiOperation("查询热租榜")
    @GetMapping("/top")
    public Result<List<HotModelVO>> top(@RequestParam(defaultValue = "10") int topN) {
        return Result.success(hotModelService.topN(topN));
    }

    /**
     * 查某个型号的热度排名
     *
     * @param modelId 型号id
     * @return 排名，未上榜返回 null
     */
    @ApiOperation("查询型号热度排名")
    @GetMapping("/rank/{modelId}")
    public Result<Long> rank(@PathVariable Long modelId) {
        return Result.success(hotModelService.rank(modelId));
    }
}
