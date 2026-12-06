package com.qiyue.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会员（租客）。
 * <p>登录走"手机号 + 验证码"，验证码存 Redis。
 * 与商家端用 JWT 不同：会员量大、需要能控制登录态，所以用 Redis 存 token。
 */
@Data
@TableName("member")
public class Member {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 昵称 */
    private String nickname;

    /** 手机号（唯一，登录凭据） */
    private String phone;

    /** 信用等级：1 普通 / 2 良好 / 3 优秀（影响免押额度，P2 才做） */
    private Integer creditLevel;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
