package com.netclass.library.client.app;

import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.RegisterDialog;

import javax.swing.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 登录、AS/TGS、票据检查、角色 UI、Kerberos 日志。
 */
public final class ClientAuthCoordinator {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ClientUiContext ctx;

    public ClientAuthCoordinator(ClientUiContext ctx) {
        this.ctx = ctx;
    }

    public void openRegister() {
        RegisterDialog dlg = new RegisterDialog(ctx.frame, ctx.settings, this::appendWirePacket);
        dlg.setVisible(true);
        if (dlg.isRegistered()) {
            ctx.loginPanel.setRegisteredUser(dlg.registeredUserId());
        }
    }

    public void handleLogin(String userId, String pwd) {
        if (userId.isEmpty() || pwd.isEmpty()) {
            ctx.loginPanel.setHint("账号与口令不能为空");
            return;
        }
        ctx.loginPanel.setHint("正在连接 KDC...");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd);
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        ctx.loginPanel.setHint("登录失败: " + ctx.kerberos.describeAsRepFailure());
                        return;
                    }
                    ctx.hasTgt = true;
                    ctx.tracePanel.setStepStatus(0, "成功");
                    ctx.tracePanel.setStepStatus(1, "成功");
                    refreshTicketPanel();
                    applyRoleUi(ctx.kerberos.userLevel() > 0 ? ctx.kerberos.userLevel() : 1);
                    ctx.statusBar.setText("已登录 · " + userId);
                    appendKerberosLog("AS 登录成功，已获取 TGT");
                    ctx.rootCards.show(ctx.rootPanel, "MAIN");
                    navigate(ClientModules.HOME);
                    ctx.loginPanel.resetHint();
                } catch (Exception ex) {
                    ctx.loginPanel.setHint("登录异常: " + ex.getMessage());
                }
            }
        }.execute();
    }

    public void logoutToLogin() {
        resetState();
        ctx.rootCards.show(ctx.rootPanel, "LOGIN");
    }

    public void resetState() {
        ctx.hasTgt = false;
        ctx.hasSt = false;
        ctx.loggedInUserLevel = 0;
        ctx.roleLabel.setText("角色: -");
        ctx.kerberos.clearSessionState();
        ctx.tracePanel.initSteps();
        refreshTicketPanel();
        ctx.tracePanel.clearOutput();
        ctx.loginPanel.clearLog();
        ctx.statusBar.setText("未登录");
    }

    public boolean ensureSt() {
        if (!ctx.hasSt) {
            JOptionPane.showMessageDialog(ctx.frame,
                    "请先在「Kerberos 协议」模块执行 TGS 获取 ST。",
                    "需要服务票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    public boolean ensureTgt() {
        if (!ctx.hasTgt) {
            JOptionPane.showMessageDialog(ctx.frame,
                    "请先登录获取 TGT。",
                    "需要认证票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    public void runAsReq() {
        String userId = ctx.loginPanel.currentUserId();
        String pwd = ctx.loginPanel.currentPassword();
        if (userId.isEmpty() || pwd.isEmpty()) {
            appendKerberosLog("AS 失败: 账号或口令为空");
            return;
        }
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd);
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (ok) {
                        ctx.hasTgt = true;
                        ctx.hasSt = false;
                        ctx.tracePanel.setStepStatus(0, "成功");
                        ctx.tracePanel.setStepStatus(1, "成功");
                        ctx.tracePanel.setStepStatus(2, "待执行");
                        ctx.tracePanel.setStepStatus(3, "待执行");
                        appendKerberosLog("AS 成功");
                    } else {
                        ctx.tracePanel.setStepStatus(0, "失败");
                        ctx.tracePanel.setStepStatus(1, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("AS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    public void runTgsReq() {
        if (!ctx.hasTgt) {
            appendKerberosLog("请先完成 AS");
            return;
        }
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onTgsReq();
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (ok) {
                        ctx.hasSt = true;
                        ctx.tracePanel.setStepStatus(2, "成功");
                        ctx.tracePanel.setStepStatus(3, "成功");
                        appendKerberosLog("TGS 成功，已获取 ST");
                    } else {
                        ctx.tracePanel.setStepStatus(2, "失败");
                        ctx.tracePanel.setStepStatus(3, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("TGS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    public void viewCipher() {
        KerberosTracePanel.showCipherDialog(ctx.frame, ctx.kerberos.buildCipherTextSections());
    }

    public void refreshTicketPanel() {
        ctx.tracePanel.refreshTickets(ctx.hasTgt, formatTime(ctx.kerberos.tgtExpireAtMillis()), ctx.hasSt,
                formatTime(ctx.kerberos.stExpireAtMillis()));
    }

    public void appendKerberosLog(String message) {
        SwingUtilities.invokeLater(() -> {
            String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message;
            ctx.tracePanel.appendLog(line);
            ctx.loginPanel.appendLog(message);
        });
    }

    public void appendWirePacket(String message) {
        SwingUtilities.invokeLater(() -> {
            if (ctx.tracePanel != null) {
                ctx.tracePanel.appendPacket(message);
            }
        });
    }

    public boolean onAsReq(String userId, String password) {
        try {
            return ctx.kerberos.sendAsRequest(userId, password, true);
        } catch (Exception e) {
            appendKerberosLog("AS 错误: " + e.getMessage());
            return false;
        }
    }

    public boolean onTgsReq() {
        try {
            return ctx.kerberos.sendTgsRequest(true);
        } catch (Exception e) {
            appendKerberosLog("TGS 错误: " + e.getMessage());
            return false;
        }
    }

    public void applyRoleUi(int level) {
        ctx.loggedInUserLevel = level;
        String roleName = switch (level) {
            case 3 -> "超级管理员";
            case 2 -> "图书馆馆员";
            default -> "普通读者";
        };
        ctx.roleLabel.setText("角色: " + roleName + " (L" + level + ")");
        for (var e : ctx.navButtons.entrySet()) {
            int min = (int) e.getValue().getClientProperty("minLevel");
            e.getValue().setEnabled(level >= min);
        }
    }

    public void navigate(String module) {
        JButton nav = ctx.navButtons.get(module);
        if (nav != null) {
            nav.doClick();
        }
    }

    private String formatTime(long epoch) {
        if (epoch <= 0) {
            return "-";
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(TIME_FMT);
    }
}
