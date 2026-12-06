package com.qiyue.controller.admin;

import com.qiyue.common.result.Result;
import com.qiyue.model.dto.ShopLoginDTO;
import com.qiyue.model.vo.LoginVO;
import com.qiyue.service.ShopService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家端 · 登录。
 */
@Slf4j
@Api(tags = "商家端-登录")
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class ShopController {

    private final ShopService shopService;

    @ApiOperation("商家登录（默认测试账号 13800138000 / 123456）")
    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody ShopLoginDTO dto) {
        return Result.success(shopService.login(dto));
    }
}
