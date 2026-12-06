package com.qiyue.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

import java.util.Date;

/**
 * JWT 工具。
 * <p>只做两件事：签发 token、校验并取出载荷。
 * <p>为什么用 JWT 而不是 Redis 存 session：JWT 无状态，服务器不用存；
 * 代价是无法主动踢人（要踢人得配黑名单，本项目不做）。
 * <p>注：会员端用的是 Redis 存登录态（验证码登录），商家端用 JWT，
 * 两种方案并存很正常——商家端用户少、生命周期长，会员端用户多、要能踢人。
 */
public class JwtUtil {

    /**
     * 签发 token。
     *
     * @param secretKey 服务端密钥
     * @param ttlMillis 有效期（毫秒）
     * @param id        商家 id
     * @return token 字符串
     */
    public static String createToken(String secretKey, long ttlMillis, Long id) {
        return Jwts.builder()
                .setSubject(String.valueOf(id))
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + ttlMillis))
                .signWith(SignatureAlgorithm.HS256, secretKey.getBytes())
                .compact();
    }

    /**
     * 解析 token，取出商家 id。
     * <p>签名不对、过期了都会抛异常，调用方按"未登录"处理。
     *
     * @param secretKey 服务端密钥
     * @param token     前端传来的 token
     * @return 商家 id
     */
    public static Long parseId(String secretKey, String token) {
        Claims claims = Jwts.parser()
                .setSigningKey(secretKey.getBytes())
                .parseClaimsJws(token)
                .getBody();
        return Long.valueOf(claims.getSubject());
    }
}
