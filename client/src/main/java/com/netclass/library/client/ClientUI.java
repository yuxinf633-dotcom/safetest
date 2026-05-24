package com.netclass.library.client;

import com.formdev.flatlaf.FlatLightLaf;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.BusinessPanel;
import com.netclass.library.client.ui.HomePanel;
import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.LibraryManagePanel;
import com.netclass.library.client.ui.LoginPanel;
import com.netclass.library.client.ui.AdminWorkbenchPanel;
import com.netclass.library.client.ui.StaffWorkbenchPanel;
import com.netclass.library.client.ui.RegisterDialog;
import com.netclass.library.client.ui.UiTheme;
import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.BusinessResultPayload;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Main window shell. Feature panels live in {@code client.ui}; this class owns routing and service calls.
 */
public class ClientUI extends JFrame {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String MOD_HOME = "HOME";
    private static final String MOD_LIBRARY = "LIBRARY";
    private static final String MOD_STAFF = "STAFF";
    private static final String MOD_ADMIN = "ADMIN";
    private static final String MOD_KERBEROS = "KERBEROS";

    private final CardLayout rootCards = new CardLayout();
    private final JPanel rootPanel = new JPanel(rootCards);
    private final CardLayout moduleCards = new CardLayout();
    private final JPanel modulePanel = new JPanel(moduleCards);
    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final JPanel navPanel = new JPanel();

    private final JLabel statusBar = new JLabel("未登录");
    private final JLabel roleLabel = new JLabel("角色: -");
    private final JLabel moduleTitleLabel = new JLabel("首页");

    private final ClientSettings settings;
    private final KerberosClientService kerberos;
    private final LoginPanel loginPanel;
    private final KerberosTracePanel tracePanel;
    private final LibraryManagePanel libraryManagePanel;
    private final StaffWorkbenchPanel staffWorkbenchPanel;
    private final StaffWorkbenchPanel.Actions staffActions;
    private final AdminWorkbenchPanel adminWorkbenchPanel;

    private enum StaffResultMode {
        NONE,
        AUDIT_PANEL,
        RETURN_PANEL,
        AUDIT_PANEL_DIALOG,
        RESERVATION_PANEL,
        RESERVATION_PANEL_DIALOG,
        SHELF_PANEL_DIALOG,
        SHELF_CATALOG_PANEL,
        ORDER_BORROW_QUERY,
        ORDER_RETURN_QUERY
    }

    private StaffResultMode staffResultMode = StaffResultMode.NONE;

    private enum AdminResultMode {
        NONE, USER_PANEL, USER_DIALOG, SECURITY_LOG_PANEL
    }

    private AdminResultMode adminResultMode = AdminResultMode.NONE;

    private JButton activeNav;
    private boolean hasTgt;
    private boolean hasSt;
    private int loggedInUserLevel;

    public ClientUI() throws IOException {
        settings = ClientSettings.load();
        kerberos = new KerberosClientService(settings, this::appendKerberosLog);
        loginPanel = new LoginPanel(new LoginPanel.Listener() {
            @Override
            public void onLogin(String userId, String password) {
                handleLogin(userId, password);
            }

            @Override
            public void onRegister() {
                openRegister();
            }
        });
        libraryManagePanel = new LibraryManagePanel(this::runBusinessAp);
        staffActions = new StaffWorkbenchPanel.Actions() {
            @Override
            public void refreshPendingList(int bookId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "list", StaffResultMode.AUDIT_PANEL);
            }

            @Override
            public void refreshReturnList(int bookId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "return-list", StaffResultMode.RETURN_PANEL);
            }

            @Override
            public void approveOrder(long orderId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "approve:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void rejectOrder(long orderId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "reject:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void registerReturn(long orderId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "return:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void queryBorrowOrder(long orderId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_BORROW_QUERY);
            }

            @Override
            public void queryReturnOrder(long orderId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_RETURN_QUERY);
            }

