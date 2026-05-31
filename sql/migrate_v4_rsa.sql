-- RSA per-user keys + audit signature columns (双向不可否认)
USE kerberos_library;

ALTER TABLE kdc_user_credentials
  ADD COLUMN rsa_public_key_pem TEXT NULL COMMENT '用户 RSA 公钥 PEM' AFTER last_failed_at;

ALTER TABLE lib_audit_log
  ADD COLUMN client_signature VARCHAR(512) NULL COMMENT '客户端 RSA 签名' AFTER detail,
  ADD COLUMN server_signature VARCHAR(512) NULL COMMENT '服务端 RSA 签名' AFTER client_signature,
  ADD COLUMN client_canonical VARCHAR(2000) NULL AFTER server_signature,
  ADD COLUMN server_canonical VARCHAR(2000) NULL AFTER client_canonical,
  ADD COLUMN client_sig_verified TINYINT NOT NULL DEFAULT 0 AFTER server_canonical,
  ADD COLUMN server_sig_verified TINYINT NOT NULL DEFAULT 0 AFTER client_sig_verified;

UPDATE kdc_user_credentials SET rsa_public_key_pem = '-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAk/sbWYz779eWmOOG22yu
p2ME25KZys4VZ7aqtl86D4qBqgaUbpiQuCmi7IWHrXn6bdk2Ti2uKW4IydsOkpO/
s6bUoBy9dq0jGybsp9Xlbgzb5LkK7jx8wggg39gnNQAB52MVH7qVyQzQRFf/3VLY
vqpV5El/xcgIVxieULxbPkeW9ye7jamS012KdmjT9F4rzZ+Z4NYlhFGUQGAq9Xbs
1hh/e15dyqsKTaYr7gGYj8IIahJ/nZ9HCJmo3PeZm3e8Rtf0SskL7FGqEYt3MCXJ
DfWCD5+VZMk2wyYyM6Y8m7bloT35EcYBARJWtqFeQ7vvdJPVuTKG3kLusSeYPjAc
wQIDAQAB
-----END PUBLIC KEY-----
' WHERE user_id = '20260001';

UPDATE kdc_user_credentials SET rsa_public_key_pem = '-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA8dAbeFVbOrnMyVQmaxj3
EP5Br2r6swAYCy5CG5QNR50uC2CALlfMp+5bOTkjgHf0VjwQ1YOpMSs22HVo8adX
QJHIzCoIY2gsflxXmWcfFCwlQPCtkihjYS6sbudH5oAWD2SjQsMzHbAXEZqcIl9B
eS4YRmwskQC4xN3G4dvefeWcA6NyuDC9/xGuv1eG++9AFbkIL6HCQVqUhPEHEaYK
Wc+cErqoFFOugCg1krFwe6BC/rXK4vX74TYG8lxGQy6WeRjzboTrhRQIUx/mOpHm
fqgFauED7D7CHN+quIbZIV88y/ETcZOYGbIwX06MQOorcC4cIyPRvQFzaRzjQli1
iwIDAQAB
-----END PUBLIC KEY-----
' WHERE user_id = '20260002';

UPDATE kdc_user_credentials SET rsa_public_key_pem = '-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1Vn0bqciIwMsvSP0rKkP
+UYlFBz89L6Oe0wjAWx6xfiPZEeS/BytkHDpgRDznjjy9LgjDgYs1iGL78Ga7gqh
79YOvX9wS0Itr+Z9JQrOv0ipIjJeMyH6alTa3LarJ5jwvWUboQamC+XCpjoJ2IwY
J9GXlGr1KXS8AxbR49mvYqyL2nhMCTK7K7Ck54x2iLuCjviQtHxGXDIIj02DeBwg
+4ADgBIRiscntov9Wk2wrUkrxwcjOOgBX40YWgz3WngW1NzGCoJYvjmnS4D3asEK
DM2U4M7gPnPjLJ/6ffYACCamnLBCs1tuutb2cyD4jbNQ5qggRK9gZfs9rGmYeGEm
5wIDAQAB
-----END PUBLIC KEY-----
' WHERE user_id = 'ADMIN_01';
