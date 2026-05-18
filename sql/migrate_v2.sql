-- 从旧版 schema 升级到 v2（已有 kerberos_library 库时执行）
USE kerberos_library;

ALTER TABLE kdc_user_credentials
  ADD COLUMN IF NOT EXISTS role_code VARCHAR(20) NOT NULL DEFAULT 'READER' AFTER user_level,
  ADD COLUMN IF NOT EXISTS display_name VARCHAR(100) NULL AFTER role_code,
  ADD COLUMN IF NOT EXISTS failed_login_count INT NOT NULL DEFAULT 0 AFTER account_status,
  ADD COLUMN IF NOT EXISTS last_failed_at DATETIME NULL AFTER failed_login_count,
  ADD COLUMN IF NOT EXISTS created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  ADD COLUMN IF NOT EXISTS updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP;

-- MySQL 8.0.12+ 不支持 ADD COLUMN IF NOT EXISTS 时，请忽略重复列错误后手动执行下方建表语句。
-- 建议新环境直接执行 schema.sql。
