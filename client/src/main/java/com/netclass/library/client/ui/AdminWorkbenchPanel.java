package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * 系统管理：用户账号列表、冻结/解冻、安全审计日志。
 */
public final class AdminWorkbenchPanel extends JPanel {

    public static final Color ADMIN_ACCENT = new Color(123, 97, 200);

    public interface Actions {
        void refreshUserList();

        void freezeUser(String userId);

        void unfreezeUser(String userId);

        void refreshSecurityLog();
    }

    private final JTextArea userResult = new JTextArea();
    private final JTextArea securityLogResult = new JTextArea();
    private final JTextField targetUserField = new JTextField(16);

    public AdminWorkbenchPanel(Actions actions) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel intro = new JLabel("<html><b>系统管理</b>（管理员 Level 3）<br/>"
                + "用户管理由 KDC 处理 · 安全日志 action=9 · 安全日志请先完成 Kerberos TGS</html>");
        intro.setFont(UiTheme.UI_FONT);
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("用户管理", buildUserTab(actions));
        tabs.addTab("安全日志", buildSecurityLogTab(actions));
        add(tabs, BorderLayout.CENTER);
    }

    private JPanel buildUserTab(Actions actions) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0;
        g.gridy = 0;
        g.gridwidth = 2;
        JPanel topButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topButtons.setOpaque(false);
        JButton refresh = adminPrimaryButton("刷新用户列表", actions::refreshUserList);
        topButtons.add(refresh);
        form.add(topButtons, g);

        g.gridy = 1;
        g.gridwidth = 1;
        g.weightx = 0;
        form.add(UiTheme.label("目标账号"), g);
        g.gridx = 1;
        g.weightx = 1;
        targetUserField.setFont(UiTheme.UI_FONT);
        targetUserField.setToolTipText("例如 20260001、20260002、GUEST_01");
        form.add(targetUserField, g);

        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        JPanel opButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        opButtons.setOpaque(false);
        opButtons.add(adminButton("冻结账号", () -> submitTarget(actions::freezeUser)));
        opButtons.add(adminButton("解冻账号", () -> submitTarget(actions::unfreezeUser)));
        form.add(opButtons, g);

        g.gridy = 3;
        JLabel tip = new JLabel("<html>账号格式示例：<code>20260001</code> · 冻结将强制下线目标用户</html>");
        tip.setFont(UiTheme.UI_FONT);
        tip.setForeground(new Color(100, 110, 128));
        form.add(tip, g);

        tab.add(form, BorderLayout.NORTH);

        UiTheme.styleMonoArea(userResult, 14);
        userResult.setText("（点击「刷新用户列表」向 KDC 加载 kdc_user_credentials）");
        JScrollPane scroll = new JScrollPane(userResult);
        scroll.setBorder(new TitledBorder("用户账号列表"));
        scroll.setPreferredSize(new Dimension(0, 280));
        tab.add(scroll, BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildSecurityLogTab(Actions actions) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        bar.setOpaque(false);
        bar.add(adminPrimaryButton("刷新安全日志", actions::refreshSecurityLog));
        JLabel tip = new JLabel("最近操作审计（lib_audit_log，管理员最多 50 条）");
        tip.setFont(UiTheme.UI_FONT);
        tip.setForeground(new Color(100, 110, 128));
        bar.add(tip);
        tab.add(bar, BorderLayout.NORTH);

        UiTheme.styleMonoArea(securityLogResult, 16);
        securityLogResult.setText("（点击「刷新安全日志」加载）");
        JScrollPane scroll = new JScrollPane(securityLogResult);
        scroll.setBorder(new TitledBorder("安全审计日志"));
        tab.add(scroll, BorderLayout.CENTER);
        return tab;
    }

    private void submitTarget(java.util.function.Consumer<String> action) {
        String id = targetUserField.getText() == null ? "" : targetUserField.getText().trim();
        if (id.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请填写目标账号", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        action.accept(id);
    }

    private static JButton adminPrimaryButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        UiTheme.stylePrimary(b);
        b.setBackground(ADMIN_ACCENT);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JButton adminButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        b.addActionListener(e -> action.run());
        return b;
    }

    public void setUserResult(String text) {
        SwingUtilities.invokeLater(() -> {
            userResult.setText(text == null || text.isBlank() ? "（无用户数据）" : text);
            userResult.setCaretPosition(0);
        });
    }

    public void setSecurityLogResult(String text) {
        SwingUtilities.invokeLater(() -> {
            securityLogResult.setText(text == null || text.isBlank() ? "（无日志）" : text);
            securityLogResult.setCaretPosition(0);
        });
    }

    public String selectedTargetUser() {
        return targetUserField.getText() == null ? "" : targetUserField.getText().trim();
    }
}
