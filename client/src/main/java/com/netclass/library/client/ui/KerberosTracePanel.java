/**
 * KerberosTracePanel - Kerberos协议联调面板
 * 
 * 功能：
 * 1. 展示Kerberos认证六步流程状态（AS_REQ → AS_REP → TGS_REQ → TGS_REP → AP_REQ → AP_REP）
 * 2. 显示当前票据状态（TGT/ST的过期时间）
 * 3. 提供手动执行AS/TGS/AP的调试按钮
 * 4. 记录协议交互日志
 * 5. 展示 SEND/RECV 协议报文（24 字节帧头 + Payload 预览）
 * 6. 查看密文和加解密说明（弹窗）
 * 
 * 用途：开发联调、协议学习、问题排查
 */
package com.netclass.library.client.ui;

import com.netclass.library.client.service.KerberosClientService.CipherTextSections;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.JTextComponent;
import java.awt.*;

/**
 * Kerberos 协议联调页：六步状态、票据、联调日志、线路报文、AP 结果；密文仅在「查看密文」弹窗中展示。
 */
public final class KerberosTracePanel extends JPanel {

    private static final Font TRACE_UI = UiTheme.UI_FONT.deriveFont(16f);
    private static final Font TRACE_UI_BOLD = TRACE_UI.deriveFont(Font.BOLD);
    private static final Font TRACE_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 15);
    private static final Font TRACE_STEP = new Font(Font.MONOSPACED, Font.PLAIN, 14);

    public interface Actions {
        void runAs();        // 执行AS认证
        void runTgs();       // 执行TGS请求
        void runAp();        // 执行AP请求
        void viewCipher();   // 查看密文和加解密说明
    }

     // 步骤列表
    private final DefaultListModel<String> stepModel = new DefaultListModel<>();  // 步骤数据模型
    private final JList<String> stepList = new JList<>(stepModel);                // 步骤列表组件
    
    // 票据表格
    private final DefaultTableModel ticketModel = new DefaultTableModel(
            new Object[]{"票据", "状态", "过期时间"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable ticketTable = new JTable(ticketModel);
     // 结果显示和日志区域
    private final JTextArea resultArea = new JTextArea();  // AP响应结果
    private final JTextArea logArea = new JTextArea();     // 联调日志
    private final JTextArea packetArea = new JTextArea();  // 协议报文（SEND/RECV）

    /**
     * 构造函数 - 构建Kerberos调试面板
     * @param actions 操作接口实现
     */
    public KerberosTracePanel(Actions actions) {
        super(new BorderLayout(8, 8));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(10, 12, 10, 12));
        // 添加顶部区域（步骤列表+操作按钮）
        add(buildHeader(actions), BorderLayout.NORTH);
        // 添加主体区域（票据状态+日志+结果）
        add(buildMainBody(), BorderLayout.CENTER);
        // 初始化六步状态
        initSteps();
    }

    public void initSteps() {
        stepModel.clear();
        stepModel.addElement("1) C → AS   AS_REQ      [待执行]");
        stepModel.addElement("2) AS → C   AS_REP      [待执行]");
        stepModel.addElement("3) C → TGS  TGS_REQ     [待执行]");
        stepModel.addElement("4) TGS → C  TGS_REP     [待执行]");
        stepModel.addElement("5) C → V    AP_REQ      [待执行]");
        stepModel.addElement("6) V → C    AP_REP      [待执行]");
    }

     /**
     * 设置指定步骤的状态
     * @param idx 步骤索引（0-5）
     * @param status 状态文字（如"成功"、"失败"、"待执行"）
     */
    public void setStepStatus(int idx, String status) {
        String line = stepModel.get(idx);
        int bracketIdx = line.indexOf('[');
        if (bracketIdx >= 0) {
            line = line.substring(0, bracketIdx);
        }
        stepModel.set(idx, line + "[" + status + "]");
    }

    /**
     * 刷新票据显示面板
     * @param hasTgt 是否有TGT
     * @param tgtExpire TGT过期时间
     * @param hasSt 是否有ST
     * @param stExpire ST过期时间
     */
    public void refreshTickets(boolean hasTgt, String tgtExpire, boolean hasSt, String stExpire) {
        ticketModel.setRowCount(0);
        ticketModel.addRow(new Object[]{"TGT", hasTgt ? "有效" : "无", hasTgt ? tgtExpire : "-"});
        ticketModel.addRow(new Object[]{"ST", hasSt ? "有效" : "无", hasSt ? stExpire : "-"});
    }

    /**
     * 设置AP响应结果
     * @param text 响应文本
     */
    public void setResult(String text) {
        resultArea.setText(text == null ? "" : text);
        resultArea.setCaretPosition(0);
    }

    // 追加日志信息，并自动滚动和限制日志长度
    public void appendLog(String message) {
        logArea.append(message + System.lineSeparator());
        if (logArea.getDocument().getLength() > 24000) {
            logArea.setText(logArea.getText().substring(logArea.getText().length() - 14000));
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    /** 追加一条线路报文记录（由 TcpExchange 在 SEND/RECV 时回调） */
    public void appendPacket(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        packetArea.append(message);
        if (packetArea.getDocument().getLength() > 48000) {
            packetArea.setText(packetArea.getText().substring(packetArea.getText().length() - 32000));
        }
        packetArea.setCaretPosition(packetArea.getDocument().getLength());
    }

    // 清空AP结果和日志区域
    public void clearOutput() {
        setResult("");
        logArea.setText("");
        packetArea.setText("");
    }

    // 构建顶部区域
    private JPanel buildHeader(Actions actions) {
        JPanel header = new JPanel(new BorderLayout(10, 6));
        header.setOpaque(false);
        header.setBorder(UiTheme.sectionBorder("Kerberos 协议六步"));

        // 步骤列表
        stepList.setFont(TRACE_STEP);
        stepList.setFixedCellHeight(26);
        stepList.setBackground(new Color(248, 250, 255));
        JScrollPane stepScroll = new JScrollPane(stepList);
        stepScroll.setPreferredSize(new Dimension(0, 158));
        stepScroll.setBorder(BorderFactory.createEmptyBorder());
        header.add(stepScroll, BorderLayout.CENTER);

        // 操作按钮栏
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        toolbar.setOpaque(false);
        toolbar.setBorder(new EmptyBorder(6, 0, 0, 0));
        JLabel manualLabel = new JLabel("手动执行:");
        manualLabel.setFont(TRACE_UI);
        toolbar.add(manualLabel);
        // AS/TGS/AP按钮和查看密文按钮
        JButton asBtn = toolButton("AS 认证", false);
        asBtn.addActionListener(e -> actions.runAs());
        JButton tgsBtn = toolButton("TGS 取票", true);
        tgsBtn.addActionListener(e -> actions.runTgs());
        JButton apBtn = toolButton("AP 探测", false);
        apBtn.addActionListener(e -> actions.runAp());
        JButton cipherBtn = toolButton("查看密文与加解密说明", true);
        cipherBtn.addActionListener(e -> actions.viewCipher());

        toolbar.add(asBtn);
        toolbar.add(tgsBtn);
        toolbar.add(apBtn);
        toolbar.add(cipherBtn);
        // 操作提示
        JLabel tip = new JLabel("下方「协议报文」区实时显示 SEND/RECV；密文详解点「查看密文」");
        tip.setFont(TRACE_UI);
        tip.setForeground(new Color(110, 120, 140));
        toolbar.add(tip);
        header.add(toolbar, BorderLayout.SOUTH);
        return header;
    }

    // 创建工具按钮
    private static JButton toolButton(String text, boolean primary) {
        JButton b = new JButton(text);
        b.setFont(TRACE_UI);
        if (primary) {
            UiTheme.stylePrimary(b);
        }
        return b;
    }

    // 构建主体区域（票据状态+日志+结果）
    private JPanel buildMainBody() {
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);

        // 票据状态栏
        body.add(buildTicketBar(), BorderLayout.NORTH);

        // 上：联调日志 + AP 结果；下：协议报文（老师要求在 UI 上看到报文）
        JSplitPane upper = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        upper.setResizeWeight(0.38);
        upper.setDividerSize(7);
        upper.setOpaque(false);
        upper.setLeftComponent(buildLogPanel());
        upper.setRightComponent(buildApResultPanel());

        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        main.setResizeWeight(0.32);
        main.setDividerSize(7);
        main.setOpaque(false);
        main.setTopComponent(upper);
        main.setBottomComponent(buildPacketPanel());
        body.add(main, BorderLayout.CENTER);
        return body;
    }

    // 构建票据显示区域
    private JPanel buildTicketBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(titledBorder("当前票据（TGT / ST）"));
        ticketTable.setRowHeight(28);
        ticketTable.setFont(TRACE_UI);
        ticketTable.getTableHeader().setFont(TRACE_UI_BOLD);
        ticketTable.setBackground(Color.WHITE);
        ticketTable.setPreferredScrollableViewportSize(new Dimension(0, 56));
        JScrollPane scroll = new JScrollPane(ticketTable);
        scroll.setPreferredSize(new Dimension(0, 64));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        bar.add(scroll, BorderLayout.CENTER);
        return bar;
    }

    // 构建日志显示区域
    private JPanel buildLogPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        styleTraceTextArea(logArea);
        logArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(titledBorder("联调日志"));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildPacketPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        styleTraceTextArea(packetArea);
        packetArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        packetArea.setText("（登录、TGS、图书查询等操作后，此处显示 SEND/RECV 报文：24 字节帧头十六进制 + Payload 预览）\n");
        JScrollPane scroll = new JScrollPane(packetArea);
        scroll.setBorder(titledBorder("协议报文（线路 SEND / RECV）"));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    // 构建AP结果显示区域
    private JPanel buildApResultPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, UiTheme.PANEL_LINE));
        styleTraceTextArea(resultArea);
        resultArea.setBorder(new EmptyBorder(10, 12, 10, 12));
        JScrollPane scroll = new JScrollPane(resultArea);
        scroll.setBorder(titledBorder("AP 响应（最近一次）"));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    // 样式化日志和结果文本区域
    private static void styleTraceTextArea(JTextArea ta) {
        UiTheme.styleMonoArea(ta, 8);
        ta.setFont(TRACE_MONO);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
    }

    // 创建带标题边框
    private static TitledBorder titledBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                title);
        tb.setTitleFont(TRACE_UI_BOLD);
        tb.setTitleColor(new Color(45, 55, 72));
        return tb;
    }

    /**
     * 显示密文查看对话框
     * 分标签展示五段内容：
     * 1. 算法说明
     * 2. 会话缓存
     * 3. 线路密文
     * 4. 加解密对照
     * 5. RSA 不可否认
     * 
     * @param owner 父窗口
     * @param sections 密文数据（由KerberosClientService提供）
     */
    public static void showCipherDialog(Window owner, CipherTextSections sections) {
        JDialog dialog = new JDialog(owner, "协议密文与加解密说明", Dialog.ModalityType.MODELESS);
        dialog.setLayout(new BorderLayout(8, 8));
        dialog.getContentPane().setBackground(Color.WHITE);
        ((JComponent) dialog.getContentPane()).setBorder(new EmptyBorder(10, 12, 12, 12));

        JLabel hint = new JLabel("<html>点击下方标签切换章节；<b>加粗</b>为关键项。请先完成 AS / TGS / AP 后再查看，不发送网络请求。</html>");
        hint.setFont(TRACE_UI);
        hint.setBorder(new EmptyBorder(0, 4, 8, 4));
        dialog.add(hint, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setFont(TRACE_UI);
        tabs.addTab("一、算法说明", htmlScrollPane(sections.algorithmHtml()));
        tabs.addTab("二、会话缓存", htmlScrollPane(sections.sessionCacheHtml()));
        tabs.addTab("三、线路密文", htmlScrollPane(sections.wireCipherHtml()));
        tabs.addTab("四、加解密对照", htmlScrollPane(sections.cryptoCompareHtml()));
        tabs.addTab("五、RSA 不可否认", htmlScrollPane(sections.rsaHtml()));
        dialog.add(tabs, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        JButton closeBtn = new JButton("关闭");
        closeBtn.setFont(TRACE_UI);
        closeBtn.addActionListener(e -> dialog.setVisible(false));
        actions.add(closeBtn);
        dialog.add(actions, BorderLayout.SOUTH);

        dialog.setSize(920, 680);
        dialog.setMinimumSize(new Dimension(640, 480));
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        dialog.toFront();
    }

        /**
     * 创建HTML内容滚动面板
     * @param html HTML格式的内容
     * @return 滚动面板
     */
    private static JScrollPane htmlScrollPane(String html) {
        JTextPane pane = new JTextPane();
        pane.setContentType("text/html");
        pane.setEditable(false);
        pane.setBackground(new Color(252, 253, 255));
        pane.setText(html == null ? "" : html);
        pane.setCaretPosition(0);
        disableTabFocus(pane);
        JScrollPane scroll = new JScrollPane(pane);
        scroll.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private static void disableTabFocus(JTextComponent c) {
        c.setFocusable(true);
        c.getInputMap().put(KeyStroke.getKeyStroke("TAB"), "none");
        c.getInputMap().put(KeyStroke.getKeyStroke("shift TAB"), "none");
    }
}
