/**
 * RegisterDialog - 读者注册对话框
 *
 * 功能：
 * 1. 收集账号、显示名、口令
 * 2. 本地校验（非空、两次口令一致）
 * 3. 后台调用 ClientRegistrationService 向 KDC 注册（含 RSA 公钥）
 *
 * 流程：
 * 1. 用户填写表单 → 校验
 * 2. SwingWorker 后台注册（避免阻塞 UI）
 * 3. 成功则关闭对话框，ClientUI 将账号回填到登录页
 */
package com.netclass.library.client.ui;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.ClientRegistrationService;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * 模态注册对话框
 */
public final class RegisterDialog extends JDialog {

    // 表单输入
    private final JTextField userIdField = new JTextField(16);
    private final JTextField displayNameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JPasswordField confirmField = new JPasswordField(16);
    private final JLabel hintLabel = new JLabel(" ");
    private final Consumer<String> wirePacketLog;
    private boolean registered;  // 是否注册成功

    /**
     * 构建注册对话框
     * @param owner 父窗口
     * @param settings 客户端配置（KDC 地址、RSA 目录等）
     */
    public RegisterDialog(Frame owner, ClientSettings settings) {
        this(owner, settings, null);
    }

    public RegisterDialog(Frame owner, ClientSettings settings, Consumer<String> wirePacketLog) {
        super(owner, "读者注册", true);
        this.wirePacketLog = wirePacketLog != null ? wirePacketLog : s -> {
        };
        setLayout(new BorderLayout(12, 12));
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(16, 20, 12, 20));

        // 步骤1: 构建表单
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.gridy = 0;
        form.add(new JLabel("学号/账号"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        form.add(userIdField, gbc);
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0;
        form.add(new JLabel("显示名称"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        form.add(displayNameField, gbc);
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.weightx = 0;
        form.add(new JLabel("登录口令"), gbc);
        gbc.gridx = 1;
        form.add(passwordField, gbc);
        gbc.gridx = 0;
        gbc.gridy = 3;
        form.add(new JLabel("确认口令"), gbc);
        gbc.gridx = 1;
        form.add(confirmField, gbc);

        hintLabel.setForeground(new Color(180, 60, 60));
        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        form.add(hintLabel, gbc);

        add(form, BorderLayout.CENTER);

        // 步骤2: 底部按钮
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton("取消");
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton("注册");
        ok.putClientProperty("JButton.buttonType", "default");
        ok.addActionListener(e -> doRegister(settings));
        actions.add(cancel);
        actions.add(ok);
        add(actions, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(owner);
        setMinimumSize(new Dimension(380, 280));
    }

    /** 是否已成功注册 */
    public boolean isRegistered() {
        return registered;
    }

    /** 注册成功的用户 ID（供登录页回填） */
    public String registeredUserId() {
        return userIdField.getText().trim();
    }

    /**
     * 执行注册（后台线程）
     * 生成 RSA 密钥对 → 公钥上传 KDC → 私钥存本地
     */
    private void doRegister(ClientSettings settings) {
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        String confirm = new String(confirmField.getPassword());
        // 步骤1: 本地校验
        if (userId.isEmpty() || pwd.isEmpty()) {
            hintLabel.setText("账号与口令不能为空");
            return;
        }
        if (!pwd.equals(confirm)) {
            hintLabel.setText("两次口令不一致");
            return;
        }
        hintLabel.setForeground(new Color(90, 98, 112));
        hintLabel.setText("正在注册…");
        // 步骤2: 后台向 KDC 注册
        ClientRegistrationService reg = new ClientRegistrationService(settings, wirePacketLog);
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                reg.register(userId, pwd, displayNameField.getText().trim());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registered = true;
                    JOptionPane.showMessageDialog(RegisterDialog.this, "注册成功，请使用新账号登录。", "成功",
                            JOptionPane.INFORMATION_MESSAGE);
                    dispose();
                } catch (Exception ex) {
                    hintLabel.setForeground(new Color(180, 60, 60));
                    hintLabel.setText(ex.getMessage() != null ? ex.getMessage() : "注册失败");
                }
            }
        };
        worker.execute();
    }
}
