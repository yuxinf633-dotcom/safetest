-- =============================================================================
-- Kerberos 图书馆系统 — MySQL 8 全量库表（课设三级用户 + 图书分级 + 借还预约 + 审计）
-- 执行: mysql -u root -p < sql/schema.sql
-- =============================================================================

CREATE DATABASE IF NOT EXISTS kerberos_library DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE kerberos_library;

-- -----------------------------------------------------------------------------
-- KDC / 认证（刘紫妍）
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS kdc_user_credentials (
  user_id         VARCHAR(50)  NOT NULL COMMENT '学号/账号',
  password_hash   CHAR(64)     NOT NULL COMMENT 'SHA-256 hex',
  user_level      TINYINT      NOT NULL COMMENT '1读者 2馆员 3管理员',
  role_code       ENUM('READER','LIBRARIAN','ADMIN') NOT NULL DEFAULT 'READER',
  display_name    VARCHAR(100) NULL,
  account_status  TINYINT      NOT NULL DEFAULT 1 COMMENT '1正常 0冻结',
  failed_login_count INT       NOT NULL DEFAULT 0 COMMENT '连续认证失败次数',
  last_failed_at  DATETIME     NULL,
  rsa_public_key_pem TEXT      NULL COMMENT '用户 RSA 公钥 PEM，用于 AP 数字签名验签',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id),
  KEY idx_user_level (user_level),
  KEY idx_account_status (account_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kdc_service_registry (
  service_id   VARCHAR(50) NOT NULL,
  master_key   CHAR(64)    NOT NULL COMMENT 'hex-encoded shared key',
  PRIMARY KEY (service_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kdc_auth_failure_log (
  log_id       BIGINT       NOT NULL AUTO_INCREMENT,
  user_id      VARCHAR(50)  NOT NULL,
  failure_type VARCHAR(30)  NOT NULL DEFAULT 'AS_AUTH',
  network_type VARCHAR(10)  NOT NULL DEFAULT 'INTERNAL',
  detail       VARCHAR(255) NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (log_id),
  KEY idx_auth_fail_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kdc_ticket_revocation (
  user_id      VARCHAR(50) NOT NULL COMMENT '被强制下线的账号',
  revoked_by   VARCHAR(50) NULL COMMENT '操作管理员',
  reason       VARCHAR(255) NULL,
  revoked_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kdc_kerberos_policy (
  policy_key   VARCHAR(50) NOT NULL,
  policy_value VARCHAR(255) NOT NULL,
  description  VARCHAR(255) NULL,
  PRIMARY KEY (policy_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- -----------------------------------------------------------------------------
-- 资源目录 / AP 演示资源（与现有代码兼容）
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS lib_resource_catalog (
  res_id           INT          NOT NULL,
  res_name         VARCHAR(100) NOT NULL,
  req_level        TINYINT      NOT NULL COMMENT '1公开 2内部 3涉密',
  biz_action_code  TINYINT      NOT NULL COMMENT '资源默认允许的 AP action',
  ebook_type       VARCHAR(30)  NOT NULL DEFAULT 'EBOOK_PUBLIC',
  storage_path     VARCHAR(255) NOT NULL,
  summary_text     TEXT         NULL,
  PRIMARY KEY (res_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- -----------------------------------------------------------------------------
-- 图书业务（冯宇欣）
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS lib_book (
  book_id          INT          NOT NULL,
  isbn             VARCHAR(20)  NULL,
  title            VARCHAR(200) NOT NULL,
  author           VARCHAR(100) NULL,
  category         VARCHAR(50)  NULL,
  location         VARCHAR(100) NULL COMMENT '馆藏位置',
  total_count      INT          NOT NULL DEFAULT 1,
  available_count  INT          NOT NULL DEFAULT 1,
  security_level   TINYINT      NOT NULL COMMENT '1公开 2内部 3涉密',
  ebook_type       VARCHAR(30)  NOT NULL DEFAULT 'PHYSICAL',
  catalog_res_id   INT          NULL COMMENT '关联 lib_resource_catalog.res_id',
  shelf_status     TINYINT      NOT NULL DEFAULT 1 COMMENT '1在架 0下架',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (book_id),
  KEY idx_book_security (security_level),
  KEY idx_book_category (category),
  KEY idx_book_title (title)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_borrow_order (
  order_id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id          VARCHAR(50)  NOT NULL,
  book_id          INT          NOT NULL,
  status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  borrow_at        DATETIME     NULL,
  due_at           DATETIME     NULL,
  return_at        DATETIME     NULL,
  fine_amount      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  approved_by      VARCHAR(50)  NULL COMMENT '馆员审核人',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (order_id),
  KEY idx_borrow_user (user_id, status),
  KEY idx_borrow_user_book_status (user_id, book_id, status),
  KEY idx_borrow_status (status),
  KEY idx_borrow_book (book_id),
  CONSTRAINT fk_borrow_book FOREIGN KEY (book_id) REFERENCES lib_book(book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_reservation (
  reservation_id   BIGINT       NOT NULL AUTO_INCREMENT,
  user_id          VARCHAR(50)  NOT NULL,
  book_id          INT          NOT NULL,
  status           VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
  allocated_by     VARCHAR(50)  NULL,
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (reservation_id),
  KEY idx_resv_user (user_id, status),
  CONSTRAINT fk_resv_book FOREIGN KEY (book_id) REFERENCES lib_book(book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_fine_rule (
  rule_id      TINYINT        NOT NULL DEFAULT 1,
  daily_rate   DECIMAL(10,2)  NOT NULL DEFAULT 0.50 COMMENT '逾期每日罚金(元)',
  grace_days   INT            NOT NULL DEFAULT 3 COMMENT '宽限天数',
  max_fine     DECIMAL(10,2)  NOT NULL DEFAULT 50.00,
  PRIMARY KEY (rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_violation_record (
  violation_id   BIGINT       NOT NULL AUTO_INCREMENT,
  user_id        VARCHAR(50)  NOT NULL,
  book_id        INT          NULL,
  violation_type VARCHAR(50)  NOT NULL COMMENT 'OVERDUE/ILLEGAL_DOWNLOAD/LEVEL_VIOLATION',
  registered_by  VARCHAR(50)  NOT NULL COMMENT '登记馆员',
  detail         VARCHAR(500) NULL,
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (violation_id),
  KEY idx_violation_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_audit_log (
  log_id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id        VARCHAR(50)  NULL,
  action_code    TINYINT      NOT NULL COMMENT 'AP action 1-9',
  status_code    INT          NOT NULL,
  network_type   VARCHAR(10)  NOT NULL DEFAULT 'INTERNAL',
  resource_id    INT          NULL,
  detail         VARCHAR(1000) NULL,
  client_signature VARCHAR(512) NULL COMMENT '客户端 RSA 签名',
  server_signature VARCHAR(512) NULL COMMENT '服务端 RSA 签名',
  client_canonical VARCHAR(2000) NULL,
  server_canonical VARCHAR(2000) NULL,
  client_sig_verified TINYINT NOT NULL DEFAULT 0,
  server_sig_verified TINYINT NOT NULL DEFAULT 0,
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (log_id),
  KEY idx_audit_user (user_id, created_at),
  KEY idx_audit_action (action_code, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_notification (
  notification_id  BIGINT       NOT NULL AUTO_INCREMENT,
  user_id          VARCHAR(50)  NOT NULL,
  title            VARCHAR(100) NOT NULL,
  body             VARCHAR(500) NOT NULL,
  is_read          TINYINT      NOT NULL DEFAULT 0,
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (notification_id),
  KEY idx_notify_user (user_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_system_config (
  config_key   VARCHAR(50)  NOT NULL,
  config_value VARCHAR(500) NOT NULL,
  updated_by   VARCHAR(50)  NULL,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lib_daily_stats (
  stat_date     DATE         NOT NULL,
  borrow_count  INT          NOT NULL DEFAULT 0,
  return_count  INT          NOT NULL DEFAULT 0,
  visit_count   INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- -----------------------------------------------------------------------------
-- 种子数据（口令均为 123456 的 SHA-256 hex）
-- -----------------------------------------------------------------------------

INSERT INTO kdc_user_credentials (user_id, password_hash, user_level, role_code, display_name, account_status) VALUES
('20260001', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 1, 'READER', '张三(读者)', 1),
('20260002', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 2, 'LIBRARIAN', '李馆员', 1),
('ADMIN_01', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 3, 'ADMIN', '系统管理员', 1),
('GUEST_01', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 1, 'READER', '游客账号', 1)
ON DUPLICATE KEY UPDATE
  password_hash=VALUES(password_hash), user_level=VALUES(user_level),
  role_code=VALUES(role_code), display_name=VALUES(display_name);

INSERT INTO kdc_service_registry (service_id, master_key) VALUES
('TGS_SERVICE', 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90'),
('LIBRARY_SERVICE', 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90')
ON DUPLICATE KEY UPDATE master_key=VALUES(master_key);

INSERT INTO kdc_kerberos_policy (policy_key, policy_value, description) VALUES
('tgt.lifetime.sec', '28800', 'TGT 有效期(秒)'),
('st.lifetime.sec', '1800', 'ST 有效期(秒)'),
('auth.max.failures', '5', '连续认证失败锁定阈值'),
('auth.lock.minutes', '15', '锁定窗口(分钟)')
ON DUPLICATE KEY UPDATE policy_value=VALUES(policy_value);

INSERT INTO lib_resource_catalog (res_id, res_name, req_level, biz_action_code, ebook_type, storage_path, summary_text) VALUES
(1001, '《高等数学(第七版)》', 1, 1, 'EBOOK_PUBLIC', 'library-data/math_v7.txt', '公开资源：高等数学目录、教材简介、借阅说明。'),
(2001, '《实验室保密手册》', 2, 2, 'EBOOK_INTERNAL', 'library-data/lab_manual.txt', '内部资源：实验室安全规范、设备使用说明。'),
(3001, '《校史绝密档案1952》', 3, 2, 'EBOOK_INTERNAL', 'library-data/history_1952.txt', '机密资源：校史馆藏档案摘要。')
ON DUPLICATE KEY UPDATE res_name=VALUES(res_name);

INSERT INTO lib_book (book_id, isbn, title, author, category, location, total_count, available_count, security_level, ebook_type, catalog_res_id) VALUES
(1001, '978-7-04-039663-8', '高等数学(第七版)', '同济大学数学系', '理工', 'A区-1架-03', 10, 8, 1, 'EBOOK_PUBLIC', 1001),
(1002, '978-7-302-12345-1', '计算机网络(第8版)', '谢希仁', '理工', 'A区-2架-01', 5, 3, 1, 'PHYSICAL', NULL),
(2001, '978-INTERNAL-001', '实验室保密手册', '实验中心', '内部', 'B区-保密柜-01', 3, 2, 2, 'EBOOK_INTERNAL', 2001),
(2002, '978-INTERNAL-002', '馆员业务操作规范', '图书馆', '内部', 'B区-2架-05', 2, 2, 2, 'PHYSICAL', NULL),
(3001, '978-SECRET-1952', '校史绝密档案1952', '校史馆', '珍藏', 'C区-绝密库-01', 1, 1, 3, 'EBOOK_INTERNAL', 3001),
(3002, '978-SECRET-0002', '付费学术数据库镜像', '图书馆', '学术', 'C区-数字资源', 1, 1, 3, 'EBOOK_PAID', NULL)
ON DUPLICATE KEY UPDATE title=VALUES(title), available_count=VALUES(available_count);

INSERT INTO lib_fine_rule (rule_id, daily_rate, grace_days, max_fine) VALUES
(1, 0.50, 3, 50.00)
ON DUPLICATE KEY UPDATE daily_rate=VALUES(daily_rate);

INSERT INTO lib_borrow_order (order_id, user_id, book_id, status, borrow_at, due_at, return_at, fine_amount, approved_by) VALUES
(1, '20260001', 1002, 'BORROWED', DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY), NULL, 0.00, '20260002'),
(2, '20260001', 1001, 'RETURNED', DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_SUB(NOW(), INTERVAL 23 DAY), DATE_SUB(NOW(), INTERVAL 22 DAY), 0.00, '20260002'),
(3, '20260001', 1001, 'PENDING', NULL, NULL, NULL, 0.00, NULL)
ON DUPLICATE KEY UPDATE status=VALUES(status);

INSERT INTO lib_reservation (reservation_id, user_id, book_id, status) VALUES
(1, '20260001', 2001, 'WAITING'),
(2, 'GUEST_01', 1002, 'WAITING')
ON DUPLICATE KEY UPDATE status=VALUES(status);

INSERT INTO lib_notification (notification_id, user_id, title, body, is_read) VALUES
(1, '20260001', '借阅成功', '《计算机网络(第8版)》借阅已批准，请于到期日前归还。', 0),
(2, '20260001', '逾期提醒', '《计算机网络(第8版)》已逾期，请尽快归还。', 0),
(3, '20260002', '待审核订单', '读者 20260001 申请借阅《高等数学》，请处理。', 0)
ON DUPLICATE KEY UPDATE body=VALUES(body);

INSERT INTO lib_system_config (config_key, config_value, updated_by) VALUES
('library.name', 'Kerberos 智慧图书馆', 'ADMIN_01'),
('backup.last.time', '2026-05-18 00:00:00', 'ADMIN_01'),
('security.external.level3.block', 'true', 'ADMIN_01')
ON DUPLICATE KEY UPDATE config_value=VALUES(config_value);

INSERT INTO lib_daily_stats (stat_date, borrow_count, return_count, visit_count) VALUES
(CURDATE(), 12, 5, 48),
(DATE_SUB(CURDATE(), INTERVAL 1 DAY), 18, 9, 55)
ON DUPLICATE KEY UPDATE borrow_count=VALUES(borrow_count);

INSERT INTO lib_audit_log (user_id, action_code, status_code, network_type, resource_id, detail) VALUES
('20260001', 1, 200, 'INTERNAL', 1001, '读者查询公开图书'),
('20260001', 3, 200, 'INTERNAL', 1001, '提交借阅申请'),
('20260002', 6, 200, 'INTERNAL', 1002, '馆员审核借还'),
('ADMIN_01', 9, 200, 'INTERNAL', NULL, '管理员查看安全日志')
;
