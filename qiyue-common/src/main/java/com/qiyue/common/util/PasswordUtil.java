package com.qiyue.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 密码工具：加盐哈希
 * 用 SHA-256 对"密码 + 盐"做哈希，数据库里存哈希值，不存明文
 *
 * 为什么叫"加盐"：
 *   不加盐时，两个用户密码相同，存进去的哈希也完全相同，
 *   攻击者一眼能看出"这两人密码一样"，而且破一次等于破两个人。
 *   加一段字符串（盐）之后再哈希，相同密码也会得到不同结果。
 *
 * 当前的盐是全局固定的（写死在代码里），这是简化的做法。
 * 更严格的做法是每个用户一个随机盐，盐跟着密文一起存到数据库。
 */
public class PasswordUtil {

    /**
     * 盐值
     * 生产环境应改为每个用户随机生成、单独存库，且不要硬编码在源码里
     */
    private static final String SALT = "qiyue-2026";

    /**
     * 加密密码
     *
     * @param rawPassword 明文密码
     * @return SHA-256(明文 + 盐) 的十六进制串
     */
    public static String encode(String rawPassword) {
        if (rawPassword == null) {
            return null;
        }
        return sha256Hex(rawPassword + SALT);
    }

    /**
     * 校验密码是否正确
     *
     * @param rawPassword     用户输入的明文密码
     * @param encodedPassword 数据库里存的密文
     * @return 是否匹配
     */
    public static boolean matches(String rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null) {
            return false;
        }
        return encode(rawPassword).equals(encodedPassword);
    }

    /**
     * 计算 SHA-256 并转成十六进制字符串
     *
     * @param text 待计算的内容
     * @return 64 位十六进制串
     */
    private static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : bytes) {
                // 每个字节补成两位十六进制，不足补 0
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前JDK不支持SHA-256", e);
        }
    }
}
