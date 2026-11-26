-- Additive migration for job application stage pipeline
DELIMITER //
CREATE PROCEDURE add_job_application_status_if_not_exists()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() 
        AND TABLE_NAME = 'job_info' 
        AND COLUMN_NAME = 'application_status'
    ) THEN
        ALTER TABLE `job_info` ADD COLUMN `application_status` VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '投递阶段: PENDING(待投递), APPLIED(已投递), WRITTEN_TEST(笔试/测评), INTERVIEWING(面试中), OFFER(已拿Offer), REJECTED(已结束)' AFTER `parsed_jd`;
    END IF;
END //
DELIMITER ;

CALL add_job_application_status_if_not_exists();
DROP PROCEDURE IF EXISTS add_job_application_status_if_not_exists;
