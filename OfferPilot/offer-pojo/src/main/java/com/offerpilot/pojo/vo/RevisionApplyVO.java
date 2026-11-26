package com.offerpilot.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RevisionApplyVO {
    /**
     * VERSION: 原简历追加版本；BRANCH: 针对岗位创建新简历。
     */
    private String mode;
    private Long resumeId;
    private String title;
    private Integer versionNum;
}
