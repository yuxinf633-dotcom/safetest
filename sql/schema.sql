-- Kerberos library system — MySQL 8 (design doc §4.7)

CREATE DATABASE IF NOT EXISTS kerberos_library DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE kerberos_library;

CREATE TABLE IF NOT EXISTS kdc_user_credentials (
  user_id VARCHAR(50) NOT NULL COMMENT '学号/账号',
  password_hash CHAR(64) NOT NULL COMMENT 'SHA-256 hex of password',
  user_level TINYINT NOT NULL COMMENT '1-3',
  account_status TINYINT NOT NULL DEFAULT 1 COMMENT '1正常 0锁定',
  PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kdc_service_registry (
  service_id VARCHAR(50) NOT NULL,
  master_key CHAR(64) NOT NULL COMMENT 'hex-encoded shared key',
  PRIMARY KEY (service_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_resource_catalog (
  res_id INT NOT NULL,
  res_name VARCHAR(100) NOT NULL,
  req_level TINYINT NOT NULL,
  biz_action_code TINYINT NOT NULL COMMENT '1=query 2=download',
  storage_path VARCHAR(255) NOT NULL,
  summary_text TEXT NULL COMMENT 'query response text',
  PRIMARY KEY (res_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Seed (password 123456 SHA-256 hex)
INSERT INTO kdc_user_credentials (user_id, password_hash, user_level, account_status) VALUES
('20260001', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 1, 1),
('20260002', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 2, 1),
('ADMIN_01', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 3, 1)
ON DUPLICATE KEY UPDATE password_hash=VALUES(password_hash);

INSERT INTO kdc_service_registry (service_id, master_key) VALUES
('LIBRARY_SERVICE', 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90')
ON DUPLICATE KEY UPDATE master_key=VALUES(master_key);

INSERT INTO lib_resource_catalog (res_id, res_name, req_level, biz_action_code, storage_path, summary_text) VALUES
(1001, '《高等数学(第七版)》', 1, 1, 'library-data/math_v7.txt', '公开资源：高等数学目录、教材简介、借阅说明。'),
(2001, '《实验室保密手册》', 2, 2, 'library-data/lab_manual.txt', '内部资源：实验室安全规范、设备使用说明。'),
(3001, '《校史绝密档案1952》', 3, 2, 'library-data/history_1952.txt', '机密资源：校史馆藏档案摘要，仅馆长内网可访问。')
ON DUPLICATE KEY UPDATE res_name=VALUES(res_name);
