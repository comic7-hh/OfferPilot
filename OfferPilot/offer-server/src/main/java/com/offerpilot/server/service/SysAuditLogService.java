package com.offerpilot.server.service;

import com.offerpilot.pojo.dto.AuditLogQueryDTO;
import com.offerpilot.pojo.entity.SysAuditLog;

import java.util.List;
import java.util.Map;

public interface SysAuditLogService {
    void record(SysAuditLog auditLog);
    Map<String, Object> queryLogs(AuditLogQueryDTO queryDTO);
    List<String> getModules();
}
