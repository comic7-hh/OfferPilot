package com.offerpilot.pojo.dto;

import lombok.Data;

@Data
public class RevisionApplyDTO {
    private Long resumeId;
    private Long jobId;
    private String appliedJson;
}
