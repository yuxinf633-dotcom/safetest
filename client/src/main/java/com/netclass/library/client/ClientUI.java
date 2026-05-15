package com.netclass.library.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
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
    private final JTextArea logArea = new JTextArea();
    /** 登录页可见，与 {@link #logArea} 同步写入，便于登录失败时排错 */
    private final JTextArea loginLogArea = new JTextArea();
    private final JLabel statusBar = new JLabel("未登录");
    private final JTextField keywordField = new JTextField();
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
        setSize(1180, 760);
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

    private JPanel buildLoginPage() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 12));
        wrapper.setBorder(new EmptyBorder(20, 20, 20, 20));

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("登录页面"));
        panel.setPreferredSize(new Dimension(620, 280));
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
        loginHintLabel.setForeground(new Color(70, 70, 70));
        panel.add(loginHintLabel, gbc);

        JPanel logWrap = new JPanel(new BorderLayout());
        logWrap.setBorder(BorderFactory.createTitledBorder("联调日志（登录失败时在此查看）"));
        loginLogArea.setRows(12);
        loginLogArea.setColumns(80);
        loginLogArea.setEditable(false);
        loginLogArea.setLineWrap(true);
        loginLogArea.setWrapStyleWord(true);
        loginLogArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logWrap.add(new JScrollPane(loginLogArea), BorderLayout.CENTER);

        wrapper.add(panel, BorderLayout.NORTH);
        wrapper.add(logWrap, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel buildMainPage() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(new EmptyBorder(10, 10, 10, 10));
        panel.add(buildTopBar(), BorderLayout.NORTH);
        panel.add(buildCenterPanel(), BorderLayout.CENTER);
        panel.add(buildBottomPanel(), BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildTopBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder("图书馆系统"));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT));
        left.add(new JLabel("当前模式："));
        left.add(networkModeBox);
        left.add(Box.createHorizontalStrut(8));
        left.add(statusBar);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton reloginBtn = new JButton("退出到登录页");
        reloginBtn.addActionListener(e -> logoutToLogin());
        JButton resetBtn = new JButton("重置状态");
        resetBtn.addActionListener(e -> resetState());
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

        JPanel stepPanel = new JPanel(new BorderLayout());
        stepPanel.setBorder(BorderFactory.createTitledBorder("六步流程状态"));
        stepList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        stepPanel.add(new JScrollPane(stepList), BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        actionPanel.setBorder(BorderFactory.createTitledBorder("流程操作"));

        JButton asBtn = new JButton("执行 AS 请求");
        asBtn.addActionListener(e -> runAsReq());
        JButton tgsBtn = new JButton("执行 TGS 请求");
        tgsBtn.addActionListener(e -> runTgsReq());
        JButton apBtn = new JButton("执行 AP 请求");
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
        panel.add(buildSearchPanel(), BorderLayout.NORTH);

        JPanel ticketPanel = new JPanel(new BorderLayout());
        ticketPanel.setBorder(BorderFactory.createTitledBorder("票据池"));
        ticketTable.setRowHeight(24);
        ticketPanel.add(new JScrollPane(ticketTable), BorderLayout.CENTER);

        JPanel resultPanel = new JPanel(new BorderLayout());
        resultPanel.setBorder(BorderFactory.createTitledBorder("资源访问结果"));
        resultArea.setLineWrap(true);
        resultArea.setWrapStyleWord(true);
        resultArea.setEditable(false);
        resultPanel.add(new JScrollPane(resultArea), BorderLayout.CENTER);

        JSplitPane vertical = new JSplitPane(JSplitPane.VERTICAL_SPLIT, ticketPanel, resultPanel);
        vertical.setResizeWeight(0.45);

        panel.add(vertical, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildSearchPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("图书检索条件"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 6, 4, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;
        panel.add(new JLabel("关键字"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.65;
        panel.add(keywordField, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0;
        panel.add(new JLabel("等级"), gbc);

        gbc.gridx = 3;
        gbc.weightx = 0.2;
        panel.add(levelFilterBox, gbc);

        JButton queryBtn = new JButton("查询资源");
        queryBtn.addActionListener(e -> runApReq());
        gbc.gridx = 4;
        gbc.weightx = 0;
        panel.add(queryBtn, gbc);

        return panel;
    }

    private JPanel buildBottomPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder("联调日志"));
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        panel.add(new JScrollPane(logArea), BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(0, 220));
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
        initStepPanel();
        refreshTicketPanel();
        resultArea.setText("");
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

        String keyword = keywordField.getText().trim();
        Integer levelFilter = parseLevelFilter();
        appendLog("发送 AP_REQ，开始访问图书资源。关键字=" + (keyword.isEmpty() ? "无" : keyword)
                + "，等级筛选=" + levelFilterBox.getSelectedItem());
        boolean internal = isInternalNetwork();
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                return onApReq(keyword, levelFilter, internal);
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
                    } else {
                        setStepStatus(4, "失败");
                        setStepStatus(5, "失败");
                        resultArea.setText(result.payload != null ? result.payload : "访问失败：ERR_PERMISSION_DENIED");
                        appendLog("AP_REP 失败。");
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

    private ApResult onApReq(String keyword, Integer levelFilter, boolean internalNetwork) {
        if (kerberos.settings().mockEnabled()) {
            return buildDemoApResult(keyword, levelFilter);
        }
        try {
            KerberosClientService.ApExchangeResult r =
                    kerberos.sendApRequest(keyword, levelFilter, internalNetwork);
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
            ClientUI ui = new ClientUI();
            ui.setVisible(true);
        });
    }
}
