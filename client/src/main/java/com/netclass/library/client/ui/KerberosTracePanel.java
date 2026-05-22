package com.netclass.library.client.ui;

import com.netclass.library.client.service.KerberosClientService.CipherTextSections;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.JTextComponent;
import java.awt.*;

/**
 * Kerberos 协议联调页：六步状态、票据、日志；密文仅在「查看密文」弹窗中展示。
 */
public final class KerberosTracePanel extends JPanel {

    private static final Font TRACE_UI = UiTheme.UI_FONT.deriveFont(16f);
    private static final Font TRACE_UI_BOLD = TRACE_UI.deriveFont(Font.BOLD);
    private static final Font TRACE_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 15);
    private static final Font TRACE_STEP = new Font(Font.MONOSPACED, Font.PLAIN, 14);

    public interface Actions {
        void runAs();

        void runTgs();

        void runAp();

        void viewCipher();
    }

    private final DefaultListModel<String> stepModel = new DefaultListModel<>();
    private final JList<String> stepList = new JList<>(stepModel);
    private final DefaultTableModel ticketModel = new DefaultTableModel(
            new Object[]{"票据", "状态", "过期时间"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable ticketTable = new JTable(ticketModel);
    private final JTextArea resultArea = new JTextArea();
    private final JTextArea logArea = new JTextArea();

    public KerberosTracePanel(Actions actions) {
        super(new BorderLayout(8, 8));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(10, 12, 10, 12));
        add(buildHeader(actions), BorderLayout.NORTH);
        add(buildMainBody(), BorderLayout.CENTER);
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

    public void setStepStatus(int idx, String status) {
        String line = stepModel.get(idx);
        int bracketIdx = line.indexOf('[');
        if (bracketIdx >= 0) {
            line = line.substring(0, bracketIdx);
        }
        stepModel.set(idx, line + "[" + status + "]");
    }

    public void refreshTickets(boolean hasTgt, String tgtExpire, boolean hasSt, String stExpire) {
        ticketModel.setRowCount(0);
        ticketModel.addRow(new Object[]{"TGT", hasTgt ? "有效" : "无", hasTgt ? tgtExpire : "-"});
        ticketModel.addRow(new Object[]{"ST", hasSt ? "有效" : "无", hasSt ? stExpire : "-"});
    }

    public void setResult(String text) {
        resultArea.setText(text == null ? "" : text);
        resultArea.setCaretPosition(0);
    }

    public void appendLog(String message) {
        logArea.append(message + System.lineSeparator());
        if (logArea.getDocument().getLength() > 24000) {
            logArea.setText(logArea.getText().substring(logArea.getText().length() - 14000));
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    public void clearOutput() {
        setResult("");
        logArea.setText("");
    }

    private JPanel buildHeader(Actions actions) {
        JPanel header = new JPanel(new BorderLayout(10, 6));
        header.setOpaque(false);
        header.setBorder(UiTheme.sectionBorder("Kerberos 协议六步"));

        stepList.setFont(TRACE_STEP);
        stepList.setFixedCellHeight(26);
        stepList.setBackground(new Color(248, 250, 255));
        JScrollPane stepScroll = new JScrollPane(stepList);
        stepScroll.setPreferredSize(new Dimension(0, 158));
        stepScroll.setBorder(BorderFactory.createEmptyBorder());
        header.add(stepScroll, BorderLayout.CENTER);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        toolbar.setOpaque(false);
        toolbar.setBorder(new EmptyBorder(6, 0, 0, 0));
        JLabel manualLabel = new JLabel("手动执行:");
        manualLabel.setFont(TRACE_UI);
        toolbar.add(manualLabel);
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
        JLabel tip = new JLabel("密文、缓存、解密对照请点击「查看密文」");
        tip.setFont(TRACE_UI);
        tip.setForeground(new Color(110, 120, 140));
        toolbar.add(tip);
        header.add(toolbar, BorderLayout.SOUTH);
        return header;
    }

    private static JButton toolButton(String text, boolean primary) {
        JButton b = new JButton(text);
        b.setFont(TRACE_UI);
        if (primary) {
            UiTheme.stylePrimary(b);
        }
        return b;
    }

    private JPanel buildMainBody() {
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);
        body.add(buildTicketBar(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        split.setResizeWeight(0.42);
        split.setDividerSize(7);
        split.setOpaque(false);
        split.setLeftComponent(buildLogPanel());
        split.setRightComponent(buildApResultPanel());
        body.add(split, BorderLayout.CENTER);
        return body;
    }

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

    private static void styleTraceTextArea(JTextArea ta) {
        UiTheme.styleMonoArea(ta, 8);
        ta.setFont(TRACE_MONO);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
    }

    private static TitledBorder titledBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                title);
        tb.setTitleFont(TRACE_UI_BOLD);
        tb.setTitleColor(new Color(45, 55, 72));
        return tb;
    }

    /**
     * 弹窗分标签展示四段密文说明（HTML 加粗，无需长页滚动）。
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
