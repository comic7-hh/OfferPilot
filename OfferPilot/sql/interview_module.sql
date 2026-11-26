-- Additive migration: safe for existing installations. No existing tables are modified.
CREATE TABLE IF NOT EXISTS interview_session (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  request_id VARCHAR(36) NOT NULL,
  resume_id BIGINT NOT NULL,
  job_id BIGINT NOT NULL,
  resume_title VARCHAR(255) NOT NULL,
  job_name VARCHAR(255) NOT NULL,
  difficulty VARCHAR(20) NOT NULL,
  status VARCHAR(20) NOT NULL,
  question_count INT NOT NULL,
  answered_count INT NOT NULL DEFAULT 0,
  revision INT NOT NULL DEFAULT 0,
  payload LONGTEXT NOT NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  UNIQUE KEY uk_interview_request (user_id, request_id),
  KEY idx_interview_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
