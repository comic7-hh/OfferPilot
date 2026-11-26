-- =========================================================================
-- OfferPilot Full Database Schema (One-Click Initialization for Open Source)
-- =========================================================================
CREATE DATABASE IF NOT EXISTS `offer_pilot` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `offer_pilot`;

SET NAMES utf8mb4;

-- 1. 用户与权限表
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `username` VARCHAR(50) DEFAULT NULL COMMENT '用户名',
  `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱账号',
  `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
  `password_hash` VARCHAR(255) NOT NULL COMMENT '密码哈希值',
  `role` VARCHAR(20) NOT NULL DEFAULT 'USER' COMMENT '角色: USER / ADMIN',
  `status` VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE(正常), BANNED(已封禁)',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` TINYINT(1) DEFAULT 0 COMMENT '逻辑删除标识',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户与权限表';

-- 2. 简历主表
CREATE TABLE IF NOT EXISTS `resume` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '所属用户ID',
  `title` VARCHAR(150) NOT NULL COMMENT '简历标题',
  `original_file_path` VARCHAR(500) DEFAULT NULL COMMENT '原始文件路径',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_resume_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历主表';

-- 3. 简历版本表
CREATE TABLE IF NOT EXISTS `resume_version` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `resume_id` BIGINT NOT NULL COMMENT '关联简历ID',
  `version_num` INT NOT NULL DEFAULT 1 COMMENT '版本号',
  `parsed_content` JSON DEFAULT NULL COMMENT '结构化简历JSON内容',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_version_resume` (`resume_id`, `version_num`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历多版本表';

-- 4. 目标岗位与投递进度表
CREATE TABLE IF NOT EXISTS `job_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '所属用户ID',
  `job_name` VARCHAR(100) DEFAULT NULL COMMENT '岗位名称',
  `raw_content` TEXT COMMENT '原始JD全文',
  `parsed_jd` JSON DEFAULT NULL COMMENT '结构化JD与匹配分析JSON',
  `application_status` VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '投递阶段: PENDING/APPLIED/WRITTEN_TEST/INTERVIEWING/OFFER/REJECTED',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_job_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='目标岗位与投递进度表';

-- 5. 模拟面试会话表
CREATE TABLE IF NOT EXISTS `interview_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `user_id` BIGINT NOT NULL,
  `request_id` VARCHAR(36) NOT NULL,
  `resume_id` BIGINT NOT NULL,
  `job_id` BIGINT NOT NULL,
  `resume_title` VARCHAR(255) NOT NULL,
  `job_name` VARCHAR(255) NOT NULL,
  `difficulty` VARCHAR(20) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `question_count` INT NOT NULL,
  `answered_count` INT NOT NULL DEFAULT 0,
  `revision` INT NOT NULL DEFAULT 0,
  `payload` LONGTEXT NOT NULL,
  `created_at` DATETIME NOT NULL,
  `updated_at` DATETIME NOT NULL,
  UNIQUE KEY `uk_interview_request` (`user_id`, `request_id`),
  KEY `idx_interview_user` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模拟面试会话表';

-- 6. 专项学习计划与任务表
CREATE TABLE IF NOT EXISTS `learning_plan` (
  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `user_id` BIGINT NOT NULL,
  `session_id` BIGINT NOT NULL,
  `title` VARCHAR(300) NOT NULL,
  `start_date` DATE NOT NULL,
  `duration_days` INT NOT NULL,
  `created_at` DATETIME NOT NULL,
  UNIQUE KEY `uk_learning_source` (`user_id`, `session_id`),
  KEY `idx_learning_user` (`user_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习计划主表';

CREATE TABLE IF NOT EXISTS `learning_task` (
  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `plan_id` BIGINT NOT NULL,
  `question_index` INT NOT NULL,
  `category` VARCHAR(100) NOT NULL,
  `source_score` INT NOT NULL,
  `title` VARCHAR(255) NOT NULL,
  `instructions` TEXT NOT NULL,
  `due_date` DATE NOT NULL,
  `sort_order` INT NOT NULL,
  `completed` BOOLEAN NOT NULL DEFAULT FALSE,
  `completed_at` DATETIME NULL,
  KEY `idx_learning_task_plan` (`plan_id`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习计划任务项表';

-- 7. 系统全局审计日志表
CREATE TABLE IF NOT EXISTS `sys_audit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `operator_id` BIGINT NULL COMMENT '操作人ID',
  `operator_email` VARCHAR(100) NULL COMMENT '操作人账号/邮箱',
  `operator_role` VARCHAR(20) NULL COMMENT '操作人角色(ADMIN/USER/SYSTEM)',
  `module` VARCHAR(50) NOT NULL COMMENT '所属业务模块',
  `action` VARCHAR(50) NOT NULL COMMENT '操作行为类型',
  `description` VARCHAR(255) NOT NULL COMMENT '操作描述',
  `ip_address` VARCHAR(64) NULL COMMENT '操作者IP',
  `status` VARCHAR(20) NOT NULL DEFAULT 'SUCCESS' COMMENT '状态(SUCCESS/FAIL)',
  `error_msg` VARCHAR(500) NULL COMMENT '错误简述',
  `execution_time` BIGINT NULL COMMENT '接口耗时(ms)',
  `params` TEXT NULL COMMENT '请求入参摘要(脱敏)',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  KEY `idx_audit_created` (`created_at`),
  KEY `idx_audit_module` (`module`),
  KEY `idx_audit_operator` (`operator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统全局审计日志表';

-- 8. 个人高频面试错题本表
CREATE TABLE IF NOT EXISTS `interview_question_bank` (
  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `user_id` BIGINT NOT NULL COMMENT '所属用户ID',
  `session_id` BIGINT NOT NULL DEFAULT 0 COMMENT '来源面试场次ID',
  `question_index` INT NOT NULL DEFAULT 0 COMMENT '来源题目序号',
  `job_name` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '关联目标岗位名称',
  `category` VARCHAR(100) NOT NULL DEFAULT '综合考察' COMMENT '考察维度',
  `is_follow_up` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否为深挖追问题',
  `source_score` INT NOT NULL DEFAULT 0 COMMENT '原题得分',
  `question` TEXT NOT NULL COMMENT '面试题目',
  `user_answer` TEXT NULL COMMENT '我的原回答',
  `improvements` TEXT NULL COMMENT 'AI改进建议',
  `sample_answer` TEXT NULL COMMENT '参考高分回答',
  `user_note` TEXT NULL COMMENT '个人复盘背诵笔记',
  `mastered` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '掌握状态: 0待攻克 1已掌握',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_qbank_source` (`user_id`, `session_id`, `question_index`),
  KEY `idx_qbank_user_status` (`user_id`, `mastered`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='个人高频面试错题本';
