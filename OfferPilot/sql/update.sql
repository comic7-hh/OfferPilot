USE `offer_pilot`;

-- 1. 扩充字段并取消邮箱必须填写的强制限制
ALTER TABLE `sys_user` 
ADD COLUMN `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '用户名' AFTER `id`,
ADD COLUMN `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '手机号' AFTER `email`,
MODIFY COLUMN `email` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '邮箱账号';

-- 2. 插入默认的 admin 账号 (密码为 123456 的 bcrypt 密文)
INSERT INTO `sys_user` (`username`, `email`, `password_hash`, `role`) 
VALUES ('admin', 'admin@offerpilot.com', '$2a$10$7EqJtq98hPqEX7fNZaSQoO.X/pXGZ6Z3T2xP2J4F8wz1pE3P4J2Q2', 'ADMIN');
