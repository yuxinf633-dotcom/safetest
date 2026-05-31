/**
 * 登录面板 - 智慧图书馆管理系统的登录界面
 * 
 * 功能：
 * 1. 提供用户名/密码输入界面
 * 2. 调用Listener回调执行AS认证
 * 3. 显示Kerberos认证日志
 * 4. 提供注册入口（新用户）
 * 
 * 设计模式：回调接口模式（Listener）
 */
package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 登录面板（final类表示不可继承）
 * 使用BorderLayout作为主布局
 */
public final class LoginPanel extends JPanel {
    /**
     * 回调接口 - 定义登录面板的事件通知
     * 使用接口实现解耦，让外部（ClientUI）处理具体业务逻辑
     */
    public interface Listener {
        void onLogin(String userId, String password);

        void onRegister();
    }

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // UI组件定义
    private final JTextField userIdField = new JTextField(14);
    private final JPasswordField passwordField = new JPasswordField(14);
    private final JLabel hintLabel = new JLabel("使用 Kerberos AS 完成身份认证");
    private final JTextArea logArea = new JTextArea(3, 40);

    // 构造方法 - 初始化UI组件和布局
    public LoginPanel(Listener listener) {
        super(new BorderLayout());
        setBackground(UiTheme.PAGE_BG);
        add(buildHeader(), BorderLayout.NORTH);
        add(buildCenter(listener), BorderLayout.CENTER);
    }

    // 注册成功后回调设置用户ID和提示信息
    public void setRegisteredUser(String userId) {
        userIdField.setText(userId);
        setHint("注册成功，请登录");
        appendLog("注册成功: " + userId);
    }

    // 获取当前输入的用户ID和密码
    public String currentUserId() {
        return userIdField.getText().trim();
    }

    // 获取当前输入的密码
    public String currentPassword() {
        return new String(passwordField.getPassword());
    }

    // 设置提示信息
    public void setHint(String text) {
        hintLabel.setText(text);
    }

    // 重置提示信息为默认文本
    public void resetHint() {
        hintLabel.setText("使用 Kerberos AS 完成身份认证");
    }

    // 清空日志区域
    public void clearLog() {
        logArea.setText("登录日志（仅显示最近几条）\n");
    }

    // 追加日志信息，并自动滚动和限制日志长度
    public void appendLog(String message) {
        logArea.append("[" + LocalDateTime.now().format(TIME_FMT) + "] " + message + "\n");
        // 自动滚动到最新日志
        if (logArea.getLineCount() > 6) {
            logArea.setText(logArea.getText().substring(Math.max(0, logArea.getText().length() - 500)));
        }
    }

    // 构建顶部标题区域
    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.ACCENT);
        header.setBorder(new EmptyBorder(28, 36, 28, 36));

        JLabel title = new JLabel("智慧图书馆管理系统");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        title.setForeground(Color.WHITE);

        JLabel subtitle = new JLabel("Kerberos 统一身份认证 · 分级资源访问 · 线上借还预约");
        subtitle.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        subtitle.setForeground(new Color(220, 230, 255));

        JPanel text = new JPanel(new GridLayout(2, 1, 0, 6));
        text.setOpaque(false);
        text.add(title);
        text.add(subtitle);
        header.add(text, BorderLayout.WEST);
        return header;
    }

    // 构建中央表单区域
    private JPanel buildCenter(Listener listener) {
        JPanel card = new JPanel(new BorderLayout(0, 14));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(24, 28, 20, 28)));
        card.setPreferredSize(new Dimension(440, 340));
        card.add(buildForm(listener), BorderLayout.NORTH);

        // 配置日志区域样式和边框
        UiTheme.styleMonoArea(logArea, 3);
        clearLog();
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setPreferredSize(new Dimension(360, 72));
        logScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE), "简要日志",
                TitledBorder.LEFT, TitledBorder.TOP, new Font(Font.SANS_SERIF, Font.PLAIN, 11),
                new Color(120, 130, 145)));
        card.add(logScroll, BorderLayout.SOUTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setBackground(UiTheme.PAGE_BG);
        center.setBorder(new EmptyBorder(24, 24, 24, 24));
        center.add(card);
        return center;
    }

    // 构建登录表单区域，使用GridBagLayout进行布局
    private JPanel buildForm(Listener listener) {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(8, 4, 8, 4);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0;
        g.gridy = 0;
        form.add(UiTheme.label("账号"), g);
        g.gridx = 1;
        g.weightx = 1;
        userIdField.setText("20260001");
        form.add(userIdField, g);

        g.gridx = 0;
        g.gridy = 1;
        g.weightx = 0;
        form.add(UiTheme.label("口令"), g);
        g.gridx = 1;
        passwordField.setText("123456");
        form.add(passwordField, g);

        hintLabel.setForeground(new Color(100, 110, 125));
        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        form.add(hintLabel, g);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        JButton loginBtn = new JButton("登录");
        UiTheme.stylePrimary(loginBtn);
        loginBtn.addActionListener(e -> listener.onLogin(
                userIdField.getText().trim(),
                new String(passwordField.getPassword())
        ));
        JButton regBtn = new JButton("注册读者账号");
        regBtn.addActionListener(e -> listener.onRegister());
        JButton clearBtn = new JButton("清空");
        clearBtn.addActionListener(e -> {
            userIdField.setText("");
            passwordField.setText("");
            resetHint();
        });
        btns.add(loginBtn);
        btns.add(regBtn);
        btns.add(clearBtn);
        g.gridy = 3;
        form.add(btns, g);
        return form;
    }
}
