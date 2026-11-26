-- Additive migration: safe for existing installations. No existing tables are modified.
CREATE TABLE IF NOT EXISTS sys_audit_log (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  operator_id BIGINT NULL COMMENT '操作人ID',
  operator_email VARCHAR(100) NULL COMMENT '操作人账号/邮箱',
  operator_role VARCHAR(20) NULL COMMENT '操作人角色(ADMIN/USER/SYSTEM)',
  module VARCHAR(50) NOT NULL COMMENT '所属业务模块',
  action VARCHAR(50) NOT NULL COMMENT '操作行为类型',
  description VARCHAR(255) NOT NULL COMMENT '操作描述',
  ip_address VARCHAR(64) NULL COMMENT '操作者IP',
  status VARCHAR(20) NOT NULL DEFAULT 'SUCCESS' COMMENT '状态(SUCCESS/FAIL)',
  error_msg VARCHAR(500) NULL COMMENT '错误简述',
  execution_time BIGINT NULL COMMENT '接口耗时(ms)',
  params TEXT NULL COMMENT '请求入参摘要(脱敏)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  KEY idx_audit_created (created_at),
  KEY idx_audit_module (module),
  KEY idx_audit_operator (operator_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
