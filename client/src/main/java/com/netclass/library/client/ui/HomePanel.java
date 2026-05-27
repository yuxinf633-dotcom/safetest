/**
 * HomePanel - 登录后首页
 *
 * 功能：
 * 1. 展示欢迎横幅与系统简介
 * 2. 按角色说明各模块入口（读者 / 馆员 / 管理员）
 * 3. 给出 Kerberos 六步操作建议流程
 *
 * 说明：纯展示面板，无业务按钮；实际操作通过左侧导航进入各模块
 */
package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * 登录后首页：欢迎说明与使用指引（无快捷按钮）
 */
public final class HomePanel extends JPanel {

    /** 构建首页：顶部横幅 + 功能卡片 + 操作流程 */
    public HomePanel() {
        super(new BorderLayout(0, 0));
        setBackground(UiTheme.PAGE_BG);
        setBorder(new EmptyBorder(20, 24, 24, 24));
        add(buildHero(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
    }

    /** 顶部渐变横幅（标题 + 副标题） */
    private JPanel buildHero() {
        JPanel hero = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                GradientPaint gp = new GradientPaint(
                        0, 0, UiTheme.ACCENT,
                        getWidth(), getHeight(), new Color(72, 130, 255));
                g2.setPaint(gp);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g2.dispose();
            }
        };
        hero.setOpaque(false);
        hero.setBorder(new EmptyBorder(28, 32, 28, 32));
        hero.setPreferredSize(new Dimension(0, 140));

        JLabel title = new JLabel("欢迎使用智慧图书馆管理系统");
        title.setFont(UiTheme.HOME_TITLE_FONT);
        title.setForeground(Color.WHITE);

        JLabel subtitle = new JLabel("Kerberos 统一身份认证 · 分级资源访问 · 安全业务通道");
        subtitle.setFont(UiTheme.HOME_SUBTITLE_FONT);
        subtitle.setForeground(new Color(230, 238, 255));
        subtitle.setBorder(new EmptyBorder(10, 0, 0, 0));

        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        text.add(title);
        text.add(subtitle);
        hero.add(text, BorderLayout.CENTER);
        return hero;
    }

    /** 主体：读者 / 馆员 / 管理员功能卡片 + 操作流程 */
    private JScrollPane buildContent() {
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(20, 0, 0, 0));

        body.add(featureCard("读者服务", UiTheme.ACCENT,
                "图书管理：查询、电子资源下载、借阅申请、预约、续借",
                "左侧导航进入「图书管理」，各功能在标签页中操作"));
        body.add(Box.createVerticalStrut(14));
        body.add(featureCard("馆员服务", new Color(0, 150, 136),
                "借还审核、上下架管理、违规登记",
                "需馆员角色（Level 2）—「馆员工作台」"));
        body.add(Box.createVerticalStrut(14));
        body.add(featureCard("系统管理", new Color(123, 97, 200),
                "用户权限、安全审计、票据策略",
                "需管理员角色（Level 3）—「系统管理」"));
        body.add(Box.createVerticalStrut(18));
        body.add(flowCard());

        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(null);
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        scroll.setBackground(UiTheme.PAGE_BG);
        return scroll;
    }

    /** 单个功能说明卡片 */
    private JPanel featureCard(String title, Color accent, String summary, String hint) {
        JPanel card = new JPanel(new BorderLayout(12, 8));
        card.setOpaque(true);
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 5, 0, 0, accent),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                        new EmptyBorder(16, 20, 16, 20))));

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(UiTheme.SECTION_TITLE_FONT);
        titleLabel.setForeground(accent.darker());

        JLabel summaryLabel = new JLabel("<html>" + summary + "</html>");
        summaryLabel.setFont(UiTheme.HOME_BODY_FONT);
        summaryLabel.setForeground(new Color(45, 55, 72));
        summaryLabel.setBorder(new EmptyBorder(8, 0, 0, 0));

        JLabel hintLabel = new JLabel(hint);
        hintLabel.setFont(UiTheme.UI_FONT);
        hintLabel.setForeground(new Color(100, 110, 128));
        hintLabel.setBorder(new EmptyBorder(6, 0, 0, 0));

        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        text.add(titleLabel);
        text.add(summaryLabel);
        text.add(hintLabel);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    /** Kerberos 建议操作流程（AS → TGS → AP） */
    private JPanel flowCard() {
        JPanel card = new JPanel(new BorderLayout());
        card.setOpaque(true);
        card.setBackground(UiTheme.ACCENT_SOFT);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(180, 200, 255)),
                new EmptyBorder(18, 22, 18, 22)));

        JLabel title = new JLabel("建议操作流程");
        title.setFont(UiTheme.SECTION_TITLE_FONT);
        title.setForeground(UiTheme.ACCENT.darker());

        JTextArea steps = new JTextArea("""
                1. 登录账号，完成 AS 获取 TGT
                2. 打开「Kerberos 协议」模块，执行 TGS 获取 ST（业务前必做）
                3. 在「图书管理」等业务模块发起 AP 请求
                4. 馆员 / 管理员按角色使用对应工作台
                """);
        steps.setEditable(false);
        steps.setOpaque(false);
        steps.setFont(UiTheme.HOME_BODY_FONT);
        steps.setForeground(new Color(35, 48, 75));
        steps.setBorder(new EmptyBorder(10, 0, 0, 0));

        JPanel inner = new JPanel();
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setOpaque(false);
        inner.add(title);
        inner.add(steps);
        card.add(inner, BorderLayout.CENTER);
        return card;
    }
}
