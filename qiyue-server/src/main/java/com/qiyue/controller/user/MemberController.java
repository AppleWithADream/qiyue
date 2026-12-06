package com.qiyue.controller.user;

import com.qiyue.common.constant.CommonConstant;
import com.qiyue.common.result.Result;
import com.qiyue.model.dto.MemberLoginDTO;
import com.qiyue.model.vo.LoginVO;
import com.qiyue.service.MemberService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 会员端 · 登录。
 */
@Slf4j
@Api(tags = "会员端-登录")
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @ApiOperation("发送验证码（模拟，验证码会打在控制台日志里）")
    @PostMapping("/sendCode")
    public Result<String> sendCode(@RequestParam String phone) {
        // 返回值带上验证码，方便你在没有短信的情况下调试
        return Result.success("验证码已发送（模拟）", memberService.sendCode(phone));
    }

    @ApiOperation("验证码登录（手机号不存在会自动注册）")
    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody MemberLoginDTO dto) {
        return Result.success(memberService.login(dto));
    }

    @ApiOperation("退出登录")
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = CommonConstant.TOKEN_HEADER, required = false) String token) {
        memberService.logout(token);
        return Result.success();
    }
}