            @Override
            public void refreshReservations(int bookId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "reservations", StaffResultMode.RESERVATION_PANEL);
            }

            @Override
            public void allocateReservation(long reservationId) {
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "allocate:" + reservationId, StaffResultMode.RESERVATION_PANEL_DIALOG);
            }

            @Override
            public void shelfOn(int bookId) {
                runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "on", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void shelfOff(int bookId) {
                runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "off", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void refreshAllBooks() {
                runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
            }
        };
        staffWorkbenchPanel = new StaffWorkbenchPanel(staffActions);
        adminWorkbenchPanel = new AdminWorkbenchPanel(new AdminWorkbenchPanel.Actions() {
            @Override
            public void refreshUserList() {
                runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
            }

            @Override
            public void freezeUser(String userId) {
                runAdminAp(ActionCodes.USER_ADMIN, "freeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void unfreezeUser(String userId) {
                runAdminAp(ActionCodes.USER_ADMIN, "unfreeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void refreshSecurityLog() {
                runAdminAp(ActionCodes.AUDIT_LOG, null, AdminResultMode.SECURITY_LOG_PANEL);
            }
        });
        tracePanel = new KerberosTracePanel(new KerberosTracePanel.Actions() {
            @Override
            public void runAs() {
                runAsReq();
            }

            @Override
            public void runTgs() {
                runTgsReq();
            }

            @Override
            public void runAp() {
                runApReq(ActionCodes.QUERY);
            }

            @Override
            public void viewCipher() {
                KerberosTracePanel.showCipherDialog(ClientUI.this, kerberos.buildCipherTextSections());
            }
        });

        setTitle("智慧图书馆管理系统");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);
        setContentPane(rootPanel);

        rootPanel.add(loginPanel, "LOGIN");
        rootPanel.add(buildMainShell(), "MAIN");
        buildModulePanels();
        refreshTicketPanel();
        rootCards.show(rootPanel, "LOGIN");
    }

    private void openRegister() {
        RegisterDialog dlg = new RegisterDialog(this, settings);
        dlg.setVisible(true);
        if (dlg.isRegistered()) {
            loginPanel.setRegisteredUser(dlg.registeredUserId());
        }
    }

    private JPanel buildMainShell() {
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(UiTheme.PAGE_BG);
        shell.add(buildMainHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(10, 10, 10, 10));
        body.add(buildSidebar(), BorderLayout.WEST);
        body.add(buildModuleContentShell(), BorderLayout.CENTER);
        shell.add(body, BorderLayout.CENTER);
        return shell;
    }

    private JPanel buildMainHeader() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.PANEL_LINE),
                new EmptyBorder(10, 16, 10, 16)));

        JLabel title = new JLabel("图书馆管理系统");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(title);
        roleLabel.setForeground(UiTheme.ACCENT.darker());
        roleLabel.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        left.add(roleLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        statusBar.setFont(UiTheme.UI_FONT);
        right.add(statusBar);
        JButton logout = new JButton("退出登录");
        UiTheme.stylePrimary(logout);
        logout.addActionListener(e -> logoutToLogin());
        right.add(logout);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildSidebar() {
        navPanel.setLayout(new BoxLayout(navPanel, BoxLayout.Y_AXIS));
        navPanel.setOpaque(true);
        navPanel.setBackground(Color.WHITE);
        navPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(8, 6, 8, 6)));
        navPanel.setPreferredSize(new Dimension(188, 0));

        addNav("首页", MOD_HOME, 1);
        addNav("图书管理", MOD_LIBRARY, 1);
        addNav("馆员工作台", MOD_STAFF, 2);
        addNav("系统管理", MOD_ADMIN, 3);
        navPanel.add(Box.createVerticalGlue());
        addNav("Kerberos 协议", MOD_KERBEROS, 1);
        return navPanel;
    }

    private void addNav(String text, String module, int minLevel) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setFont(UiTheme.UI_FONT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBackground(Color.WHITE);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.putClientProperty("module", module);
        b.putClientProperty("minLevel", minLevel);
        b.addActionListener(e -> {
            if (loggedInUserLevel < minLevel) {
                JOptionPane.showMessageDialog(this,
                        "当前角色无权访问「" + text + "」",
                        "权限不足", JOptionPane.WARNING_MESSAGE);
                return;
            }
            selectNav(b, module, text);
        });
        navButtons.put(module, b);
        navPanel.add(b);
        navPanel.add(Box.createVerticalStrut(4));
    }

    private void selectNav(JButton btn, String module, String title) {
        if (activeNav != null) {
            activeNav.setBackground(Color.WHITE);
            activeNav.setFont(UiTheme.UI_FONT);
        }
        activeNav = btn;
        btn.setBackground(UiTheme.ACCENT_SOFT);
        btn.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        moduleTitleLabel.setText(title);
        moduleCards.show(modulePanel, module);
    }

    private void navigate(String module) {
        JButton nav = navButtons.get(module);
        if (nav != null) {
            nav.doClick();
        }
    }

    private JPanel buildModuleContentShell() {
        JPanel shell = new JPanel(new BorderLayout(8, 8));
        shell.setOpaque(false);
        moduleTitleLabel.setFont(UiTheme.SECTION_TITLE_FONT);
        moduleTitleLabel.setBorder(new EmptyBorder(4, 8, 0, 8));
        shell.add(moduleTitleLabel, BorderLayout.NORTH);
        modulePanel.setOpaque(true);
        modulePanel.setBackground(Color.WHITE);
        modulePanel.setBorder(BorderFactory.createLineBorder(UiTheme.PANEL_LINE));
        shell.add(modulePanel, BorderLayout.CENTER);
        return shell;
    }

    private void buildModulePanels() {
        modulePanel.add(new HomePanel(), MOD_HOME);
        modulePanel.add(libraryManagePanel, MOD_LIBRARY);
        modulePanel.add(staffWorkbenchPanel, MOD_STAFF);
        modulePanel.add(adminWorkbenchPanel, MOD_ADMIN);
        modulePanel.add(tracePanel, MOD_KERBEROS);
    }

    private void handleLogin(String userId, String pwd) {
        if (userId.isEmpty() || pwd.isEmpty()) {
            loginPanel.setHint("账号与口令不能为空");
            return;
        }
        loginPanel.setHint("正在连接 KDC...");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd);
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        loginPanel.setHint("登录失败: " + kerberos.describeAsRepFailure());
                        return;
                    }
                    hasTgt = true;
                    tracePanel.setStepStatus(0, "成功");
                    tracePanel.setStepStatus(1, "成功");
                    refreshTicketPanel();
                    applyRoleUi(kerberos.userLevel() > 0 ? kerberos.userLevel() : 1);
                    statusBar.setText("已登录 · " + userId);
                    appendKerberosLog("AS 登录成功，已获取 TGT");
                    rootCards.show(rootPanel, "MAIN");
                    navigate(MOD_HOME);
                    loginPanel.resetHint();
                } catch (Exception ex) {
                    loginPanel.setHint("登录异常: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void logoutToLogin() {
        resetState();
        rootCards.show(rootPanel, "LOGIN");
    }

    private void resetState() {
        hasTgt = false;
        hasSt = false;
        loggedInUserLevel = 0;
        roleLabel.setText("角色: -");
        kerberos.clearSessionState();
        tracePanel.initSteps();
        refreshTicketPanel();
        tracePanel.clearOutput();
        loginPanel.clearLog();
        statusBar.setText("未登录");
    }

    private void runBusinessAp(int action, String resourceId, String rawKeyword, Integer levelFilter, String adminCommand) {
        if (!ensureSt()) {
            return;
        }
        String keyword = normalizeKeyword(action, resourceId, rawKeyword, adminCommand);
        appendKerberosLog("业务 AP action=" + action + " keyword=" + keyword);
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
                    tracePanel.setResult(text);
                    if (action == ActionCodes.QUERY) {
                        libraryManagePanel.setQueryResult(text);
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
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void runStaffAp(int action, int bookId, String hint, StaffResultMode mode) {
        if (!ensureSt()) {
            return;
        }
        staffResultMode = mode;
        appendKerberosLog("馆员 AP action=" + action + " bookId=" + bookId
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
                    tracePanel.setResult(text);
                    applyStaffResult(r);
                    if (r.success()) {
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    staffResultMode = StaffResultMode.NONE;
                }
            }
        }.execute();
    }

    private void applyStaffResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();
        switch (staffResultMode) {
            case AUDIT_PANEL -> staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
            case RETURN_PANEL -> staffWorkbenchPanel.setReturnAuditResult(formatBusinessLines(r, text));
            case AUDIT_PANEL_DIALOG -> {
                staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            case RESERVATION_PANEL -> staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
            case RESERVATION_PANEL_DIALOG -> {
                staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            case SHELF_PANEL_DIALOG -> {
                staffWorkbenchPanel.setShelfResult(text);
                showLibraryOpDialog(ActionCodes.SHELF_MANAGE, r);
                if (r.success()) {
                    runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
                }
            }
            case SHELF_CATALOG_PANEL -> {
                BusinessResultPayload br = businessResult(r);
                if (br != null && br.lines() != null && !br.lines().isEmpty()) {
                    staffWorkbenchPanel.setShelfBooks(
                            StaffWorkbenchPanel.parseShelfBooks(br.lines()),
                            staffActions);
                } else {
                    staffWorkbenchPanel.setShelfResult(text);
                }
            }
            case ORDER_BORROW_QUERY -> showOrderQueryDialog(r, true);
            case ORDER_RETURN_QUERY -> showOrderQueryDialog(r, false);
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
                JOptionPane.showMessageDialog(this,
                        detail + "\n\n当前状态为「" + status + "」，仅待审核（PENDING）订单可批准或拒绝。",
                        "借阅单查询 — 无法审核",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            int choice = JOptionPane.showOptionDialog(this,
                    detail + "\n\n请选择操作：",
                    "借阅单查询 — 待审核",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE,
                    null,
                    new Object[]{"批准", "拒绝", "取消"},
                    "批准");
            if (choice == 0) {
                staffActions.approveOrder(orderId);
            } else if (choice == 1) {
                staffActions.rejectOrder(orderId);
            }
            return;
        }
        if (!"BORROWED".equals(status) && !"OVERDUE".equals(status)) {
            JOptionPane.showMessageDialog(this,
                    detail + "\n\n当前状态为「" + status + "」，仅在借（BORROWED/OVERDUE）订单可登记归还。",
                    "归还单查询 — 无法归还",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        int choice = JOptionPane.showOptionDialog(this,
                detail + "\n\n确认登记归还？",
                "归还单查询 — 在借",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                new Object[]{"登记归还", "取消"},
                "登记归还");
        if (choice == 0) {
            staffActions.registerReturn(orderId);
        }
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

    private void runAdminAp(int action, String hint, AdminResultMode mode) {
        if (action == ActionCodes.USER_ADMIN ? !ensureTgt() : !ensureSt()) {
            return;
        }
        adminResultMode = mode;
        appendKerberosLog((action == ActionCodes.USER_ADMIN ? "KDC 用户管理" : "管理 AP")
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
                    tracePanel.setResult(text);
                    applyAdminResult(result);
                    if (result.success()) {
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    adminResultMode = AdminResultMode.NONE;
                }
            }
        }.execute();
    }

    private void applyAdminResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();
        switch (adminResultMode) {
            case USER_PANEL -> adminWorkbenchPanel.setUserResult(text);
            case USER_DIALOG -> {
                adminWorkbenchPanel.setUserResult(text);
                showLibraryOpDialog(ActionCodes.USER_ADMIN, r);
                if (r.success()) {
                    runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
                }
            }
            case SECURITY_LOG_PANEL -> adminWorkbenchPanel.setSecurityLogResult(text);
            default -> {
            }
        }
    }

    private ApResult onApReqWithResource(int resourceId, String resourceHint, int action) {
        try {
            KerberosClientService.ApExchangeResult result =
                    kerberos.sendApRequestWithResource(resourceId, resourceHint, true, action);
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
                    kerberos.sendKdcAdminRequest(command, target, true);
            return new ApResult(result.success(), result.payload(), result.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（请确认 KDC 正在运行）";
            }
            return new ApResult(false, null, "KDC 用户管理失败: " + msg);
        }
    }

    private void showLibraryOpDialog(int action, ApResult r) {
        String op = ActionCodes.label(action);
        String msg = r.displayText();
        if (msg == null || msg.isBlank()) {
            msg = r.success() ? op + "已完成。" : op + "未成功，请查看 Kerberos 日志。";
        }
        JOptionPane.showMessageDialog(this, msg,
                r.success() ? op + " — 成功" : op + " — 失败",
                r.success() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE);
    }

    private String normalizeKeyword(int action, String resourceId, String rawKeyword, String adminCommand) {
        String keyword = rawKeyword == null ? "" : rawKeyword.trim();
        if (action == ActionCodes.USER_ADMIN && adminCommand != null && !adminCommand.isBlank()) {
            keyword = adminCommand.trim();
        }
        if (keyword.isEmpty() && resourceId != null) {
            keyword = resourceId;
        }
        return keyword;
    }

    private void runApReq(int action) {
        runBusinessAp(action, "1001", "", null, "");
    }

    private boolean ensureSt() {
        if (!hasSt) {
            JOptionPane.showMessageDialog(this,
                    "请先在「Kerberos 协议」模块执行 TGS 获取 ST。",
                    "需要服务票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    private boolean ensureTgt() {
        if (!hasTgt) {
            JOptionPane.showMessageDialog(this,
                    "请先登录获取 TGT。",
                    "需要认证票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    private void runAsReq() {
        String userId = loginPanel.currentUserId();
        String pwd = loginPanel.currentPassword();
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
                        hasTgt = true;
                        hasSt = false;
                        tracePanel.setStepStatus(0, "成功");
                        tracePanel.setStepStatus(1, "成功");
                        tracePanel.setStepStatus(2, "待执行");
                        tracePanel.setStepStatus(3, "待执行");
                        appendKerberosLog("AS 成功");
                    } else {
                        tracePanel.setStepStatus(0, "失败");
                        tracePanel.setStepStatus(1, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("AS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void runTgsReq() {
        if (!hasTgt) {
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
                        hasSt = true;
                        tracePanel.setStepStatus(2, "成功");
                        tracePanel.setStepStatus(3, "成功");
                        appendKerberosLog("TGS 成功，已获取 ST");
                    } else {
                        tracePanel.setStepStatus(2, "失败");
                        tracePanel.setStepStatus(3, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("TGS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void refreshTicketPanel() {
        tracePanel.refreshTickets(hasTgt, formatTime(kerberos.tgtExpireAtMillis()), hasSt,
                formatTime(kerberos.stExpireAtMillis()));
    }

    private String formatTime(long epoch) {
        if (epoch <= 0) {
            return "-";
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(TIME_FMT);
    }

    private void appendKerberosLog(String message) {
        SwingUtilities.invokeLater(() -> {
            String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message;
            tracePanel.appendLog(line);
            loginPanel.appendLog(message);
        });
    }

    private boolean onAsReq(String userId, String password) {
        try {
            return kerberos.sendAsRequest(userId, password, true);
        } catch (Exception e) {
            appendKerberosLog("AS 错误: " + e.getMessage());
            return false;
        }
    }

    private boolean onTgsReq() {
        try {
            return kerberos.sendTgsRequest(true);
        } catch (Exception e) {
            appendKerberosLog("TGS 错误: " + e.getMessage());
            return false;
        }
    }

    private ApResult onApReq(String keyword, Integer levelFilter, int action) {
        try {
            KerberosClientService.ApExchangeResult r =
                    kerberos.sendApRequest(keyword, levelFilter, true, action);
            return new ApResult(r.success(), r.payload(), r.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（可能超时或服务端防重放静默丢弃，请退出重登并重新 TGS 后再试）";
            }
            return new ApResult(false, null, "访问失败: " + msg);
        }
    }

    private void applyRoleUi(int level) {
        loggedInUserLevel = level;
        String roleName = switch (level) {
            case 3 -> "超级管理员";
            case 2 -> "图书馆馆员";
            default -> "普通读者";
        };
        roleLabel.setText("角色: " + roleName + " (L" + level + ")");
        for (Map.Entry<String, JButton> e : navButtons.entrySet()) {
            int min = (int) e.getValue().getClientProperty("minLevel");
            e.getValue().setEnabled(level >= min);
        }
    }

    private record ApResult(boolean success, ApResponsePayload payload, String displayText) {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatLightLaf.setup();
                UIManager.put("defaultFont", new FontUIResource(UiTheme.UI_FONT));
            } catch (Exception ignored) {
            }
            try {
                ClientUI ui = new ClientUI();
                ui.setVisible(true);
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "启动失败: " + e.getMessage(), "错误",
                        JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
