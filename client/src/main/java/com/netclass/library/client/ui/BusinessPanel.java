package com.netclass.library.client.ui;

import com.netclass.library.common.ActionCodes;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

public final class BusinessPanel extends JPanel {

    public interface SubmitHandler {
        void submit(int action, String resourceId, String keyword, Integer levelFilter, String adminCommand);
    }

    private static final String[] RESOURCE_IDS = {"1001", "1002", "2001", "2002", "3001", "3002"};
    private static final String[] LEVELS = {"全部等级", "Level 1", "Level 2", "Level 3"};

    public BusinessPanel(
            String title,
            String description,
            int action,
            String defaultKeyword,
            boolean withDownload,
            SubmitHandler submitHandler
    ) {
        super(new BorderLayout(8, 8));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        if ((title != null && !title.isBlank()) || (description != null && !description.isBlank())) {
            JLabel desc = new JLabel("<html><b>" + title + "</b><br/>" + description + "</html>");
            desc.setForeground(new Color(90, 100, 115));
            add(desc, BorderLayout.NORTH);
        }
        add(buildForm(action, defaultKeyword, withDownload, submitHandler), BorderLayout.CENTER);
    }

    private JPanel buildForm(int fixedAction, String defaultKeyword, boolean withDownload, SubmitHandler submitHandler) {
        JComboBox<String> resourceIdBox = new JComboBox<>(RESOURCE_IDS);
        JTextField keywordField = new JTextField(defaultKeyword, 18);
        JComboBox<String> levelFilterBox = new JComboBox<>(LEVELS);
        JTextField adminHintField = new JTextField(22);
        adminHintField.setToolTipText("冻结: freeze:账号；解冻: unfreeze:账号");

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0;
        g.gridy = 0;
        form.add(UiTheme.label("图书/资源 ID"), g);
        g.gridx = 1;
        g.weightx = 1;
        form.add(resourceIdBox, g);

        g.gridx = 0;
        g.gridy = 1;
        g.weightx = 0;
        form.add(UiTheme.label("关键字"), g);
        g.gridx = 1;
        form.add(keywordField, g);

        g.gridx = 0;
        g.gridy = 2;
        form.add(UiTheme.label("等级筛选"), g);
        g.gridx = 1;
        form.add(levelFilterBox, g);

        if (fixedAction == ActionCodes.USER_ADMIN) {
            g.gridx = 0;
            g.gridy = 3;
            form.add(UiTheme.label("管理指令"), g);
            g.gridx = 1;
            form.add(adminHintField, g);
        }

        g.gridx = 0;
        g.gridy = 4;
        g.gridwidth = 2;
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);

        JButton run = new JButton(fixedAction == ActionCodes.QUERY ? "查询 (action=1)" : "提交 AP 请求");
        UiTheme.stylePrimary(run);
        run.addActionListener(e -> submitHandler.submit(
                fixedAction,
                (String) resourceIdBox.getSelectedItem(),
                keywordField.getText(),
                parseLevelFilter((String) levelFilterBox.getSelectedItem()),
                adminHintField.getText()));
        actions.add(run);

        if (withDownload) {
            JButton download = new JButton("电子资源 (action=2)");
            download.addActionListener(e -> submitHandler.submit(
                    ActionCodes.DOWNLOAD,
                    (String) resourceIdBox.getSelectedItem(),
                    keywordField.getText(),
                    parseLevelFilter((String) levelFilterBox.getSelectedItem()),
                    adminHintField.getText()));
            actions.add(download);
        }

        form.add(actions, g);
        return form;
    }

    private static Integer parseLevelFilter(String selected) {
        return switch (selected == null ? "" : selected) {
            case "Level 1" -> 1;
            case "Level 2" -> 2;
            case "Level 3" -> 3;
            default -> null;
        };
    }
}
