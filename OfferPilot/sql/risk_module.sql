-- Additive migration for user status and risk control
DELIMITER //
CREATE PROCEDURE add_user_status_if_not_exists()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() 
        AND TABLE_NAME = 'sys_user' 
        AND COLUMN_NAME = 'status'
    ) THEN
        ALTER TABLE `sys_user` ADD COLUMN `status` VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE(正常), BANNED(已封禁)';
    END IF;
END //
DELIMITER ;

CALL add_user_status_if_not_exists();
DROP PROCEDURE IF EXISTS add_user_status_if_not_exists;
