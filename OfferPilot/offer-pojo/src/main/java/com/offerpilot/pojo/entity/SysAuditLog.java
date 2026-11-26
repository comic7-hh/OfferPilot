package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_audit_log")
public class SysAuditLog implements Serializable {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long operatorId;
    private String operatorEmail;
    private String operatorRole;
    private String module;
    private String action;
    private String description;
    private String ipAddress;
    private String status;
    private String errorMsg;
    private Long executionTime;
    private String params;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
}
