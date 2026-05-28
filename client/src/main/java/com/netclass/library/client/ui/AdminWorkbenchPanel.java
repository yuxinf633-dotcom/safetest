/**
 * AdminWorkbenchPanel - 系统管理员工作台面板
 * 
 * 功能模块：
 * 1. 用户管理 - 查看用户列表、冻结/解冻账号（通过KDC）
 * 2. 安全日志 - 查看系统审计日志（通过Library Server）
 * 
 * 权限要求：Level 3（超级管理员）
 * 
 * 特殊说明：
 * - 用户管理操作直接与KDC通信（使用TGT）
 * - 安全日志查询通过Library Server（使用ST）
 */
package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * 系统管理面板（final类表示不可继承）
 * 为超级管理员提供用户管理和安全审计功能
 */
public final class AdminWorkbenchPanel extends JPanel {
    public static final Color ADMIN_ACCENT = new Color(123, 97, 200);

    /**
     * 管理员操作接口 - 定义所有管理员可以执行的操作
     * 由ClientUI实现具体的业务逻辑
     */
    public interface Actions {
        void refreshUserList();        // 刷新用户列表（从KDC获取）
        void freezeUser(String userId);   // 冻结用户账号
        void unfreezeUser(String userId); // 解冻用户账号
        void refreshSecurityLog();     // 刷新安全审计日志
    }

    private final JTextArea userResult = new JTextArea();        // 用户列表显示区域
    private final JTextArea securityLogResult = new JTextArea(); // 安全日志显示区域
    private final JTextField targetUserField = new JTextField(16); // 目标账号输入框

    /**
     * 构造函数 - 构建管理员工作台
     * @param actions 操作接口实现（由ClientUI提供）
     */
    public AdminWorkbenchPanel(Actions actions) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        // 顶部说明区域
        JLabel intro = new JLabel("<html><b>系统管理</b>（管理员 Level 3）<br/>"
                + "用户管理由 KDC 处理 · 安全日志 action=9 · 安全日志请先完成 Kerberos TGS</html>");
        intro.setFont(UiTheme.UI_FONT);
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        // 标签页容器
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("用户管理", buildUserTab(actions));      // 标签页1：用户管理
        tabs.addTab("安全日志", buildSecurityLogTab(actions)); // 标签页2：安全日志
        add(tabs, BorderLayout.CENTER);
    }

    /**
     * 构建用户管理标签页
     * 功能：查看用户列表、冻结/解冻账号
     * 
     * 注意：这些操作直接与KDC通信，需要TGT票据
     */
    private JPanel buildUserTab(Actions actions) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));

        // 表单区域（GridBagLayout布局）
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        // 第0行：刷新用户列表按钮（跨越两列）
        g.gridx = 0;
        g.gridy = 0;
        g.gridwidth = 2;
        JPanel topButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topButtons.setOpaque(false);
        JButton refresh = adminPrimaryButton("刷新用户列表", actions::refreshUserList);
        topButtons.add(refresh);
        form.add(topButtons, g);

        // 第1行：目标账号输入
        g.gridy = 1;
        g.gridwidth = 1;
        g.weightx = 0;
        form.add(UiTheme.label("目标账号"), g);
        g.gridx = 1;
        g.weightx = 1;
        targetUserField.setFont(UiTheme.UI_FONT);
        targetUserField.setToolTipText("例如 20260001、20260002、GUEST_01");
        form.add(targetUserField, g);

        // 第2行：操作按钮组（冻结/解冻）
        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        JPanel opButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        opButtons.setOpaque(false);
        opButtons.add(adminButton("冻结账号", () -> submitTarget(actions::freezeUser)));
        opButtons.add(adminButton("解冻账号", () -> submitTarget(actions::unfreezeUser)));
        form.add(opButtons, g);

        // 第3行：提示信息
        g.gridy = 3;
        JLabel tip = new JLabel("<html>账号格式示例：<code>20260001</code> · 冻结将强制下线目标用户</html>");
        tip.setFont(UiTheme.UI_FONT);
        tip.setForeground(new Color(100, 110, 128));
        form.add(tip, g);

        tab.add(form, BorderLayout.NORTH);

        // 用户列表显示区域
        UiTheme.styleMonoArea(userResult, 14);
        userResult.setText("（点击「刷新用户列表」向 KDC 加载 kdc_user_credentials）");
        JScrollPane scroll = new JScrollPane(userResult);
        scroll.setBorder(new TitledBorder("用户账号列表"));
        scroll.setPreferredSize(new Dimension(0, 280));
        tab.add(scroll, BorderLayout.CENTER);
        
        return tab;
    }

    /**
     * 构建安全日志标签页
     * 功能：查看系统审计日志
     * 
     * 注意：此操作通过Library Server，需要ST票据
     */
    private JPanel buildSecurityLogTab(Actions actions) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));

        // 顶部按钮栏
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        bar.setOpaque(false);
        bar.add(adminPrimaryButton("刷新安全日志", actions::refreshSecurityLog));
        JLabel tip = new JLabel("最近操作审计（lib_audit_log，管理员最多 50 条）");
        tip.setFont(UiTheme.UI_FONT);
        tip.setForeground(new Color(100, 110, 128));
        bar.add(tip);
        tab.add(bar, BorderLayout.NORTH);

        // 日志显示区域
        UiTheme.styleMonoArea(securityLogResult, 16);
        securityLogResult.setText("（点击「刷新安全日志」加载）");
        JScrollPane scroll = new JScrollPane(securityLogResult);
        scroll.setBorder(new TitledBorder("安全审计日志"));
        tab.add(scroll, BorderLayout.CENTER);
        
        return tab;
    }

    /**
     * 提交目标账号操作（带输入验证）
     * @param action 具体操作（冻结或解冻）
     */
    private void submitTarget(java.util.function.Consumer<String> action) {
        String id = targetUserField.getText() == null ? "" : targetUserField.getText().trim();
        
        // 验证输入不为空
        if (id.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请填写目标账号", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        
        // 执行操作
        action.accept(id);
    }

    /**
     * 创建管理员主按钮
     * @param text 按钮文字
     * @param action 点击动作
     * @return 样式化按钮
     */
    private static JButton adminPrimaryButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        UiTheme.stylePrimary(b);      // 应用主按钮样式
        b.setBackground(ADMIN_ACCENT); // 设置管理员主题色
        b.addActionListener(e -> action.run());
        return b;
    }

    /**
     * 创建管理员普通按钮
     * @param text 按钮文字
     * @param action 点击动作
     * @return 样式化按钮
     */
    private static JButton adminButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        b.addActionListener(e -> action.run());
        return b;
    }

    /**
     * 设置用户列表显示结果
     * @param text 用户列表文本（从KDC返回）
     */
    public void setUserResult(String text) {
        SwingUtilities.invokeLater(() -> {
            userResult.setText(text == null || text.isBlank() ? "（无用户数据）" : text);
            userResult.setCaretPosition(0);  // 滚动到顶部
        });
    }

    /**
     * 设置安全日志显示结果
     * @param text 安全日志文本（从Library Server返回）
     */
    public void setSecurityLogResult(String text) {
        SwingUtilities.invokeLater(() -> {
            securityLogResult.setText(text == null || text.isBlank() ? "（无日志）" : text);
            securityLogResult.setCaretPosition(0);  // 滚动到顶部
        });
    }

    /**
     * 获取当前输入的目标账号
     * @return 目标账号ID
     */
    public String selectedTargetUser() {
        return targetUserField.getText() == null ? "" : targetUserField.getText().trim();
    }
}