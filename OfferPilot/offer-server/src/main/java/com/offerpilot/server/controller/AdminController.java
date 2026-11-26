package com.offerpilot.server.controller;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.result.Result;
import com.offerpilot.common.utils.JwtUtils;
import com.offerpilot.pojo.entity.InterviewSession;
import com.offerpilot.pojo.entity.JobInfo;
import com.offerpilot.pojo.entity.Resume;
import com.offerpilot.pojo.entity.SysUser;
import com.offerpilot.server.mapper.InterviewSessionMapper;
import com.offerpilot.server.mapper.JobInfoMapper;
import com.offerpilot.server.mapper.ResumeMapper;
import com.offerpilot.server.mapper.SysUserMapper;
import com.offerpilot.pojo.dto.AuditLogQueryDTO;
import com.offerpilot.server.annotation.LogAudit;
import com.offerpilot.server.service.SysAuditLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private JobInfoMapper jobInfoMapper;

    @Autowired
    private ResumeMapper resumeMapper;

    @Autowired
    private InterviewSessionMapper interviewSessionMapper;

    @Autowired
    private SysAuditLogService sysAuditLogService;

    @Autowired
    private com.offerpilot.server.service.SysUserService sysUserService;

    @Autowired
    private com.offerpilot.server.service.AiUsageService aiUsageService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private void checkAdmin(String authHeader) {
        if (StrUtil.isBlank(authHeader)) {
            throw new BaseException("未携带身份凭证，请先登录");
        }
        Map<String, Object> payloads = JwtUtils.parseToken(authHeader, jwtSecret);
        if (payloads == null) {
            throw new BaseException("身份凭证无效或已过期");
        }
        Object role = payloads.get("role");
        if (!"ADMIN".equals(role)) {
            throw new BaseException("无权访问管理后台，需要超级管理员权限");
        }
        Object uid = payloads.get("userId");
        if (uid != null) {
            long userId = Long.parseLong(String.valueOf(uid));
            if (sysUserService.isUserBanned(userId)) {
                throw new BaseException("该账号已被系统管理员封禁");
            }
            Object iatObj = payloads.get("iat");
            Long iat = null;
            if (iatObj instanceof Number) {
                iat = ((Number) iatObj).longValue();
            }
            if (sysUserService.isTokenKickedOut(userId, iat)) {
                throw new BaseException("登录凭证已失效（已被管理员强制下线），请重新登录");
            }
        }
    }

    @GetMapping("/overview/stats")
    public Result<Map<String, Object>> getOverviewStats(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);

        Long totalUsers = sysUserMapper.selectCount(null);
        Long totalJobs = jobInfoMapper.selectCount(null);
        Long totalResumes = resumeMapper.selectCount(null);
        Long customResumes = resumeMapper.selectCount(
                new LambdaQueryWrapper<Resume>().like(Resume::getTitle, "(针对:")
        );
        Long totalInterviews = interviewSessionMapper.selectCount(null);
        Long completedInterviews = interviewSessionMapper.selectCount(
                new LambdaQueryWrapper<InterviewSession>().eq(InterviewSession::getStatus, "COMPLETED")
        );

        long aiCallsEstimate = (totalJobs != null ? totalJobs : 0)
                + (customResumes != null ? customResumes * 2 : 0)
                + (totalInterviews != null ? totalInterviews * 4 : 0);

        // 收集最近动态
        List<Map<String, Object>> activities = new ArrayList<>();

        List<InterviewSession> recentSessions = interviewSessionMapper.selectList(
                new LambdaQueryWrapper<InterviewSession>()
                        .orderByDesc(InterviewSession::getCreatedAt)
                        .last("LIMIT 4")
        );
        for (InterviewSession s : recentSessions) {
            Map<String, Object> act = new HashMap<>();
            act.put("id", "intv-" + s.getId());
            act.put("type", "INTERVIEW");
            act.put("title", "发起了针对「" + StrUtil.blankToDefault(s.getJobName(), "岗位") + "」的模拟面试");
            act.put("time", s.getCreatedAt() != null ? DF.format(s.getCreatedAt()) : "");
            activities.add(act);
        }

        List<Resume> recentResumes = resumeMapper.selectList(
                new LambdaQueryWrapper<Resume>()
                        .like(Resume::getTitle, "(针对:")
                        .orderByDesc(Resume::getCreatedAt)
                        .last("LIMIT 4")
        );
        for (Resume r : recentResumes) {
            Map<String, Object> act = new HashMap<>();
            act.put("id", "res-" + r.getId());
            act.put("type", "RESUME");
            act.put("title", "AI 深度定制生成了简历「" + r.getTitle() + "」");
            act.put("time", r.getCreatedAt() != null ? DF.format(r.getCreatedAt()) : "");
            activities.add(act);
        }

        List<SysUser> recentUsers = sysUserMapper.selectList(
                new LambdaQueryWrapper<SysUser>()
                        .orderByDesc(SysUser::getCreatedAt)
                        .last("LIMIT 4")
        );
        for (SysUser u : recentUsers) {
            Map<String, Object> act = new HashMap<>();
            act.put("id", "user-" + u.getId());
            act.put("type", "USER");
            String name = StrUtil.isNotBlank(u.getUsername()) ? u.getUsername() : u.getEmail();
            act.put("title", "新求职者注册入驻：「" + name + "」");
            act.put("time", u.getCreatedAt() != null ? DF.format(u.getCreatedAt()) : "");
            activities.add(act);
        }

        // 按时间排序
        activities.sort((a, b) -> String.valueOf(b.get("time")).compareTo(String.valueOf(a.get("time"))));
        if (activities.size() > 8) {
            activities = activities.subList(0, 8);
        }

        Map<String, Object> data = new HashMap<>();
        data.put("totalUsers", totalUsers != null ? totalUsers : 0);
        data.put("totalJobs", totalJobs != null ? totalJobs : 0);
        data.put("totalResumes", totalResumes != null ? totalResumes : 0);
        data.put("customResumes", customResumes != null ? customResumes : 0);
        data.put("totalInterviews", totalInterviews != null ? totalInterviews : 0);
        data.put("completedInterviews", completedInterviews != null ? completedInterviews : 0);
        data.put("aiCallsEstimate", aiCallsEstimate);
        data.put("activities", activities);

        return Result.success(data);
    }

    @LogAudit(module = "用户权限治理", action = "QUERY_USERS", description = "查看全量求职者列表")
    @GetMapping("/users")
    public Result<List<Map<String, Object>>> listUsers(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);

        List<SysUser> list = sysUserMapper.selectList(
                new LambdaQueryWrapper<SysUser>().orderByDesc(SysUser::getCreatedAt)
        );

        List<Map<String, Object>> result = new ArrayList<>();
        for (SysUser u : list) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", u.getId());
            item.put("username", u.getUsername());
            item.put("email", u.getEmail());
            item.put("phone", u.getPhone());
            item.put("role", u.getRole());
            item.put("status", u.getStatus() != null ? u.getStatus() : "ACTIVE");
            item.put("createdAt", u.getCreatedAt() != null ? DF.format(u.getCreatedAt()) : "");
            item.put("updatedAt", u.getUpdatedAt() != null ? DF.format(u.getUpdatedAt()) : "");
            result.add(item);
        }
        return Result.success(result);
    }

    @LogAudit(module = "用户权限治理", action = "UPDATE_ROLE", description = "调整用户权限角色")
    @PutMapping("/users/{id}/role")
    public Result<String> updateUserRole(
            @PathVariable("id") Long id,
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);

        if (id == null) {
            throw new BaseException("用户ID不能为空");
        }
        if (id == 1L) {
            throw new BaseException("初始系统超级管理员角色受到保护，不可修改");
        }

        String newRole = body.get("role");
        if (!"ADMIN".equals(newRole) && !"USER".equals(newRole)) {
            throw new BaseException("非法的角色类型，仅支持 ADMIN 或 USER");
        }

        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BaseException("未找到该用户");
        }

        user.setRole(newRole);
        user.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(user);

        return Result.success("角色权限更新成功");
    }

    @Autowired
    private com.offerpilot.server.service.PromptConfigService promptConfigService;

    @GetMapping("/prompts")
    public Result<Map<String, Object>> getPrompts(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);
        return Result.success(promptConfigService.getAllConfig());
    }

    @LogAudit(module = "AI策略中心", action = "UPDATE_PROMPTS", description = "调整AI策略提示词与参数")
    @PutMapping("/prompts")
    public Result<String> updatePrompts(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        promptConfigService.saveAllConfig(body);
        return Result.success("AI 策略与提示词配置已成功保存并立即生效！");
    }

    @LogAudit(module = "AI策略中心", action = "RESET_PROMPTS", description = "恢复AI策略出厂默认设置")
    @PostMapping("/prompts/reset")
    public Result<String> resetPrompts(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);
        promptConfigService.resetToDefault();
        return Result.success("已恢复出厂内置默认提示词与参数");
    }

    @GetMapping("/logs")
    public Result<Map<String, Object>> getAuditLogs(
            AuditLogQueryDTO queryDTO,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        return Result.success(sysAuditLogService.queryLogs(queryDTO));
    }

    @GetMapping("/logs/modules")
    public Result<List<String>> getAuditModules(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);
        return Result.success(sysAuditLogService.getModules());
    }

    @LogAudit(module = "用户权限治理", action = "UPDATE_STATUS", description = "更新用户账号状态(封禁/解封)")
    @PutMapping("/users/{id}/status")
    public Result<String> updateUserStatus(
            @PathVariable("id") Long id,
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        String status = body != null ? body.get("status") : null;
        sysUserService.updateUserStatus(id, status);
        return Result.success("用户状态已成功变更为：" + status);
    }

    @LogAudit(module = "用户权限治理", action = "KICKOUT_USER", description = "强制踢出用户Token下线")
    @PostMapping("/users/{id}/kickout")
    public Result<String> kickoutUser(
            @PathVariable("id") Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        sysUserService.kickoutUser(id);
        return Result.success("该用户当前登录已成功强制下线");
    }

    @LogAudit(module = "用户权限治理", action = "RESET_PASSWORD", description = "管理员重置用户密码")
    @PostMapping("/users/{id}/reset-password")
    public Result<String> resetPassword(
            @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        String newPassword = body != null ? body.get("password") : null;
        sysUserService.resetUserPassword(id, newPassword);
        return Result.success("密码已成功重置，并已强制该用户下线");
    }

    @GetMapping("/ai/usage")
    public Result<Map<String, Object>> getAiUsage(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);
        return Result.success(aiUsageService.getUsageOverview());
    }

    @LogAudit(module = "系统监控与运维", action = "UPDATE_AI_QUOTA", description = "调整AI配额与成本配置")
    @PutMapping("/ai/quota")
    public Result<String> updateAiQuota(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        aiUsageService.updateQuotaConfig(body);
        return Result.success("AI 配额与成本单价配置已成功更新");
    }

    @LogAudit(module = "系统监控与运维", action = "RESET_AI_USAGE", description = "清空重置AI用量统计")
    @PostMapping("/ai/usage/reset")
    public Result<String> resetAiUsage(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        checkAdmin(authHeader);
        aiUsageService.resetUsageStats();
        return Result.success("AI 用量统计数据已重置清空");
    }

    @LogAudit(module = "系统监控与运维", action = "SEED_AI_USAGE", description = "校准补录AI初始用量基线")
    @PostMapping("/ai/usage/seed")
    public Result<String> seedAiUsage(
            @RequestBody(required = false) Map<String, Integer> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        checkAdmin(authHeader);
        int calls = body != null && body.containsKey("calls") ? body.get("calls") : 17;
        int tokens = body != null && body.containsKey("tokens") ? body.get("tokens") : 19498;
        aiUsageService.seedBaselineUsage(calls, tokens);
        return Result.success("AI 用量基线已成功校准对齐（" + calls + " 次调用，" + tokens + " Tokens）");
    }
}
