package com.offerpilot.server.config;

import cn.hutool.core.util.StrUtil;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.utils.AiUserConfigHolder;
import com.offerpilot.common.utils.JwtUtils;
import com.offerpilot.server.service.SysUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    @Autowired
    private SysUserService sysUserService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String authHeader = request.getHeader("Authorization");
        if (StrUtil.isBlank(authHeader)) {
            throw new BaseException("未携带身份凭证，请先登录");
        }

        Map<String, Object> payloads = JwtUtils.parseToken(authHeader, jwtSecret);
        if (payloads == null) {
            throw new BaseException("身份凭证无效或已过期，请重新登录");
        }
        if ("REFRESH".equalsIgnoreCase(String.valueOf(payloads.get("tokenType")))) {
            throw new BaseException("身份凭证类型无效，请重新登录");
        }

        Object uidObj = payloads.get("userId");
        if (uidObj == null) {
            throw new BaseException("身份凭证缺少用户信息，请重新登录");
        }

        Long userId = (uidObj instanceof Number)
                ? ((Number) uidObj).longValue()
                : Long.parseLong(String.valueOf(uidObj));

        if (sysUserService.isUserBanned(userId)) {
            throw new BaseException("该账号已被系统管理员封禁");
        }

        Object iatObj = payloads.get("iat");
        Long iat = (iatObj instanceof Number) ? ((Number) iatObj).longValue() : null;
        if (sysUserService.isTokenKickedOut(userId, iat)) {
            throw new BaseException("登录凭证已失效（已被管理员强制下线），请重新登录");
        }

        request.setAttribute("userId", userId);
        if (payloads.get("role") != null) {
            request.setAttribute("userRole", String.valueOf(payloads.get("role")));
        }
        if (payloads.get("email") != null) {
            request.setAttribute("userEmail", String.valueOf(payloads.get("email")));
        }

        // 读取用户浏览器本地透传的自定义 API Key (BYOK 零落盘模式)
        String userApiKey = request.getHeader("X-Ai-Api-Key");
        String userApiUrl = request.getHeader("X-Ai-Base-Url");
        String userModel = request.getHeader("X-Ai-Model");
        if (StrUtil.isNotBlank(userApiKey)) {
            AiUserConfigHolder.set(userApiKey, userApiUrl, userModel);
        } else {
            AiUserConfigHolder.clear();
        }

        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        AiUserConfigHolder.clear();
    }
}
