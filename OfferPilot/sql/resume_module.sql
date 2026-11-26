USE offer_pilot;

DROP TABLE IF EXISTS `resume`;
DROP TABLE IF EXISTS `resume_version`;
DROP TABLE IF EXISTS `job_info`;

-- 简历主表
CREATE TABLE `resume` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT '所属用户ID',
    `title` VARCHAR(100) DEFAULT '我的简历' COMMENT '简历名称',
    `original_file_path` VARCHAR(255) COMMENT '原文件(PDF/DOCX)存储路径',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='简历主表';

-- 简历版本表 (每次采纳建议生成新版本，不覆盖)
CREATE TABLE `resume_version` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `resume_id` BIGINT NOT NULL COMMENT '所属简历ID',
    `version_num` INT NOT NULL DEFAULT 1 COMMENT '版本号',
    `parsed_content` JSON COMMENT '结构化的完整简历数据(JSON格式)',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='简历版本记录表';

-- 目标岗位表 (保存解析后的 JD)
CREATE TABLE `job_info` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT '所属用户ID',
    `job_name` VARCHAR(100) COMMENT '岗位名称',
    `raw_content` TEXT COMMENT '原始JD文本/识别文本',
    `parsed_jd` JSON COMMENT '结构化的岗位要求(包含核心技能缺口)',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='目标岗位表';
