/**
 * 网络收发包包。
 *
 * <p>负责 Library Server 的 TCP 监听、读取客户端 AP_REQ、校验协议帧、调用 AP 安全层和业务层，
 * 并把 AP_REP 封装成协议帧写回客户端。</p>
 */
package com.netclass.library.server.net;
