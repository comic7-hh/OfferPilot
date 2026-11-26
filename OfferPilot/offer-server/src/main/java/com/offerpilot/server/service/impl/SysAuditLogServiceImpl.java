package com.offerpilot.server.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.offerpilot.pojo.dto.AuditLogQueryDTO;
import com.offerpilot.pojo.entity.SysAuditLog;
import com.offerpilot.server.mapper.SysAuditLogMapper;
import com.offerpilot.server.service.SysAuditLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class SysAuditLogServiceImpl extends ServiceImpl<SysAuditLogMapper, SysAuditLog> implements SysAuditLogService {

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public void record(SysAuditLog auditLog) {
        if (auditLog == null) return;
        try {
            if (auditLog.getCreatedAt() == null) {
                auditLog.setCreatedAt(LocalDateTime.now());
            }
            if (auditLog.getStatus() == null) {
                auditLog.setStatus("SUCCESS");
            }
            baseMapper.insert(auditLog);
        } catch (Exception e) {
            log.error("写入审计日志失败: {}", e.getMessage(), e);
        }
    }

    @Override
    public Map<String, Object> queryLogs(AuditLogQueryDTO queryDTO) {
        if (queryDTO == null) {
            queryDTO = new AuditLogQueryDTO();
        }
        int current = queryDTO.getPage() != null && queryDTO.getPage() > 0 ? queryDTO.getPage() : 1;
        int size = queryDTO.getPageSize() != null && queryDTO.getPageSize() > 0 ? queryDTO.getPageSize() : 10;

        Page<SysAuditLog> page = new Page<>(current, size);
        LambdaQueryWrapper<SysAuditLog> qw = new LambdaQueryWrapper<>();

        if (StrUtil.isNotBlank(queryDTO.getModule())) {
            qw.eq(SysAuditLog::getModule, queryDTO.getModule().trim());
        }
        if (StrUtil.isNotBlank(queryDTO.getAction())) {
            qw.eq(SysAuditLog::getAction, queryDTO.getAction().trim());
        }
        if (StrUtil.isNotBlank(queryDTO.getStatus())) {
            qw.eq(SysAuditLog::getStatus, queryDTO.getStatus().trim());
        }
        if (StrUtil.isNotBlank(queryDTO.getOperatorEmail())) {
            qw.like(SysAuditLog::getOperatorEmail, queryDTO.getOperatorEmail().trim());
        }
        if (StrUtil.isNotBlank(queryDTO.getStartTime())) {
            try {
                qw.ge(SysAuditLog::getCreatedAt, LocalDateTime.parse(queryDTO.getStartTime().trim(), DF));
            } catch (Exception ignored) {}
        }
        if (StrUtil.isNotBlank(queryDTO.getEndTime())) {
            try {
                qw.le(SysAuditLog::getCreatedAt, LocalDateTime.parse(queryDTO.getEndTime().trim(), DF));
            } catch (Exception ignored) {}
        }

        qw.orderByDesc(SysAuditLog::getCreatedAt);

        Page<SysAuditLog> resultPage = baseMapper.selectPage(page, qw);

        Map<String, Object> res = new HashMap<>();
        res.put("records", resultPage.getRecords());
        res.put("total", resultPage.getTotal());
        res.put("page", resultPage.getCurrent());
        res.put("pageSize", resultPage.getSize());
        res.put("pages", resultPage.getPages());
        return res;
    }

    @Override
    public List<String> getModules() {
        return List.of("AI策略中心", "用户权限治理", "系统监控与运维", "敏感数据访问");
    }
}
