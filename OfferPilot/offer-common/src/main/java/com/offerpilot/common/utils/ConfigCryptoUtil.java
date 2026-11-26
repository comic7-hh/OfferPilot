package com.offerpilot.common.utils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 基于 JDK 原生 AES-256-GCM 的配置项加解密工具（零第三方依赖）。
 * 密文统一格式：ENC(Base64(12字节随机IV + GCM密文与认证标签))
 */
public class ConfigCryptoUtil {

    public static final String ENC_PREFIX = "ENC(";
    public static final String ENC_SUFFIX = ")";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(ENC_PREFIX) && value.endsWith(ENC_SUFFIX)
                && value.length() > ENC_PREFIX.length() + ENC_SUFFIX.length();
    }

    public static String encrypt(String plainText, String masterKey) {
        if (plainText == null) return null;
        if (masterKey == null || masterKey.isBlank()) {
            throw new IllegalArgumentException("CONFIG_MASTER_KEY 不能为空");
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, deriveKey(masterKey), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return ENC_PREFIX + Base64.getEncoder().encodeToString(combined) + ENC_SUFFIX;
        } catch (Exception e) {
            throw new IllegalStateException("配置加密失败: " + e.getMessage(), e);
        }
    }

    public static String decrypt(String cipherText, String masterKey) {
        if (!isEncrypted(cipherText)) return cipherText;
        if (masterKey == null || masterKey.isBlank()) {
            throw new IllegalStateException("检测到 ENC(...) 加密配置，但未设置环境变量 CONFIG_MASTER_KEY");
        }
        try {
            String inner = cipherText.substring(ENC_PREFIX.length(), cipherText.length() - ENC_SUFFIX.length()).trim();
            byte[] combined = Base64.getDecoder().decode(inner);
            if (combined.length <= IV_LENGTH) {
                throw new IllegalArgumentException("密文格式损坏");
            }
            byte[] iv = new byte[IV_LENGTH];
            byte[] payload = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            System.arraycopy(combined, IV_LENGTH, payload, 0, payload.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(masterKey), new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(payload);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("配置解密失败，请核对 CONFIG_MASTER_KEY 是否匹配: " + e.getMessage(), e);
        }
    }

    private static SecretKeySpec deriveKey(String masterKey) throws Exception {
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        byte[] keyBytes = sha256.digest(masterKey.trim().getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(keyBytes, "AES");
    }

    /**
     * 命令行辅助入口：java -cp ... com.offerpilot.common.utils.ConfigCryptoUtil encrypt <masterKey> <plainText>
     */
    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: ConfigCryptoUtil <encrypt|decrypt> <masterKey> <text>");
            System.exit(1);
        }
        if ("encrypt".equalsIgnoreCase(args[0])) {
            System.out.println(encrypt(args[2], args[1]));
        } else if ("decrypt".equalsIgnoreCase(args[0])) {
            System.out.println(decrypt(args[2], args[1]));
        } else {
            System.err.println("Unknown mode: " + args[0]);
            System.exit(1);
        }
    }
}
