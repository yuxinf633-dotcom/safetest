package com.netclass.library.client;

import com.formdev.flatlaf.FlatLightLaf;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.RegisterDialog;
import com.netclass.library.common.ActionCodes;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.plaf.FontUIResource;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kerberos 图书馆客户端：登录/注册 → 主界面（首页 + 左侧模块 + Kerberos 调试）。
 */
public class ClientUI extends JFrame {

    private static final Color ACCENT = new Color(41, 98, 255);
    private static final Color ACCENT_SOFT = new Color(232, 240, 255);
    private static final Color PAGE_BG = new Color(245, 247, 252);
    private static final Color PANEL_LINE = new Color(210, 218, 232);
    private static final Color NAV_HOVER = new Color(228, 236, 252);
    private static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    private static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);

    private static final String MOD_HOME = "HOME";
    private static final String MOD_QUERY = "QUERY";
    private static final String MOD_BORROW = "BORROW";
    private static final String MOD_RESERVE = "RESERVE";
    private static final String MOD_RENEW = "RENEW";
    private static final String MOD_STAFF = "STAFF";
    private static final String MOD_ADMIN = "ADMIN";
    private static final String MOD_KERBEROS = "KERBEROS";

    private final JTextField userIdField = new JTextField(14);
    private final JPasswordField passwordField = new JPasswordField(14);
    private final JLabel loginHintLabel = new JLabel("使用 Kerberos AS 完成身份认证");
    private final JTextArea loginLogArea = new JTextArea(3, 40);

    private final DefaultListModel<String> stepModel = new DefaultListModel<>();
    private final JList<String> stepList = new JList<>(stepModel);
    private final DefaultTableModel ticketModel = new DefaultTableModel(
            new Object[]{"票据类型", "状态", "过期时间"}, 0);
    private final JTable ticketTable = new JTable(ticketModel);
    private final JTextArea resultArea = new JTextArea();
    private final JTextArea cipherTextArea = new JTextArea();
    private final JTextArea kerberosLogArea = new JTextArea();

    private final JLabel statusBar = new JLabel("未登录");
    private final JLabel roleLabel = new JLabel("角色: —");
    private final JComboBox<String> resourceIdBox = new JComboBox<>(
            new String[]{"1001", "1002", "2001", "2002", "3001", "3002"});
    private final JTextField keywordField = new JTextField(18);
    private final JTextField adminHintField = new JTextField(22);
    private final JComboBox<String> levelFilterBox = new JComboBox<>(
            new String[]{"全部等级", "Level 1", "Level 2", "Level 3"});
    private final JLabel moduleTitleLabel = new JLabel("首页");

    private final CardLayout rootCards = new CardLayout();
    private final JPanel rootPanel = new JPanel(rootCards);
    private final CardLayout moduleCards = new CardLayout();
    private final JPanel modulePanel = new JPanel(moduleCards);

    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final JPanel navPanel = new JPanel();
    private JButton activeNav;

    private final ClientSettings settings;
    private final KerberosClientService kerberos;

    private boolean hasTgt;
    private boolean hasSt;
    private int loggedInUserLevel;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public ClientUI() throws IOException {
        settings = ClientSettings.load();
        kerberos = new KerberosClientService(settings, this::appendKerberosLog);

        setTitle("智慧图书馆管理系统");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);
        setContentPane(rootPanel);

        rootPanel.add(buildLoginPage(), "LOGIN");
        rootPanel.add(buildMainShell(), "MAIN");

        buildModulePanels();
        initStepPanel();
        refreshTicketPanel();
        rootCards.show(rootPanel, "LOGIN");
    }

    private static Border sectionBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                title, TitledBorder.LEADING, TitledBorder.TOP, TITLE_FONT, new Color(55, 65, 85));
        return BorderFactory.createCompoundBorder(tb, new EmptyBorder(10, 12, 12, 12));
    }

    private static void stylePrimary(JButton b) {
        b.putClientProperty("JButton.buttonType", "default");
    }

    private static void styleMonoArea(JTextArea ta, int rows) {
        ta.setRows(rows);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        ta.setBackground(new Color(252, 253, 255));
        ta.setMargin(new Insets(6, 8, 6, 8));
    }

    // —— 登录页 ——

    private JPanel buildLoginPage() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(PAGE_BG);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ACCENT);
        header.setBorder(new EmptyBorder(28, 36, 28, 36));
        JLabel t1 = new JLabel("智慧图书馆管理系统");
        t1.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        t1.setForeground(Color.WHITE);
        JLabel t2 = new JLabel("Kerberos 统一身份认证 · 分级资源访问 · 借还预约");
        t2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        t2.setForeground(new Color(220, 230, 255));
        JPanel ht = new JPanel(new GridLayout(2, 1, 0, 6));
        ht.setOpaque(false);
        ht.add(t1);
        ht.add(t2);
        header.add(ht, BorderLayout.WEST);
        wrapper.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(true);
        center.setBackground(PAGE_BG);
        center.setBorder(new EmptyBorder(24, 24, 24, 24));

        JPanel card = new JPanel(new BorderLayout(0, 14));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PANEL_LINE),
                new EmptyBorder(24, 28, 20, 28)));
        card.setPreferredSize(new Dimension(440, 340));
        card.setMinimumSize(new Dimension(400, 300));

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(8, 4, 8, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridx = 0;
        g.gridy = 0;
        g.weightx = 0;
        form.add(label("账号"), g);
        g.gridx = 1;
        g.weightx = 1;
        userIdField.setText("20260001");
        form.add(userIdField, g);
        g.gridx = 0;
        g.gridy = 1;
        g.weightx = 0;
        form.add(label("口令"), g);
        g.gridx = 1;
        passwordField.setText("123456");
        form.add(passwordField, g);

        loginHintLabel.setForeground(new Color(100, 110, 125));
        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        form.add(loginHintLabel, g);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        JButton loginBtn = new JButton("登录");
        stylePrimary(loginBtn);
        loginBtn.addActionListener(e -> handleLogin());
        JButton regBtn = new JButton("注册读者账号");
        regBtn.addActionListener(e -> openRegister());
        JButton clearBtn = new JButton("清空");
        clearBtn.addActionListener(e -> {
            userIdField.setText("");
            passwordField.setText("");
            loginHintLabel.setText("使用 Kerberos AS 完成身份认证");
        });
        btns.add(loginBtn);
        btns.add(regBtn);
        btns.add(clearBtn);
        g.gridy = 3;
        form.add(btns, g);

        card.add(form, BorderLayout.NORTH);

        styleMonoArea(loginLogArea, 3);
        loginLogArea.setText("登录日志（仅显示最近几条）\n");
        JScrollPane logScroll = new JScrollPane(loginLogArea);
        logScroll.setPreferredSize(new Dimension(360, 72));
        logScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE), "简要日志",
                TitledBorder.LEFT, TitledBorder.TOP, new Font(Font.SANS_SERIF, Font.PLAIN, 11),
                new Color(120, 130, 145)));
        card.add(logScroll, BorderLayout.SOUTH);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.weighty = 1;
        c.anchor = GridBagConstraints.CENTER;
        center.add(card, c);
        wrapper.add(center, BorderLayout.CENTER);
        return wrapper;
    }

    private static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(new Color(70, 80, 95));
        return l;
    }

    private void openRegister() {
        RegisterDialog dlg = new RegisterDialog(this, settings);
        dlg.setVisible(true);
        if (dlg.isRegistered()) {
            userIdField.setText(dlg.registeredUserId());
            loginHintLabel.setText("注册成功，请登录");
            appendLoginLog("注册成功: " + dlg.registeredUserId());
        }
    }

    // —— 主界面 ——

    private JPanel buildMainShell() {
        JPanel shell = new JPanel(new BorderLayout(0, 0));
        shell.setBackground(PAGE_BG);
        shell.add(buildMainHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 0));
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
                BorderFactory.createMatteBorder(0, 0, 1, 0, PANEL_LINE),
                new EmptyBorder(10, 16, 10, 16)));
        JLabel title = new JLabel("图书馆管理系统");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        title.setForeground(new Color(40, 50, 70));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(title);
        left.add(roleLabel);
        roleLabel.setForeground(ACCENT.darker());
        roleLabel.setFont(UI_FONT.deriveFont(Font.BOLD));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(statusBar);
        JButton logout = new JButton("退出登录");
        stylePrimary(logout);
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
                BorderFactory.createLineBorder(PANEL_LINE),
                new EmptyBorder(8, 6, 8, 6)));
        navPanel.setPreferredSize(new Dimension(168, 0));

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
                JOptionPane.showMessageDialog(this, "当前角色无权访问「" + text + "」", "权限不足",
                        JOptionPane.WARNING_MESSAGE);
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
            activeNav.setFont(UI_FONT);
        }
        activeNav = btn;
        btn.setBackground(ACCENT_SOFT);
        btn.setFont(UI_FONT.deriveFont(Font.BOLD));
        moduleTitleLabel.setText(title);
        moduleCards.show(modulePanel, module);
    }

    private JPanel buildModuleContentShell() {
        JPanel shell = new JPanel(new BorderLayout(8, 8));
        shell.setOpaque(false);
        moduleTitleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        moduleTitleLabel.setBorder(new EmptyBorder(4, 8, 0, 8));
        shell.add(moduleTitleLabel, BorderLayout.NORTH);
        modulePanel.setOpaque(true);
        modulePanel.setBackground(Color.WHITE);
        modulePanel.setBorder(BorderFactory.createLineBorder(PANEL_LINE));
        shell.add(modulePanel, BorderLayout.CENTER);
        return shell;
    }

    private void buildModulePanels() {
        modulePanel.add(buildHomeModule(), MOD_HOME);
        modulePanel.add(buildQueryModule(), MOD_QUERY);
        modulePanel.add(buildSimpleActionModule("借阅申请", "选择图书 ID 后提交借阅（action=3）",
                ActionCodes.BORROW_APPLY, ""), MOD_BORROW);
        modulePanel.add(buildSimpleActionModule("预约图书", "预约所选图书（action=4）",
                ActionCodes.RESERVE, ""), MOD_RESERVE);
        modulePanel.add(buildSimpleActionModule("续借", "对当前在借图书续借 7 天（action=5）",
                ActionCodes.RENEW, ""), MOD_RENEW);
        modulePanel.add(buildStaffModule(), MOD_STAFF);
        modulePanel.add(buildAdminModule(), MOD_ADMIN);
        modulePanel.add(buildKerberosModule(), MOD_KERBEROS);
    }

    private JPanel buildHomeModule() {
        JPanel p = new JPanel(new BorderLayout(12, 12));
        p.setBorder(new EmptyBorder(16, 20, 16, 20));
        p.setBackground(Color.WHITE);

        JTextArea intro = new JTextArea();
        intro.setEditable(false);
        intro.setLineWrap(true);
        intro.setWrapStyleWord(true);
        intro.setFont(UI_FONT);
        intro.setBackground(new Color(250, 251, 255));
        intro.setText("""
                欢迎使用智慧图书馆管理系统（Kerberos 安全架构）

                · 统一身份认证：登录时完成 AS，在「Kerberos 协议」模块获取 TGT/ST
                · 分级资源：公开 / 内部 / 涉密图书按 userLevel 控制
                · 读者服务：查询、电子资源、借阅、预约、续借
                · 馆员服务：借还审核、上下架、违规登记
                · 管理员：用户权限、安全审计、票据策略

                建议流程：登录 → Kerberos 模块执行 TGS → 各业务模块发起 AP 请求
                """);
        p.add(intro, BorderLayout.NORTH);

        JPanel quick = new JPanel(new GridLayout(2, 3, 12, 12));
        quick.setOpaque(false);
        quick.setBorder(new EmptyBorder(16, 0, 0, 0));
        quick.add(quickBtn("图书查询", MOD_QUERY));
        quick.add(quickBtn("借阅申请", MOD_BORROW));
        quick.add(quickBtn("预约", MOD_RESERVE));
        quick.add(quickBtn("Kerberos / TGS", MOD_KERBEROS));
        quick.add(quickBtn("馆员工作台", MOD_STAFF));
        quick.add(quickBtn("系统管理", MOD_ADMIN));
        p.add(quick, BorderLayout.CENTER);
        return p;
    }

    private JButton quickBtn(String text, String module) {
        JButton b = new JButton(text);
        stylePrimary(b);
        b.addActionListener(e -> {
            JButton nav = navButtons.get(module);
            if (nav != null) {
                nav.doClick();
            }
        });
        return b;
    }

    private JPanel buildQueryModule() {
        return buildBusinessFormPanel(
                "查询与电子资源",
                "支持 action=1 查询、action=2 电子资源下载（需先有 ST）",
                true);
    }

    private JPanel buildStaffModule() {
        JPanel p = buildSimpleActionModule("借还审核", "审核待处理借阅；可在关键字填 return 登记归还（action=6）",
                ActionCodes.RETURN_AUDIT, "return");
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Color.WHITE);
        wrap.add(p, BorderLayout.NORTH);
        JPanel shelf = buildSimpleActionModule("上下架", "关键字填 off 下架，否则上架（action=7）",
                ActionCodes.SHELF_MANAGE, "off");
        wrap.add(shelf, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel buildAdminModule() {
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(16, 20, 16, 20));
        adminHintField.setToolTipText("冻结: freeze:学号  解冻: unfreeze:学号");
        p.add(buildSimpleActionModule("用户管理", "留空列出用户；freeze:账号 / unfreeze:账号（action=8）",
                ActionCodes.USER_ADMIN, ""), BorderLayout.NORTH);
        p.add(buildSimpleActionModule("安全日志", "查看审计日志（action=9）",
                ActionCodes.AUDIT_LOG, ""), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildSimpleActionModule(String title, String desc, int action, String defaultKeyword) {
        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(12, 16, 12, 16));
        JLabel d = new JLabel("<html>" + desc + "</html>");
        d.setForeground(new Color(90, 100, 115));
        p.add(d, BorderLayout.NORTH);
        p.add(buildResourceForm(action, defaultKeyword, false), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildBusinessFormPanel(String desc, String sub, boolean withDownload) {
        JPanel p = new JPanel(new BorderLayout(10, 10));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(16, 20, 16, 20));
        JLabel l = new JLabel("<html><b>" + desc + "</b><br/>" + sub + "</html>");
        l.setForeground(new Color(70, 80, 95));
        p.add(l, BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);
        JButton q = new JButton("查询 (action=1)");
        stylePrimary(q);
        q.addActionListener(e -> runBusinessAp(ActionCodes.QUERY));
        actions.add(q);
        if (withDownload) {
            JButton dl = new JButton("电子资源 (action=2)");
            dl.addActionListener(e -> runBusinessAp(ActionCodes.DOWNLOAD));
            actions.add(dl);
        }
        p.add(buildResourceForm(ActionCodes.QUERY, "", true), BorderLayout.CENTER);
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    private JPanel buildResourceForm(int fixedAction, String defaultKeyword, boolean showActionCombo) {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridx = 0;
        g.gridy = 0;
        form.add(label("图书/资源 ID"), g);
        g.gridx = 1;
        g.weightx = 1;
        form.add(resourceIdBox, g);
        g.gridx = 0;
        g.gridy = 1;
        g.weightx = 0;
        form.add(label("关键字"), g);
        g.gridx = 1;
        keywordField.setText(defaultKeyword);
        form.add(keywordField, g);
        g.gridx = 0;
        g.gridy = 2;
        form.add(label("等级筛选"), g);
        g.gridx = 1;
        form.add(levelFilterBox, g);
        if (fixedAction == ActionCodes.USER_ADMIN) {
            g.gridx = 0;
            g.gridy = 3;
            form.add(label("管理指令"), g);
            g.gridx = 1;
            form.add(adminHintField, g);
        }
        g.gridx = 0;
        g.gridy = 4;
        g.gridwidth = 2;
        JButton run = new JButton("提交 AP 请求");
        stylePrimary(run);
        int action = fixedAction;
        run.addActionListener(e -> runBusinessAp(action));
        form.add(run, g);
        return form;
    }

    private JPanel buildKerberosModule() {
        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(10, 12, 10, 12));

        JPanel top = new JPanel(new BorderLayout(8, 8));
        top.setOpaque(false);
        JPanel steps = new JPanel(new BorderLayout());
        steps.setBorder(sectionBorder("协议六步"));
        stepList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        steps.add(new JScrollPane(stepList), BorderLayout.CENTER);
        top.add(steps, BorderLayout.NORTH);

        JPanel manual = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        manual.setOpaque(false);
        manual.add(new JLabel("手动执行："));
        JButton asBtn = new JButton("AS");
        asBtn.addActionListener(e -> runAsReq());
        JButton tgsBtn = new JButton("TGS");
        stylePrimary(tgsBtn);
        tgsBtn.addActionListener(e -> runTgsReq());
        JButton apBtn = new JButton("AP");
        apBtn.addActionListener(e -> runApReq(ActionCodes.QUERY));
        manual.add(asBtn);
        manual.add(tgsBtn);
        manual.add(apBtn);
        top.add(manual, BorderLayout.SOUTH);
        p.add(top, BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        split.setResizeWeight(0.45);

        JPanel left = new JPanel(new BorderLayout(6, 6));
        left.setOpaque(false);
        ticketTable.setRowHeight(24);
        left.add(new JScrollPane(ticketTable), BorderLayout.NORTH);
        styleMonoArea(cipherTextArea, 8);
        cipherTextArea.setBorder(BorderFactory.createTitledBorder("协议密文 (Base64)"));
        left.add(new JScrollPane(cipherTextArea), BorderLayout.CENTER);
        split.setLeftComponent(left);

        JPanel right = new JPanel(new BorderLayout(6, 6));
        right.setOpaque(false);
        styleMonoArea(resultArea, 10);
        resultArea.setBorder(BorderFactory.createTitledBorder("AP 响应摘要"));
        right.add(new JScrollPane(resultArea), BorderLayout.NORTH);
        styleMonoArea(kerberosLogArea, 12);
        kerberosLogArea.setBorder(BorderFactory.createTitledBorder("联调日志"));
        right.add(new JScrollPane(kerberosLogArea), BorderLayout.CENTER);
        split.setRightComponent(right);

        p.add(split, BorderLayout.CENTER);
        return p;
    }

    // —— 业务逻辑 ——

    private void handleLogin() {
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        if (userId.isEmpty() || pwd.isEmpty()) {
            loginHintLabel.setText("账号与口令不能为空");
            return;
        }
        loginHintLabel.setText("正在连接 KDC…");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd);
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        loginHintLabel.setText("登录失败：" + kerberos.describeAsRepFailure());
                        return;
                    }
                    hasTgt = true;
                    setStepStatus(0, "成功");
                    setStepStatus(1, "成功");
                    refreshTicketPanel();
                    applyRoleUi(userLevelFromAccount(userId));
                    statusBar.setText("已登录 · " + userId);
                    appendKerberosLog("AS 登录成功，已获取 TGT。");
                    rootCards.show(rootPanel, "MAIN");
                    JButton home = navButtons.get(MOD_HOME);
                    if (home != null) {
                        selectNav(home, MOD_HOME, "首页");
                    }
                    loginHintLabel.setText("使用 Kerberos AS 完成身份认证");
                } catch (Exception ex) {
                    loginHintLabel.setText("登录异常：" + ex.getMessage());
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
        roleLabel.setText("角色: —");
        kerberos.clearSessionState();
        initStepPanel();
        refreshTicketPanel();
        resultArea.setText("");
        cipherTextArea.setText("");
        kerberosLogArea.setText("");
        loginLogArea.setText("登录日志（仅显示最近几条）\n");
        statusBar.setText("未登录");
    }

    private void runBusinessAp(int action) {
        if (!ensureSt()) {
            return;
        }
        String kw = keywordField.getText().trim();
        if (action == ActionCodes.USER_ADMIN && !adminHintField.getText().isBlank()) {
            kw = adminHintField.getText().trim();
        }
        String rid = (String) resourceIdBox.getSelectedItem();
        if (kw.isEmpty() && rid != null) {
            kw = rid;
        }
        final String keyword = kw;
        final int act = action;
        appendKerberosLog("业务 AP action=" + act + " keyword=" + keyword);
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                return onApReq(keyword, parseLevelFilter(), act);
            }

            @Override
            protected void done() {
                try {
                    ApResult r = get();
                    resultArea.setText(r.payload != null ? r.payload : "");
                    if (r.success) {
                        setStepStatus(4, "成功");
                        setStepStatus(5, "成功");
                    }
                    refreshCipherTextPanel();
                } catch (Exception e) {
                    resultArea.setText("错误: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void runApReq(int action) {
        runBusinessAp(action);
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
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        if (userId.isEmpty() || pwd.isEmpty()) {
            appendKerberosLog("AS 失败：账号或口令为空");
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
                        setStepStatus(0, "成功");
                        setStepStatus(1, "成功");
                        appendKerberosLog("AS 成功");
                    } else {
                        setStepStatus(0, "失败");
                        setStepStatus(1, "失败");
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
                        setStepStatus(2, "成功");
                        setStepStatus(3, "成功");
                        appendKerberosLog("TGS 成功，已获取 ST");
                    } else {
                        setStepStatus(2, "失败");
                        setStepStatus(3, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("TGS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void initStepPanel() {
        stepModel.clear();
        stepModel.addElement("1) C -> AS : AS_REQ                [待执行]");
        stepModel.addElement("2) AS -> C : AS_REP                [待执行]");
        stepModel.addElement("3) C -> TGS: TGS_REQ               [待执行]");
        stepModel.addElement("4) TGS -> C: TGS_REP               [待执行]");
        stepModel.addElement("5) C -> V  : AP_REQ                [待执行]");
        stepModel.addElement("6) V -> C  : AP_REP                [待执行]");
    }

    private void setStepStatus(int idx, String status) {
        String line = stepModel.get(idx);
        int bracketIdx = line.indexOf('[');
        if (bracketIdx >= 0) {
            line = line.substring(0, bracketIdx);
        }
        stepModel.set(idx, line + "[" + status + "]");
    }

    private void refreshTicketPanel() {
        ticketModel.setRowCount(0);
        long te = kerberos.tgtExpireAtMillis();
        long se = kerberos.stExpireAtMillis();
        ticketModel.addRow(new Object[]{"TGT", hasTgt ? "有效" : "无",
                hasTgt && te > 0 ? formatTime(te) : "-"});
        ticketModel.addRow(new Object[]{"ST", hasSt ? "有效" : "无",
                hasSt && se > 0 ? formatTime(se) : "-"});
        refreshCipherTextPanel();
    }

    private String formatTime(long epoch) {
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(epoch),
                java.time.ZoneId.systemDefault()).format(TIME_FMT);
    }

    private void refreshCipherTextPanel() {
        cipherTextArea.setText(kerberos.formatCipherTextSummary());
        cipherTextArea.setCaretPosition(0);
    }

    private void appendKerberosLog(String message) {
        SwingUtilities.invokeLater(() -> {
            String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message;
            kerberosLogArea.append(line + System.lineSeparator());
            if (kerberosLogArea.getDocument().getLength() > 12000) {
                kerberosLogArea.setText(kerberosLogArea.getText().substring(
                        kerberosLogArea.getText().length() - 8000));
            }
            kerberosLogArea.setCaretPosition(kerberosLogArea.getDocument().getLength());
            appendLoginLog(message);
        });
    }

    private void appendLoginLog(String message) {
        String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message + "\n";
        loginLogArea.append(line);
        if (loginLogArea.getLineCount() > 6) {
            loginLogArea.setText(loginLogArea.getText().substring(
                    Math.max(0, loginLogArea.getText().length() - 500)));
        }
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
        if (kerberos.settings().mockEnabled()) {
            return new ApResult(true, "（mock 模式）未发送真实 AP");
        }
        try {
            KerberosClientService.ApExchangeResult r =
                    kerberos.sendApRequest(keyword, levelFilter, true, action);
            String display = r.displayText();
            if (r.success() && display.startsWith("{")) {
                display = prettyPrintJson(display);
            }
            return new ApResult(r.success(), display);
        } catch (Exception e) {
            return new ApResult(false, "访问失败：" + e.getMessage());
        }
    }

    private static String prettyPrintJson(String json) {
        try {
            return new GsonBuilder().setPrettyPrinting().create().toJson(JsonParser.parseString(json));
        } catch (Exception e) {
            return json;
        }
    }

    private Integer parseLevelFilter() {
        String selected = (String) levelFilterBox.getSelectedItem();
        if (selected == null || "全部等级".equals(selected)) {
            return null;
        }
        return switch (selected) {
            case "Level 1" -> 1;
            case "Level 2" -> 2;
            case "Level 3" -> 3;
            default -> null;
        };
    }

    private static int userLevelFromAccount(String userId) {
        if (userId == null) {
            return 1;
        }
        if (userId.startsWith("ADMIN")) {
            return 3;
        }
        if ("20260002".equals(userId)) {
            return 2;
        }
        return 1;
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

    private record ApResult(boolean success, String payload) {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatLightLaf.setup();
                UIManager.put("defaultFont", new FontUIResource(UI_FONT));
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
