package com.offerpilot.server.aspect;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerpilot.common.utils.JwtUtils;
import com.offerpilot.pojo.entity.SysAuditLog;
import com.offerpilot.server.annotation.LogAudit;
import com.offerpilot.server.service.SysAuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Aspect
@Component
public class AuditLogAspect {

    @Autowired
    private SysAuditLogService sysAuditLogService;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Around("@annotation(logAudit)")
    public Object around(ProceedingJoinPoint joinPoint, LogAudit logAudit) throws Throwable {
        long startTime = System.currentTimeMillis();
        HttpServletRequest request = getHttpServletRequest();

        // 提取操作人身份
        Long operatorId = null;
        String operatorEmail = "匿名用户";
        String operatorRole = "ANONYMOUS";

        if (request != null) {
            String authHeader = request.getHeader("Authorization");
            if (StrUtil.isNotBlank(authHeader)) {
                Map<String, Object> payloads = JwtUtils.parseToken(authHeader, jwtSecret);
                if (payloads != null) {
                    Object uid = payloads.get("userId");
                    if (uid instanceof Number) {
                        operatorId = ((Number) uid).longValue();
                    } else if (uid != null) {
                        try { operatorId = Long.parseLong(String.valueOf(uid)); } catch (Exception ignored) {}
                    }
                    if (payloads.get("email") != null) {
                        operatorEmail = String.valueOf(payloads.get("email"));
                    }
                    if (payloads.get("role") != null) {
                        operatorRole = String.valueOf(payloads.get("role"));
                    }
                }
            }
        }

        String ipAddress = getClientIp(request);
        String params = extractParams(joinPoint.getArgs());

        Object result;
        try {
            result = joinPoint.proceed();
            long executionTime = System.currentTimeMillis() - startTime;

            SysAuditLog auditLog = SysAuditLog.builder()
                    .operatorId(operatorId)
                    .operatorEmail(operatorEmail)
                    .operatorRole(operatorRole)
                    .module(logAudit.module())
                    .action(logAudit.action())
                    .description(logAudit.description())
                    .ipAddress(ipAddress)
                    .status("SUCCESS")
                    .executionTime(executionTime)
                    .params(params)
                    .createdAt(LocalDateTime.now())
                    .build();

            sysAuditLogService.record(auditLog);
            return result;
        } catch (Throwable t) {
            long executionTime = System.currentTimeMillis() - startTime;
            String errorMsg = t.getMessage() != null ? StrUtil.sub(t.getMessage(), 0, 480) : t.getClass().getSimpleName();

            SysAuditLog auditLog = SysAuditLog.builder()
                    .operatorId(operatorId)
                    .operatorEmail(operatorEmail)
                    .operatorRole(operatorRole)
                    .module(logAudit.module())
                    .action(logAudit.action())
                    .description(logAudit.description())
                    .ipAddress(ipAddress)
                    .status("FAIL")
                    .errorMsg(errorMsg)
                    .executionTime(executionTime)
                    .params(params)
                    .createdAt(LocalDateTime.now())
                    .build();

            sysAuditLogService.record(auditLog);
            throw t;
        }
    }

    private HttpServletRequest getHttpServletRequest() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes != null ? attributes.getRequest() : null;
    }

    private String getClientIp(HttpServletRequest request) {
        if (request == null) return "127.0.0.1";
        String ip = request.getHeader("X-Forwarded-For");
        if (StrUtil.isBlank(ip) || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (StrUtil.isBlank(ip) || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip != null ? ip : "127.0.0.1";
    }

    private String extractParams(Object[] args) {
        if (args == null || args.length == 0) return null;
        try {
            List<Object> filteredArgs = new ArrayList<>();
            for (Object arg : args) {
                if (arg instanceof HttpServletRequest || arg instanceof HttpServletResponse) {
                    continue;
                }
                filteredArgs.add(arg);
            }
            if (filteredArgs.isEmpty()) return null;

            String json = objectMapper.writeValueAsString(filteredArgs);
            // 简单脱敏
            json = json.replaceAll("(?i)\"password\"\\s*:\\s*\"[^\"]*\"", "\"password\":\"******\"");
            json = json.replaceAll("(?i)\"apiKey\"\\s*:\\s*\"[^\"]*\"", "\"apiKey\":\"******\"");
            return StrUtil.sub(json, 0, 1000);
        } catch (Exception e) {
            return "[Params serialization failed]";
        }
    }
}
