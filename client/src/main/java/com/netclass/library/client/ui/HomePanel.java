package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.Map;

public final class HomePanel extends JPanel {

    public interface Navigator {
        void navigate(String module);
    }

    public HomePanel(Navigator navigator, Map<String, String> modules) {
        super(new BorderLayout(12, 12));
        setBorder(new EmptyBorder(16, 20, 16, 20));
        setBackground(Color.WHITE);

        JTextArea intro = new JTextArea("""
                欢迎使用智慧图书馆管理系统（Kerberos 安全架构）
                - 统一身份认证：登录时完成 AS；在 Kerberos 协议模块获取 TGT/ST
                - 分级资源：公开、内部、涉密图书按 userLevel 控制访问
                - 读者服务：查询、电子资源、借阅、预约、续借
                - 馆员服务：借还审核、上下架、违规登记
                - 管理员服务：用户权限、安全审计、票据策略

                建议流程：登录 -> Kerberos 协议模块执行 TGS -> 各业务模块发起 AP 请求
                """);
        intro.setEditable(false);
        intro.setLineWrap(true);
        intro.setWrapStyleWord(true);
        intro.setFont(UiTheme.UI_FONT);
        intro.setBackground(new Color(250, 251, 255));
        intro.setBorder(new EmptyBorder(12, 12, 12, 12));
        add(intro, BorderLayout.NORTH);

        JPanel quick = new JPanel(new GridLayout(2, 3, 12, 12));
        quick.setOpaque(false);
        quick.setBorder(new EmptyBorder(16, 0, 0, 0));
        modules.forEach((label, module) -> quick.add(quickButton(label, module, navigator)));
        add(quick, BorderLayout.CENTER);
    }

    private JButton quickButton(String text, String module, Navigator navigator) {
        JButton b = new JButton(text);
        UiTheme.stylePrimary(b);
        b.addActionListener(e -> navigator.navigate(module));
        return b;
    }
}
