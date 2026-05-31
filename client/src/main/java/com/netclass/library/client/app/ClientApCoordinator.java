package com.netclass.library.client.app;

import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.StaffWorkbenchPanel;
import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.dto.BusinessResultPayload;

import javax.swing.*;
import java.util.Map;

/**
 * 读者 / 馆员 / 管理员 AP 请求调度与结果分发。
 */
public final class ClientApCoordinator {

    private final ClientUiContext ctx;
    private final ClientAuthCoordinator auth;

    public ClientApCoordinator(ClientUiContext ctx, ClientAuthCoordinator auth) {
        this.ctx = ctx;
        this.auth = auth;
    }

    public void runBusinessAp(int action, String resourceId, String rawKeyword, Integer levelFilter,
            String adminCommand) {
        if (!auth.ensureSt()) {
            return;
        }
        String keyword = normalizeKeyword(action, resourceId, rawKeyword, adminCommand);
        auth.appendKerberosLog("业务 AP action=" + action + " keyword=" + keyword);
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                return onApReq(keyword, levelFilter, action);
            }

            @Override
            protected void done() {
                try {
                    ApResult r = get();
                    String text = r.displayText() == null ? "" : r.displayText();
                    ctx.tracePanel.setResult(text);
                    if (action == ActionCodes.QUERY) {
                        ctx.libraryManagePanel.setQueryResult(text);
                    } else if (action == ActionCodes.DOWNLOAD) {
                        showLibraryOpDialog(action, r);
                    } else if (action == ActionCodes.BORROW_APPLY
                            || action == ActionCodes.RESERVE
                            || action == ActionCodes.RENEW) {
                        showLibraryOpDialog(action, r);
                    }
                    applyStaffResult(r);
                    applyAdminResult(r);
                    if (r.success()) {
                        ctx.tracePanel.setStepStatus(4, "成功");
                        ctx.tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    ctx.tracePanel.setResult("错误: " + e.getMessage());
                }
            }
        }.execute();
    }

    public void runStaffAp(int action, int bookId, String hint, StaffResultMode mode) {
        if (!auth.ensureSt()) {
            return;
        }
        ctx.staffResultMode = mode;
        auth.appendKerberosLog("馆员 AP action=" + action + " bookId=" + bookId
                + (hint == null ? "" : " hint=" + hint));
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                return onApReqWithResource(bookId, hint, action);
            }

            @Override
            protected void done() {
                try {
                    ApResult r = get();
                    String text = r.displayText() == null ? "" : r.displayText();
                    ctx.tracePanel.setResult(text);
                    applyStaffResult(r);
                    if (r.success()) {
                        ctx.tracePanel.setStepStatus(4, "成功");
                        ctx.tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    ctx.tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    ctx.staffResultMode = StaffResultMode.NONE;
                }
            }
        }.execute();
    }

    public void runAdminAp(int action, String hint, AdminResultMode mode) {
        if (action == ActionCodes.USER_ADMIN ? !auth.ensureTgt() : !auth.ensureSt()) {
            return;
        }
        ctx.adminResultMode = mode;
        auth.appendKerberosLog((action == ActionCodes.USER_ADMIN ? "KDC 用户管理" : "管理 AP")
                + " action=" + action + (hint == null ? "" : " hint=" + hint));
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                if (action == ActionCodes.USER_ADMIN) {
                    return onKdcUserAdmin(hint);
                }
                return onApReqWithResource(0, hint, action);
            }

            @Override
            protected void done() {
                try {
                    ApResult result = get();
                    String text = result.displayText() == null ? "" : result.displayText();
                    ctx.tracePanel.setResult(text);
                    applyAdminResult(result);
                    if (result.success()) {
                        ctx.tracePanel.setStepStatus(4, "成功");
                        ctx.tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    ctx.tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    ctx.adminResultMode = AdminResultMode.NONE;
                }
            }
        }.execute();
    }

    public void runApProbe() {
        runBusinessAp(ActionCodes.QUERY, "1001", "", null, "");
    }

    private void applyStaffResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();
        switch (ctx.staffResultMode) {
            case AUDIT_PANEL -> ctx.staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
            case RETURN_PANEL -> ctx.staffWorkbenchPanel.setReturnAuditResult(formatBusinessLines(r, text));
            case AUDIT_PANEL_DIALOG -> {
                ctx.staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            case RESERVATION_PANEL -> ctx.staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
            case RESERVATION_PANEL_DIALOG -> {
                ctx.staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            case SHELF_PANEL_DIALOG -> {
                ctx.staffWorkbenchPanel.setShelfResult(text);
                showLibraryOpDialog(ActionCodes.SHELF_MANAGE, r);
                if (r.success()) {
                    runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
                }
            }
            case SHELF_CATALOG_PANEL -> {
                BusinessResultPayload br = businessResult(r);
                if (br != null && br.lines() != null && !br.lines().isEmpty()) {
                    ctx.staffWorkbenchPanel.setShelfBooks(
                            StaffWorkbenchPanel.parseShelfBooks(br.lines()),
                            ctx.staffActions);
                } else {
                    ctx.staffWorkbenchPanel.setShelfResult(text);
                }
            }
            case ORDER_BORROW_QUERY -> showOrderQueryDialog(r, true);
            case ORDER_RETURN_QUERY -> showOrderQueryDialog(r, false);
            default -> {
            }
        }
    }

    private void applyAdminResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();
        switch (ctx.adminResultMode) {
            case USER_PANEL -> ctx.adminWorkbenchPanel.setUserResult(text);
            case USER_DIALOG -> {
                ctx.adminWorkbenchPanel.setUserResult(text);
                showLibraryOpDialog(ActionCodes.USER_ADMIN, r);
                if (r.success()) {
                    runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
                }
            }
            case SECURITY_LOG_PANEL -> ctx.adminWorkbenchPanel.setSecurityLogResult(text);
            default -> {
            }
        }
    }

    private void showOrderQueryDialog(ApResult r, boolean forApproveReject) {
        if (!r.success()) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        BusinessResultPayload br = businessResult(r);
        if (br == null || br.attributes() == null || br.attributes().isEmpty()) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        Map<String, String> attrs = br.attributes();
        String status = attrs.getOrDefault("status", "-");
        long orderId;
        try {
            orderId = Long.parseLong(attrs.getOrDefault("orderId", "0"));
        } catch (NumberFormatException e) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        String detail = formatOrderDetail(attrs);
        if (forApproveReject) {
            if (!"PENDING".equals(status)) {
                JOptionPane.showMessageDialog(ctx.frame,
                        detail + "\n\n当前状态为「" + status + "」，仅待审核（PENDING）订单可批准或拒绝。",
                        "借阅单查询 — 无法审核",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            int choice = JOptionPane.showOptionDialog(ctx.frame,
                    detail + "\n\n请选择操作：",
                    "借阅单查询 — 待审核",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE,
                    null,
                    new Object[]{"批准", "拒绝", "取消"},
                    "批准");
            if (choice == 0) {
                ctx.staffActions.approveOrder(orderId);
            } else if (choice == 1) {
                ctx.staffActions.rejectOrder(orderId);
            }
            return;
        }
        if (!"BORROWED".equals(status) && !"OVERDUE".equals(status)) {
            JOptionPane.showMessageDialog(ctx.frame,
                    detail + "\n\n当前状态为「" + status + "」，仅在借（BORROWED/OVERDUE）订单可登记归还。",
                    "归还单查询 — 无法归还",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        int choice = JOptionPane.showOptionDialog(ctx.frame,
                detail + "\n\n确认登记归还？",
                "归还单查询 — 在借",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                new Object[]{"登记归还", "取消"},
                "登记归还");
        if (choice == 0) {
            ctx.staffActions.registerReturn(orderId);
        }
    }

    private void showLibraryOpDialog(int action, ApResult r) {
        String op = ActionCodes.label(action);
        String msg = r.displayText();
        if (msg == null || msg.isBlank()) {
            msg = r.success() ? op + "已完成。" : op + "未成功，请查看 Kerberos 日志。";
        }
        JOptionPane.showMessageDialog(ctx.frame, msg,
                r.success() ? op + " — 成功" : op + " — 失败",
                r.success() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE);
    }

    private ApResult onApReqWithResource(int resourceId, String resourceHint, int action) {
        try {
            KerberosClientService.ApExchangeResult result =
                    ctx.kerberos.sendApRequestWithResource(resourceId, resourceHint, true, action);
            return new ApResult(result.success(), result.payload(), result.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（可能超时或服务端防重放静默丢弃，请退出重登并重新 TGS 后再试）";
            }
            return new ApResult(false, null, "访问失败: " + msg);
        }
    }

    private ApResult onKdcUserAdmin(String hint) {
        try {
            String command = "LIST_USERS";
            String target = null;
            String normalized = hint == null ? "" : hint.trim();
            if (normalized.startsWith("freeze:")) {
                command = "FREEZE";
                target = normalized.substring(7).trim();
            } else if (normalized.startsWith("unfreeze:")) {
                command = "UNFREEZE";
                target = normalized.substring(9).trim();
            }
            KerberosClientService.ApExchangeResult result =
                    ctx.kerberos.sendKdcAdminRequest(command, target, true);
            return new ApResult(result.success(), result.payload(), result.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（请确认 KDC 正在运行）";
            }
            return new ApResult(false, null, "KDC 用户管理失败: " + msg);
        }
    }

    private ApResult onApReq(String keyword, Integer levelFilter, int action) {
        try {
            KerberosClientService.ApExchangeResult r =
                    ctx.kerberos.sendApRequest(keyword, levelFilter, true, action);
            return new ApResult(r.success(), r.payload(), r.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（可能超时或服务端防重放静默丢弃，请退出重登并重新 TGS 后再试）";
            }
            return new ApResult(false, null, "访问失败: " + msg);
        }
    }

    private static String normalizeKeyword(int action, String resourceId, String rawKeyword, String adminCommand) {
        String keyword = rawKeyword == null ? "" : rawKeyword.trim();
        if (action == ActionCodes.USER_ADMIN && adminCommand != null && !adminCommand.isBlank()) {
            keyword = adminCommand.trim();
        }
        if (keyword.isEmpty() && resourceId != null) {
            keyword = resourceId;
        }
        return keyword;
    }

    private static String formatOrderDetail(Map<String, String> attrs) {
        StringBuilder sb = new StringBuilder();
        sb.append("借阅单 ID: ").append(attrs.getOrDefault("orderId", "-")).append('\n');
        sb.append("读者: ").append(attrs.getOrDefault("userId", "-")).append('\n');
        sb.append("图书: ").append(attrs.getOrDefault("bookId", "-"))
                .append(" · ").append(attrs.getOrDefault("title", "-")).append('\n');
        sb.append("状态: ").append(attrs.getOrDefault("status", "-"));
        if (attrs.containsKey("borrowAt")) {
            sb.append("\n借出时间: ").append(attrs.get("borrowAt"));
        }
        if (attrs.containsKey("dueAt")) {
            sb.append("\n应还时间: ").append(attrs.get("dueAt"));
        }
        if (attrs.containsKey("approvedBy")) {
            sb.append("\n审核人: ").append(attrs.get("approvedBy"));
        }
        return sb.toString();
    }

    private static String formatBusinessLines(ApResult r, String fallback) {
        BusinessResultPayload br = businessResult(r);
        if (br != null && br.lines() != null && !br.lines().isEmpty()) {
            return StaffWorkbenchPanel.formatResultLines(br.lines());
        }
        return fallback;
    }

    private static BusinessResultPayload businessResult(ApResult r) {
        if (r.payload() == null) {
            return null;
        }
        return r.payload().businessResult();
    }
}
