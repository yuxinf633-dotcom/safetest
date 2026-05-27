/**
 * BusinessPanel - 通用业务操作面板
 * 
 * 功能：
 * 1. 提供统一的业务操作界面（查询、借阅、预约、续借、下载等）
 * 2. 动态生成表单，支持不同操作类型的参数输入
 * 3. 通过 SubmitHandler 回调将用户输入传递给上层
 * 
 * 使用场景：
 * - 图书查询面板
 * - 借阅申请面板
 * - 预约面板
 * - 续借面板
 * - 电子资源下载面板
 */
package com.netclass.library.client.ui;

import com.netclass.library.common.ActionCodes;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * 业务面板 - 通用的业务操作UI组件
 * 用于图书馆管理系统的各种业务操作界面
 */
public final class BusinessPanel extends JPanel {

    /**
     * 提交处理器接口 - 回调模式
     * 当用户点击提交按钮时，将表单数据通过此接口传递给外部
     */
    public interface SubmitHandler {
        /**
         * 提交业务请求
         * @param action 操作类型（QUERY/BORROW_APPLY/RESERVE/RENEW/DOWNLOAD/USER_ADMIN等）
         * @param resourceId 资源ID（如图书ID）
         * @param keyword 搜索关键词
         * @param levelFilter 权限级别过滤（1-3，null表示全部）
         * @param adminCommand 管理员命令（用于用户管理）
         */
        void submit(int action, String resourceId, String keyword, Integer levelFilter, String adminCommand);
    }

    private static final String[] RESOURCE_IDS = {"1001", "1002", "2001", "2002", "3001", "3002"};  // 演示图书 ID
    private static final String[] LEVELS = {"全部等级", "Level 1", "Level 2", "Level 3"};           // 密级筛选

    /**
     * 构建业务面板
     * @param title 标题
     * @param description 说明文字
     * @param action 固定 action 码（QUERY/BORROW_APPLY 等）
     * @param defaultKeyword 默认关键字
     * @param withDownload 是否显示「电子资源下载」按钮
     * @param submitHandler 提交回调
     */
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

    /** 构建表单：资源 ID、关键字、等级筛选、提交按钮 */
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

    /** 将下拉框选项转为 levelFilter 整数（null=全部） */
    private static Integer parseLevelFilter(String selected) {
        return switch (selected == null ? "" : selected) {
            case "Level 1" -> 1;
            case "Level 2" -> 2;
            case "Level 3" -> 3;
            default -> null;
        };
    }
}
