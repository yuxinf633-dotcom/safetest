package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

public final class KerberosTracePanel extends JPanel {

    public interface Actions {
        void runAs();

        void runTgs();

        void runAp();

        /** 刷新并展示已缓存的协议密文（不发送 AS/TGS/AP）。 */
        void viewCipher();
    }

    private final DefaultListModel<String> stepModel = new DefaultListModel<>();
    private final JList<String> stepList = new JList<>(stepModel);
    private final DefaultTableModel ticketModel = new DefaultTableModel(
            new Object[]{"票据类型", "状态", "过期时间"}, 0);
    private final JTable ticketTable = new JTable(ticketModel);
    private final JTextArea resultArea = new JTextArea();
    private final JTextArea cipherTextArea = new JTextArea();
    private final JTextArea logArea = new JTextArea();

    public KerberosTracePanel(Actions actions) {
        super(new BorderLayout(8, 8));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        add(buildTop(actions), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        split.setResizeWeight(0.45);
        split.setLeftComponent(buildTicketAndCipherPanel());
        split.setRightComponent(buildProtocolResultPanel());
        add(split, BorderLayout.CENTER);
        initSteps();
    }

    public void initSteps() {
        stepModel.clear();
        stepModel.addElement("1) C -> AS : AS_REQ                [待执行]");
        stepModel.addElement("2) AS -> C : AS_REP                [待执行]");
        stepModel.addElement("3) C -> TGS: TGS_REQ               [待执行]");
        stepModel.addElement("4) TGS -> C: TGS_REP               [待执行]");
        stepModel.addElement("5) C -> V  : AP_REQ                [待执行]");
        stepModel.addElement("6) V -> C  : AP_REP                [待执行]");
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

    public void setCipherText(String text) {
        cipherTextArea.setText(text == null ? "" : text);
        cipherTextArea.setCaretPosition(0);
    }

    public void setResult(String text) {
        resultArea.setText(text == null ? "" : text);
        resultArea.setCaretPosition(0);
    }

    public void appendLog(String message) {
        logArea.append(message + System.lineSeparator());
        if (logArea.getDocument().getLength() > 12000) {
            logArea.setText(logArea.getText().substring(logArea.getText().length() - 8000));
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    public void clearOutput() {
        setResult("");
        setCipherText("");
        logArea.setText("");
    }

    private JPanel buildTop(Actions actions) {
        JPanel top = new JPanel(new BorderLayout(8, 8));
        top.setOpaque(false);

        JPanel steps = new JPanel(new BorderLayout());
        steps.setBorder(UiTheme.sectionBorder("协议六步"));
        stepList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        steps.add(new JScrollPane(stepList), BorderLayout.CENTER);
        top.add(steps, BorderLayout.NORTH);

        JPanel manual = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        manual.setOpaque(false);
        manual.add(new JLabel("手动执行:"));
        JButton asBtn = new JButton("AS");
        asBtn.addActionListener(e -> actions.runAs());
        JButton tgsBtn = new JButton("TGS");
        UiTheme.stylePrimary(tgsBtn);
        tgsBtn.addActionListener(e -> actions.runTgs());
        JButton apBtn = new JButton("AP");
        apBtn.addActionListener(e -> actions.runAp());
        JButton cipherBtn = new JButton("查看密文");
        UiTheme.stylePrimary(cipherBtn);
        cipherBtn.addActionListener(e -> actions.viewCipher());
        manual.add(asBtn);
        manual.add(tgsBtn);
        manual.add(apBtn);
        manual.add(cipherBtn);
        top.add(manual, BorderLayout.SOUTH);
        return top;
    }

    private JPanel buildTicketAndCipherPanel() {
        JPanel left = new JPanel(new BorderLayout(6, 6));
        left.setOpaque(false);
        ticketTable.setRowHeight(24);
        left.add(new JScrollPane(ticketTable), BorderLayout.NORTH);
        UiTheme.styleMonoArea(cipherTextArea, 8);
        cipherTextArea.setBorder(BorderFactory.createTitledBorder("协议密文 (Base64)"));
        left.add(new JScrollPane(cipherTextArea), BorderLayout.CENTER);
        return left;
    }

    private JPanel buildProtocolResultPanel() {
        JPanel right = new JPanel(new BorderLayout(6, 6));
        right.setOpaque(false);
        UiTheme.styleMonoArea(resultArea, 10);
        resultArea.setBorder(BorderFactory.createTitledBorder("AP 响应摘要"));
        right.add(new JScrollPane(resultArea), BorderLayout.NORTH);
        UiTheme.styleMonoArea(logArea, 12);
        logArea.setBorder(BorderFactory.createTitledBorder("联调日志"));
        right.add(new JScrollPane(logArea), BorderLayout.CENTER);
        return right;
    }

    /**
     * 大窗口展示密文（课堂演示用）；仅显示传入文本，不触发网络。
     */
    public static void showCipherDialog(Window owner, String cipherText) {
        JDialog dialog = new JDialog(owner, "协议密文展示（DES / Base64）", Dialog.ModalityType.MODELESS);
        dialog.setLayout(new BorderLayout(10, 10));
        dialog.getContentPane().setBackground(Color.WHITE);
        ((JComponent) dialog.getContentPane()).setBorder(new EmptyBorder(12, 14, 14, 14));

        JLabel hint = new JLabel("<html>下列为 AS/TGS/AP 过程中已缓存的线路上密文。"
                + " 请先完成登录与 TGS/AP 后再查看；本窗口不会发送任何网络请求。</html>");
        hint.setFont(UiTheme.UI_FONT);
        hint.setForeground(new Color(80, 90, 105));
        dialog.add(hint, BorderLayout.NORTH);

        JTextArea area = new JTextArea(cipherText == null ? "" : cipherText);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        area.setBackground(new Color(252, 253, 255));
        area.setMargin(new Insets(10, 12, 10, 12));
        area.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createTitledBorder("密文内容"));
        dialog.add(scroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        JButton closeBtn = new JButton("关闭");
        closeBtn.addActionListener(e -> dialog.setVisible(false));
        actions.add(closeBtn);
        dialog.add(actions, BorderLayout.SOUTH);

        dialog.setSize(920, 680);
        dialog.setMinimumSize(new Dimension(640, 420));
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        dialog.toFront();
    }
}
