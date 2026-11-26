package com.offerpilot.common.utils;

import cn.hutool.core.date.DateField;
import cn.hutool.core.date.DateTime;
import cn.hutool.jwt.JWT;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class JwtUtils {

    public static String createToken(String email, Long userId, String role, String secret, long expirationMillis) {
        return createToken(email, userId, role, "ACCESS", secret, expirationMillis);
    }

    public static String createToken(String email, Long userId, String role, String tokenType, String secret, long expirationMillis) {
        DateTime now = DateTime.now();
        DateTime newTime = now.offsetNew(DateField.MILLISECOND, (int) expirationMillis);

        Map<String, Object> payload = new HashMap<>();
        payload.put(JWT.ISSUED_AT, now);
        payload.put(JWT.EXPIRES_AT, newTime);
        payload.put("email", email);
        payload.put("userId", userId);
        payload.put("role", role);
        payload.put("tokenType", tokenType);

        return JWT.create()
                .addPayloads(payload)
                .setKey(secret.getBytes(StandardCharsets.UTF_8))
                .sign();
    }

    public static Map<String, Object> parseToken(String token, String secret) {
        if (token == null || token.isBlank()) return null;
        if (token.startsWith("Bearer ")) {
            token = token.substring(7).trim();
        }
        try {
            JWT jwt = JWT.of(token).setKey(secret.getBytes(StandardCharsets.UTF_8));
            if (jwt.verify() && jwt.validate(0)) {
                return jwt.getPayloads();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
