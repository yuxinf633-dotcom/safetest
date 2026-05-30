/**
 * 审计日志包。
 *
 * <p>负责记录 AP 业务访问日志，包括用户、动作编号、状态码、网络类型、资源 ID、
 * 客户端签名、服务端签名和签名原文。JDBC 实现写入 MySQL 的 lib_audit_log，
 * 内存实现用于无数据库时联调。</p>
 */
package com.netclass.library.server.audit;
