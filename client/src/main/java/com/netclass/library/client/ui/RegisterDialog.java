package com.netclass.library.client.ui;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.ClientRegistrationService;

import javax.swing.*;
import java.awt.*;

public final class RegisterDialog extends JDialog {

    private final JTextField userIdField = new JTextField(16);
    private final JTextField displayNameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JPasswordField confirmField = new JPasswordField(16);
    private final JLabel hintLabel = new JLabel(" ");
    private boolean registered;

    public RegisterDialog(Frame owner, ClientSettings settings) {
        super(owner, "读者注册", true);
        setLayout(new BorderLayout(12, 12));
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(16, 20, 12, 20));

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

    public boolean isRegistered() {
        return registered;
    }

    public String registeredUserId() {
        return userIdField.getText().trim();
    }

    private void doRegister(ClientSettings settings) {
        String userId = userIdField.getText().trim();
        String pwd = new String(passwordField.getPassword());
        String confirm = new String(confirmField.getPassword());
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
        ClientRegistrationService reg = new ClientRegistrationService(settings);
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
