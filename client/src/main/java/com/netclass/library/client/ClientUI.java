package com.netclass.library.client;

import com.formdev.flatlaf.FlatLightLaf;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;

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
import java.util.List;

/**
 * Kerberos 图书馆系统客户端 UI（Java Swing）
 * 两阶段界面：
 * 1) 登录页（先验证）
 * 2) 图书馆系统主页面（通过后进入）
 */
public class ClientUI extends JFrame {

    private static final Color ACCENT = new Color(41, 98, 255);
    private static final Color PAGE_BG = new Color(245, 247, 252);
    private static final Color PANEL_LINE = new Color(210, 218, 232);
    private static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    private static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);

    private final JTextField userIdField = new JTextField("20260001");
    private final JPasswordField passwordField = new JPasswordField("123456");
    private final JComboBox<String> networkModeBox = new JComboBox<>(new String[]{"内网", "外网"});
    private final JLabel loginHintLabel = new JLabel("请输入账号口令并登录");

    private final DefaultListModel<String> stepModel = new DefaultListModel<>();
    private final JList<String> stepList = new JList<>(stepModel);

    private final DefaultTableModel ticketModel = new DefaultTableModel(
            new Object[]{"票据类型", "状态", "过期时间"}, 0
    );
    private final JTable ticketTable = new JTable(ticketModel);

    private final JTextArea resultArea = new JTextArea();
    /** 老师要求：展示协议中的 Base64 密文（DES 线格式） */
    private final JTextArea cipherTextArea = new JTextArea();
    private final JTextArea logArea = new JTextArea();
    /** 登录页可见，与 {@link #logArea} 同步写入，便于登录失败时排错 */
    private final JTextArea loginLogArea = new JTextArea();
    private final JLabel statusBar = new JLabel("未登录");
    private final JComboBox<String> resourceIdBox = new JComboBox<>(new String[]{"1001", "2001", "3001"});
    private final JTextField keywordField = new JTextField();
    private final JComboBox<String> actionBox = new JComboBox<>(new String[]{"查询 (action=1)", "下载 (action=2)"});
    private final JComboBox<String> levelFilterBox = new JComboBox<>(new String[]{"全部等级", "Level 1", "Level 2", "Level 3"});

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel rootPanel = new JPanel(cardLayout);

    private final KerberosClientService kerberos;

    private boolean hasTgt = false;
    private boolean hasSt = false;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final List<Book> demoBooks = List.of(
            new Book("B001", "计算机网络（第8版）", 1),
            new Book("B002", "应用密码学导论", 2),
            new Book("B003", "分布式系统概念与设计", 2),
            new Book("B004", "高级网络攻防实验手册", 3),
            new Book("B005", "现代密码协议分析", 3)
    );

    public ClientUI() {
        setTitle("Kerberos 图书馆系统 - 客户端");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1200, 780);
        setMinimumSize(new Dimension(960, 620));
        setLocationRelativeTo(null);
        setContentPane(rootPanel);

        rootPanel.add(buildLoginPage(), "LOGIN");
        rootPanel.add(buildMainPage(), "MAIN");

        ClientSettings settings;
        try {
            settings = ClientSettings.load();
        } catch (IOException e) {
            throw new RuntimeException("无法加载 application.properties", e);
        }
        kerberos = new KerberosClientService(settings, this::appendLog);

        initStepPanel();
        refreshTicketPanel();
        cardLayout.show(rootPanel, "LOGIN");
    }

    private static Border sectionBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                title,
                TitledBorder.LEADING,
                TitledBorder.TOP,
                TITLE_FONT,
                new Color(55, 65, 85));
        return BorderFactory.createCompoundBorder(tb, new EmptyBorder(10, 12, 12, 12));
    }

    private static void stylePrimary(JButton b) {
        b.putClientProperty("JButton.buttonType", "default");
    }

    private static void styleTextArea(JTextArea ta, int rows) {
        ta.setRows(rows);
        ta.setMargin(new Insets(8, 10, 8, 10));
        ta.setBackground(new Color(252, 253, 255));
    }

    private JPanel buildLoginPage() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 0));
        wrapper.setBackground(PAGE_BG);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ACCENT);
        header.setBorder(new EmptyBorder(20, 24, 20, 24));
        JLabel headTitle = new JLabel("Kerberos 图书馆系统");
        headTitle.setForeground(Color.WHITE);
        headTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        JLabel headSub = new JLabel("网络身份认证 · 客户端登录");
        headSub.setForeground(new Color(220, 230, 255));
        headSub.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        JPanel headTexts = new JPanel(new GridLayout(2, 1, 4, 0));
        headTexts.setOpaque(false);
        headTexts.add(headTitle);
        headTexts.add(headSub);
        header.add(headTexts, BorderLayout.WEST);
        wrapper.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 14));
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(16, 24, 24, 24));

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(true);
        panel.setBackground(Color.WHITE);
        panel.setBorder(sectionBorder("登录信息"));
        panel.setPreferredSize(new Dimension(640, 200));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0;
        gbc.gridy = 0;
        panel.add(new JLabel("用户ID"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.3;
        panel.add(userIdField, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0;
        panel.add(new JLabel("口令"), gbc);

        gbc.gridx = 3;
        gbc.weightx = 0.3;
        panel.add(passwordField, gbc);

        gbc.gridx = 4;
        gbc.weightx = 0;
        panel.add(new JLabel("网络模式"), gbc);

        gbc.gridx = 5;
        gbc.weightx = 0.2;
        panel.add(networkModeBox, gbc);

        JButton loginBtn = new JButton("登录验证");
        stylePrimary(loginBtn);
        loginBtn.addActionListener(e -> handleLogin());

        JButton clearBtn = new JButton("清空");
        clearBtn.addActionListener(e -> {
            userIdField.setText("");
            passwordField.setText("");
            loginHintLabel.setText("请输入账号口令并登录");
        });

        gbc.gridx = 6;
        gbc.weightx = 0;
        panel.add(loginBtn, gbc);

        gbc.gridx = 7;
        panel.add(clearBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.gridwidth = 8;
        loginHintLabel.setForeground(new Color(90, 98, 112));
        panel.add(loginHintLabel, gbc);

        JPanel logWrap = new JPanel(new BorderLayout());
        logWrap.setOpaque(true);
        logWrap.setBackground(Color.WHITE);
        logWrap.setBorder(sectionBorder("联调日志（登录失败时在此查看）"));
        styleTextArea(loginLogArea, 12);
        loginLogArea.setColumns(80);
        loginLogArea.setEditable(false);
        loginLogArea.setLineWrap(true);
        loginLogArea.setWrapStyleWord(true);
        loginLogArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane loginScroll = new JScrollPane(loginLogArea);
        loginScroll.getViewport().setBackground(loginLogArea.getBackground());
        logWrap.add(loginScroll, BorderLayout.CENTER);

        center.add(panel, BorderLayout.NORTH);
        center.add(logWrap, BorderLayout.CENTER);
        wrapper.add(center, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel buildMainPage() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBackground(PAGE_BG);
        panel.setBorder(new EmptyBorder(12, 14, 12, 14));
        panel.add(buildTopBar(), BorderLayout.NORTH);
        panel.add(buildCenterPanel(), BorderLayout.CENTER);
        panel.add(buildBottomPanel(), BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildTopBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(true);
        panel.setBackground(Color.WHITE);
        panel.setBorder(sectionBorder("图书馆工作台"));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        left.setOpaque(false);
        left.add(new JLabel("当前模式"));
        left.add(networkModeBox);
        left.add(Box.createHorizontalStrut(4));
        JLabel st = new JLabel("·");
        st.setForeground(new Color(160, 170, 185));
        left.add(st);
        left.add(statusBar);
        statusBar.setForeground(new Color(55, 65, 85));
        statusBar.setFont(UI_FONT.deriveFont(Font.BOLD));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        right.setOpaque(false);
        JButton resetBtn = new JButton("重置状态");
        resetBtn.addActionListener(e -> resetState());
        JButton reloginBtn = new JButton("退出到登录页");
        stylePrimary(reloginBtn);
        reloginBtn.addActionListener(e -> logoutToLogin());
        right.add(resetBtn);
        right.add(reloginBtn);

        panel.add(left, BorderLayout.WEST);
        panel.add(right, BorderLayout.EAST);
        return panel;
    }

    private JSplitPane buildCenterPanel() {
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        splitPane.setResizeWeight(0.52);
        splitPane.setLeftComponent(buildLeftPanel());
        splitPane.setRightComponent(buildRightPanel());
        return splitPane;
    }

    private JPanel buildLeftPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setOpaque(true);
        panel.setBackground(Color.WHITE);
        panel.setBorder(sectionBorder("Kerberos 流程"));

        JPanel stepPanel = new JPanel(new BorderLayout());
        stepPanel.setOpaque(false);
        stepPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, PANEL_LINE),
                new EmptyBorder(0, 0, 10, 0)));
        stepList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        stepList.setFixedCellHeight(26);
        JScrollPane stepScroll = new JScrollPane(stepList);
        stepScroll.getViewport().setBackground(new Color(252, 253, 255));
        stepPanel.add(stepScroll, BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        actionPanel.setOpaque(false);
        JLabel actLab = new JLabel("手动执行：");
        actLab.setForeground(new Color(100, 110, 125));
        actionPanel.add(actLab);

        JButton asBtn = new JButton("AS 请求");
        asBtn.addActionListener(e -> runAsReq());
        JButton tgsBtn = new JButton("TGS 请求");
        tgsBtn.addActionListener(e -> runTgsReq());
        JButton apBtn = new JButton("AP 请求");
        stylePrimary(apBtn);
        apBtn.addActionListener(e -> runApReq());

        actionPanel.add(asBtn);
        actionPanel.add(tgsBtn);
        actionPanel.add(apBtn);

        panel.add(stepPanel, BorderLayout.CENTER);
        panel.add(actionPanel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildRightPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setOpaque(true);
        panel.setBackground(Color.WHITE);
        panel.setBorder(sectionBorder("资源与密文"));
        panel.add(buildSearchPanel(), BorderLayout.NORTH);

        JPanel ticketPanel = new JPanel(new BorderLayout());
        ticketPanel.setOpaque(false);
        ticketPanel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                "票据池",
                TitledBorder.LEADING,
                TitledBorder.TOP,
                TITLE_FONT,
                new Color(55, 65, 85)));
        ticketTable.setRowHeight(26);
        ticketTable.setShowGrid(true);
        ticketTable.setGridColor(new Color(230, 235, 245));
        ticketTable.setIntercellSpacing(new Dimension(10, 4));
        ticketTable.setFillsViewportHeight(true);
        JScrollPane ticketScroll = new JScrollPane(ticketTable);
        ticketScroll.getViewport().setBackground(Color.WHITE);
        ticketPanel.add(ticketScroll, BorderLayout.CENTER);

        JPanel cipherPanel = new JPanel(new BorderLayout());
        cipherPanel.setOpaque(false);
        cipherPanel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                "协议密文（DES / Base64）",
                TitledBorder.LEADING,
                TitledBorder.TOP,
                TITLE_FONT,
                new Color(55, 65, 85)));
        cipherTextArea.setEditable(false);
        cipherTextArea.setLineWrap(true);
        cipherTextArea.setWrapStyleWord(true);
        cipherTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        styleTextArea(cipherTextArea, 10);
        JScrollPane cipherScroll = new JScrollPane(cipherTextArea);
        cipherScroll.getViewport().setBackground(cipherTextArea.getBackground());
        cipherPanel.add(cipherScroll, BorderLayout.CENTER);

        JPanel resultPanel = new JPanel(new BorderLayout());
        resultPanel.setOpaque(false);
        resultPanel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                "资源访问结果",
                TitledBorder.LEADING,
                TitledBorder.TOP,
                TITLE_FONT,
                new Color(55, 65, 85)));
        resultArea.setLineWrap(true);
        resultArea.setWrapStyleWord(true);
        resultArea.setEditable(false);
        styleTextArea(resultArea, 6);
        JScrollPane resultScroll = new JScrollPane(resultArea);
        resultScroll.getViewport().setBackground(resultArea.getBackground());
        resultPanel.add(resultScroll, BorderLayout.CENTER);

        JSplitPane ticketAndCipher = new JSplitPane(JSplitPane.VERTICAL_SPLIT, ticketPanel, cipherPanel);
        ticketAndCipher.setResizeWeight(0.28);

        JSplitPane vertical = new JSplitPane(JSplitPane.VERTICAL_SPLIT, ticketAndCipher, resultPanel);
        vertical.setResizeWeight(0.58);

        panel.add(vertical, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildSearchPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, PANEL_LINE),
                new EmptyBorder(0, 0, 12, 0)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 6, 4, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;
        panel.add(new JLabel("资源ID"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.12;
        panel.add(resourceIdBox, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0;
        panel.add(new JLabel("关键字"), gbc);

        gbc.gridx = 3;
        gbc.weightx = 0.35;
        panel.add(keywordField, gbc);

        gbc.gridx = 4;
        gbc.weightx = 0;
        panel.add(new JLabel("操作"), gbc);

        gbc.gridx = 5;
        gbc.weightx = 0.18;
        panel.add(actionBox, gbc);

        gbc.gridx = 6;
        gbc.weightx = 0;
        panel.add(new JLabel("等级"), gbc);

        gbc.gridx = 7;
        gbc.weightx = 0.12;
        panel.add(levelFilterBox, gbc);

        JButton queryBtn = new JButton("访问资源");
        stylePrimary(queryBtn);
        queryBtn.addActionListener(e -> runApReq());
        gbc.gridx = 8;
        gbc.weightx = 0;
        panel.add(queryBtn, gbc);

        return panel;
    }

    private JPanel buildBottomPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(true);
        panel.setBackground(Color.WHITE);
        panel.setBorder(sectionBorder("联调日志"));
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        styleTextArea(logArea, 8);
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.getViewport().setBackground(logArea.getBackground());
        panel.add(logScroll, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(0, 200));
        return panel;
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

    private void handleLogin() {
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        if (userId.isEmpty() || pwd.isEmpty()) {
            loginHintLabel.setText("登录失败：用户ID或口令不能为空。");
            return;
        }

        loginHintLabel.setText("正在连接 KDC（可能需要数次重试），请稍候…");
        boolean internal = isInternalNetwork();
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd, internal);
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (!ok) {
                        loginHintLabel.setText("登录失败：" + kerberos.describeAsRepFailure());
                        return;
                    }
                    hasTgt = true;
                    setStepStatus(0, "成功");
                    setStepStatus(1, "成功");
                    refreshTicketPanel();
                    appendLog("登录成功，AS_REP 通过校验，已获取 Kc_tgs/TGT。");
                    statusBar.setText("已登录：用户 " + userId);
                    cardLayout.show(rootPanel, "MAIN");
                    loginHintLabel.setText("请输入账号口令并登录");
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    loginHintLabel.setText("登录异常：" + c.getMessage());
                    appendLog("登录异常: " + c.getMessage());
                }
            }
        }.execute();
    }

    private void resetState() {
        hasTgt = false;
        hasSt = false;
        kerberos.clearSessionState();
        initStepPanel();
        refreshTicketPanel();
        resultArea.setText("");
        cipherTextArea.setText("");
        logArea.setText("");
        loginLogArea.setText("");
        statusBar.setText("未登录");
        appendLog("系统状态已重置。");
    }

    private void logoutToLogin() {
        resetState();
        loginHintLabel.setText("请输入账号口令并登录");
        cardLayout.show(rootPanel, "LOGIN");
    }

    private void runAsReq() {
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        if (userId.isEmpty() || pwd.isEmpty()) {
            appendLog("AS流程失败：用户ID或口令为空。");
            return;
        }

        appendLog("发送 AS_REQ，用户ID=" + userId + "，模式=" + networkModeBox.getSelectedItem());
        boolean internal = isInternalNetwork();
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd, internal);
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (ok) {
                        hasTgt = true;
                        setStepStatus(0, "成功");
                        setStepStatus(1, "成功");
                        appendLog("AS_REP 接收成功，已获取 Kc_tgs 和 TGT。");
                        refreshTicketPanel();
                    } else {
                        setStepStatus(0, "失败");
                        setStepStatus(1, "失败");
                        appendLog("AS_REP 校验失败。");
                    }
                } catch (Exception e) {
                    setStepStatus(0, "失败");
                    setStepStatus(1, "失败");
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    appendLog("AS 异常: " + c.getMessage());
                }
            }
        }.execute();
    }

    private void runTgsReq() {
        if (!hasTgt) {
            appendLog("TGS流程中止：尚未获取 TGT。");
            setStepStatus(2, "失败");
            setStepStatus(3, "失败");
            return;
        }

        appendLog("发送 TGS_REQ，使用 TGT 申请 ST。");
        boolean internal = isInternalNetwork();
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onTgsReq(internal);
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (ok) {
                        hasSt = true;
                        setStepStatus(2, "成功");
                        setStepStatus(3, "成功");
                        appendLog("TGS_REP 接收成功，已获取 Kc_v 和 ST。");
                        refreshTicketPanel();
                    } else {
                        setStepStatus(2, "失败");
                        setStepStatus(3, "失败");
                        appendLog("TGS_REP 处理失败。");
                    }
                } catch (Exception e) {
                    setStepStatus(2, "失败");
                    setStepStatus(3, "失败");
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    appendLog("TGS 异常: " + c.getMessage());
                }
            }
        }.execute();
    }

    private void runApReq() {
        if (!hasSt) {
            appendLog("AP流程中止：尚未获取 ST。");
            setStepStatus(4, "失败");
            setStepStatus(5, "失败");
            return;
        }

        String resourceId = (String) resourceIdBox.getSelectedItem();
        String kw = keywordField.getText().trim();
        if (kw.isEmpty() && resourceId != null) {
            kw = resourceId;
        }
        final String apKeyword = kw;
        final int apAction = parseActionCode();
        final Integer levelFilter = parseLevelFilter();
        appendLog("发送 AP_REQ，资源ID=" + resourceId + "，action=" + apAction
                + "，关键字=" + (apKeyword.isEmpty() ? "无" : apKeyword)
                + "，等级筛选=" + levelFilterBox.getSelectedItem());
        final boolean internal = isInternalNetwork();
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                return onApReq(apKeyword, levelFilter, internal, apAction);
            }

            @Override
            protected void done() {
                try {
                    ApResult result = get();
                    if (result.success) {
                        setStepStatus(4, "成功");
                        setStepStatus(5, "成功");
                        resultArea.setText(result.payload);
                        appendLog("AP_REP 成功，返回资源数据。");
                        refreshCipherTextPanel();
                    } else {
                        setStepStatus(4, "失败");
                        setStepStatus(5, "失败");
                        resultArea.setText(result.payload != null ? result.payload : "访问失败：ERR_PERMISSION_DENIED");
                        appendLog("AP_REP 失败。");
                        refreshCipherTextPanel();
                    }
                } catch (Exception e) {
                    setStepStatus(4, "失败");
                    setStepStatus(5, "失败");
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    appendLog("AP 异常: " + c.getMessage());
                }
            }
        }.execute();
    }

    private int parseActionCode() {
        String selected = (String) actionBox.getSelectedItem();
        if (selected != null && selected.contains("2")) {
            return 2;
        }
        return 1;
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
        ticketModel.addRow(new Object[]{
                "TGT", hasTgt ? "有效" : "无",
                hasTgt && te > 0 ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(te), java.time.ZoneId.systemDefault()).format(TIME_FMT)
                        : (hasTgt ? LocalDateTime.now().plusHours(1).format(TIME_FMT) : "-")
        });
        ticketModel.addRow(new Object[]{
                "ST", hasSt ? "有效" : "无",
                hasSt && se > 0 ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(se), java.time.ZoneId.systemDefault()).format(TIME_FMT)
                        : (hasSt ? LocalDateTime.now().plusMinutes(30).format(TIME_FMT) : "-")
        });
        refreshCipherTextPanel();
    }

    private void refreshCipherTextPanel() {
        cipherTextArea.setText(kerberos.formatCipherTextSummary());
        cipherTextArea.setCaretPosition(0);
    }

    private boolean isInternalNetwork() {
        return "内网".equals(networkModeBox.getSelectedItem());
    }

    /** Safe to call from worker threads; marshals to EDT. */
    private void appendLog(String message) {
        SwingUtilities.invokeLater(() -> {
            String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message;
            logArea.append(line + System.lineSeparator());
            logArea.setCaretPosition(logArea.getDocument().getLength());
            loginLogArea.append(line + System.lineSeparator());
            loginLogArea.setCaretPosition(loginLogArea.getDocument().getLength());
        });
    }

    private boolean onAsReq(String userId, String password, boolean internal) {
        try {
            return kerberos.sendAsRequest(userId, password, internal);
        } catch (Exception e) {
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
            if (e.getCause() != null && e.getCause().getMessage() != null) {
                detail += " — " + e.getCause().getMessage();
            }
            appendLog("AS 错误: " + detail);
            return false;
        }
    }

    private boolean onTgsReq(boolean internalNetwork) {
        try {
            return kerberos.sendTgsRequest(internalNetwork);
        } catch (Exception e) {
            appendLog("TGS 错误: " + e.getMessage());
            return false;
        }
    }

    private ApResult onApReq(String keyword, Integer levelFilter, boolean internalNetwork, int action) {
        if (kerberos.settings().mockEnabled()) {
            return buildDemoApResult(keyword, levelFilter);
        }
        try {
            KerberosClientService.ApExchangeResult r =
                    kerberos.sendApRequest(keyword, levelFilter, internalNetwork, action);
            String display = r.displayText();
            if (r.success()) {
                if (display.startsWith("{")) {
                    display = "AP_REP：\n" + prettyPrintJson(display);
                }
                return new ApResult(true, display);
            }
            return new ApResult(false, display);
        } catch (Exception e) {
            appendLog("AP 错误: " + e.getMessage());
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

    private ApResult buildDemoApResult(String keyword, Integer levelFilter) {
        List<Book> filtered = new ArrayList<>();
        String keywordLower = keyword == null ? "" : keyword.toLowerCase();
        for (Book book : demoBooks) {
            boolean levelMatched = (levelFilter == null) || book.level == levelFilter;
            boolean keywordMatched = keywordLower.isEmpty()
                    || book.code.toLowerCase().contains(keywordLower)
                    || book.title.toLowerCase().contains(keywordLower);
            if (levelMatched && keywordMatched) {
                filtered.add(book);
            }
        }

        StringBuilder payload = new StringBuilder("资源访问成功（本地演示）：\n");
        if (filtered.isEmpty()) {
            payload.append("未命中任何资源，请调整关键字或等级筛选。\n");
        } else {
            int idx = 1;
            for (Book book : filtered) {
                payload.append(idx++)
                        .append(") [")
                        .append(book.code)
                        .append("] ")
                        .append(book.title)
                        .append(" (Level ")
                        .append(book.level)
                        .append(")\n");
            }
        }
        return new ApResult(true, payload.toString());
    }

    private record ApResult(boolean success, String payload) {
    }

    private static class Book {
        final String code;
        final String title;
        final int level;

        Book(String code, String title, int level) {
            this.code = code;
            this.title = title;
            this.level = level;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatLightLaf.setup();
                UIManager.put("defaultFont", new FontUIResource(UI_FONT));
                UIManager.setLookAndFeel(new FlatLightLaf());
            } catch (Exception ignored) {
            }
            ClientUI ui = new ClientUI();
            ui.setVisible(true);
        });
    }
}
