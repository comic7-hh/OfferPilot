-- Additive migration: preserves interviews, resumes and user records.
CREATE TABLE IF NOT EXISTS learning_plan (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  title VARCHAR(300) NOT NULL,
  start_date DATE NOT NULL,
  duration_days INT NOT NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uk_learning_source (user_id, session_id),
  KEY idx_learning_user (user_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS learning_task (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  plan_id BIGINT NOT NULL,
  question_index INT NOT NULL,
  category VARCHAR(100) NOT NULL,
  source_score INT NOT NULL,
  title VARCHAR(255) NOT NULL,
  instructions TEXT NOT NULL,
  due_date DATE NOT NULL,
  sort_order INT NOT NULL,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  completed_at DATETIME NULL,
  KEY idx_learning_task_plan (plan_id, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
