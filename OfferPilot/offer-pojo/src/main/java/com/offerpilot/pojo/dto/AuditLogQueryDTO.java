package com.offerpilot.pojo.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class AuditLogQueryDTO implements Serializable {
    private Integer page = 1;
    private Integer pageSize = 10;
    private String module;
    private String action;
    private String operatorEmail;
    private String status;
    private String startTime;
    private String endTime;
}
