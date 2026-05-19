package com.netclass.library.client;

import com.formdev.flatlaf.FlatLightLaf;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.BusinessPanel;
import com.netclass.library.client.ui.HomePanel;
import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.LoginPanel;
import com.netclass.library.client.ui.RegisterDialog;
import com.netclass.library.client.ui.UiTheme;
import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.dto.ApResponsePayload;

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
import java.util.Map;

/**
 * Main window shell. Feature panels live in {@code client.ui}; this class owns routing and service calls.
 */
public class ClientUI extends JFrame {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String MOD_HOME = "HOME";
    private static final String MOD_QUERY = "QUERY";
    private static final String MOD_BORROW = "BORROW";
    private static final String MOD_RESERVE = "RESERVE";
    private static final String MOD_RENEW = "RENEW";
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
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(title);
        roleLabel.setForeground(UiTheme.ACCENT.darker());
        roleLabel.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        left.add(roleLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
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
        navPanel.setPreferredSize(new Dimension(172, 0));

        addNav("首页", MOD_HOME, 1);
        addNav("图书查询", MOD_QUERY, 1);
        addNav("借阅申请", MOD_BORROW, 1);
        addNav("预约图书", MOD_RESERVE, 1);
        addNav("续借", MOD_RENEW, 1);
        addNav("馆员工作台", MOD_STAFF, 2);
        addNav("系统管理", MOD_ADMIN, 3);
        navPanel.add(Box.createVerticalGlue());
        addNav("Kerberos 协议", MOD_KERBEROS, 1);
        return navPanel;
    }

    private void addNav(String text, String module, int minLevel) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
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
        moduleTitleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        moduleTitleLabel.setBorder(new EmptyBorder(4, 8, 0, 8));
        shell.add(moduleTitleLabel, BorderLayout.NORTH);
        modulePanel.setOpaque(true);
        modulePanel.setBackground(Color.WHITE);
        modulePanel.setBorder(BorderFactory.createLineBorder(UiTheme.PANEL_LINE));
        shell.add(modulePanel, BorderLayout.CENTER);
        return shell;
    }

    private void buildModulePanels() {
        modulePanel.add(new HomePanel(this::navigate, quickModules()), MOD_HOME);
        modulePanel.add(queryPanel(), MOD_QUERY);
        modulePanel.add(new BusinessPanel("借阅申请", "选择图书 ID 后提交借阅申请（action=3）",
                ActionCodes.BORROW_APPLY, "", false, this::runBusinessAp), MOD_BORROW);
        modulePanel.add(new BusinessPanel("预约图书", "预约所选图书（action=4）",
                ActionCodes.RESERVE, "", false, this::runBusinessAp), MOD_RESERVE);
        modulePanel.add(new BusinessPanel("续借", "对当前在借图书续借 7 天（action=5）",
                ActionCodes.RENEW, "", false, this::runBusinessAp), MOD_RENEW);
        modulePanel.add(staffPanel(), MOD_STAFF);
        modulePanel.add(adminPanel(), MOD_ADMIN);
        modulePanel.add(tracePanel, MOD_KERBEROS);
    }

    private Map<String, String> quickModules() {
        Map<String, String> modules = new LinkedHashMap<>();
        modules.put("图书查询", MOD_QUERY);
        modules.put("借阅申请", MOD_BORROW);
        modules.put("预约", MOD_RESERVE);
        modules.put("Kerberos / TGS", MOD_KERBEROS);
        modules.put("馆员工作台", MOD_STAFF);
        modules.put("系统管理", MOD_ADMIN);
        return modules;
    }

    private JPanel queryPanel() {
        JPanel p = new JPanel(new BorderLayout(10, 10));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(16, 20, 16, 20));
        JLabel desc = new JLabel("<html><b>查询与电子资源</b><br/>"
                + "支持 action=1 查询、action=2 电子资源下载。所有业务请求都需要先持有 ST。</html>");
        desc.setForeground(new Color(70, 80, 95));
        p.add(desc, BorderLayout.NORTH);
        p.add(new BusinessPanel("", "", ActionCodes.QUERY, "", true, this::runBusinessAp), BorderLayout.CENTER);
        return p;
    }

    private JPanel staffPanel() {
        JPanel wrap = new JPanel(new GridLayout(2, 1, 0, 10));
        wrap.setBackground(Color.WHITE);
        wrap.setBorder(new EmptyBorder(12, 16, 12, 16));
        wrap.add(new BusinessPanel("借还审核",
                "审核待读者借阅；在关键字填写 return 可登记归还（action=6）。",
                ActionCodes.RETURN_AUDIT, "return", false, this::runBusinessAp));
        wrap.add(new BusinessPanel("上下架管理",
                "关键字填写 off 表示下架；其他内容表示上架或查看库存（action=7）。",
                ActionCodes.SHELF_MANAGE, "off", false, this::runBusinessAp));
        return wrap;
    }

    private JPanel adminPanel() {
        JPanel p = new JPanel(new GridLayout(2, 1, 0, 10));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(12, 16, 12, 16));
        p.add(new BusinessPanel("用户管理",
                "留空列出用户；freeze:账号 / unfreeze:账号 可冻结或解冻用户（action=8）。",
                ActionCodes.USER_ADMIN, "", false, this::runBusinessAp));
        p.add(new BusinessPanel("安全日志",
                "查看认证、越权、借还等审计日志（action=9）。",
                ActionCodes.AUDIT_LOG, "", false, this::runBusinessAp));
        return p;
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
                    tracePanel.setResult(r.displayText() == null ? "" : r.displayText());
                    if (r.success()) {
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                    refreshCipherTextPanel();
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                }
            }
        }.execute();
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
        refreshCipherTextPanel();
    }

    private String formatTime(long epoch) {
        if (epoch <= 0) {
            return "-";
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(TIME_FMT);
    }

    private void refreshCipherTextPanel() {
        tracePanel.setCipherText(kerberos.formatCipherTextSummary());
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
            return new ApResult(false, null, "访问失败: " + e.getMessage());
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
