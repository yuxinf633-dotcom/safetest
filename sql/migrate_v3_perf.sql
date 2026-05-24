-- 性能索引（已有 kerberos_library 库时执行；新环境直接用 schema.sql 即可）
USE kerberos_library;

CREATE INDEX idx_borrow_user_book_status ON lib_borrow_order (user_id, book_id, status);
CREATE INDEX idx_borrow_status ON lib_borrow_order (status);

-- 若索引已存在会报错，可忽略重复项
