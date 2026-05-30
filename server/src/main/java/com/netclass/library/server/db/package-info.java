/**
 * 数据库连接包。
 *
 * <p>封装 HikariCP 连接池。所有 JDBC Repository 通过这里获取连接，避免每条 SQL 都重新创建
 * TCP 连接，提高远程 MySQL 联调性能。</p>
 */
package com.netclass.library.server.db;
