/**
 * Library Server 服务端总包。
 *
 * <p>本模块负责 Kerberos AP 阶段：接收客户端 AP_REQ，验证 TGS 签发的服务票据 ST，
 * 解密 Authenticator 和业务请求，完成权限控制、图书业务处理、审计记录，并把 AP_REP
 * 用 DES 会话密钥加密后返回客户端。</p>
 */
package com.netclass.library.server;
