package com.netclass.library.client.ui;

import com.netclass.library.client.app.ClientModules;
import com.netclass.library.client.app.ClientUiContext;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * 主界面外壳：顶栏、侧边导航、模块容器。
 */
public final class MainShellBuilder {

    private final ClientUiContext ctx;
    private final Runnable onLogout;

    public MainShellBuilder(ClientUiContext ctx, Runnable onLogout) {
        this.ctx = ctx;
        this.onLogout = onLogout;
    }

    public JPanel buildMainShell() {
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(UiTheme.PAGE_BG);
        shell.add(buildMainHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(10, 10, 10, 10));
        body.add(buildSidebar(), BorderLayout.WEST);
        body.add(buildModuleContentShell(), BorderLayout.CENTER);
        shell.add(body, BorderLayout.CENTER);
        return shell;
    }

    public void buildModulePanels() {
        ctx.modulePanel.add(new HomePanel(), ClientModules.HOME);
        ctx.modulePanel.add(ctx.libraryManagePanel, ClientModules.LIBRARY);
        ctx.modulePanel.add(ctx.staffWorkbenchPanel, ClientModules.STAFF);
        ctx.modulePanel.add(ctx.adminWorkbenchPanel, ClientModules.ADMIN);
        ctx.modulePanel.add(ctx.tracePanel, ClientModules.KERBEROS);
    }

    private JPanel buildMainHeader() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.PANEL_LINE),
                new EmptyBorder(10, 16, 10, 16)));

        JLabel title = new JLabel("图书馆管理系统");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(title);
        ctx.roleLabel.setForeground(UiTheme.ACCENT.darker());
        ctx.roleLabel.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        left.add(ctx.roleLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        ctx.statusBar.setFont(UiTheme.UI_FONT);
        right.add(ctx.statusBar);
        JButton logout = new JButton("退出登录");
        UiTheme.stylePrimary(logout);
        logout.addActionListener(e -> onLogout.run());
        right.add(logout);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildSidebar() {
        ctx.navPanel.setLayout(new BoxLayout(ctx.navPanel, BoxLayout.Y_AXIS));
        ctx.navPanel.setOpaque(true);
        ctx.navPanel.setBackground(Color.WHITE);
        ctx.navPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(8, 6, 8, 6)));
        ctx.navPanel.setPreferredSize(new Dimension(188, 0));

        addNav("首页", ClientModules.HOME, 1);
        addNav("图书管理", ClientModules.LIBRARY, 1);
        addNav("馆员工作台", ClientModules.STAFF, 2);
        addNav("系统管理", ClientModules.ADMIN, 3);
        ctx.navPanel.add(Box.createVerticalGlue());
        addNav("Kerberos 协议", ClientModules.KERBEROS, 1);
        return ctx.navPanel;
    }

    private void addNav(String text, String module, int minLevel) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setFont(UiTheme.UI_FONT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBackground(Color.WHITE);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.putClientProperty("module", module);
        b.putClientProperty("minLevel", minLevel);
        b.addActionListener(e -> {
            if (ctx.loggedInUserLevel < minLevel) {
                JOptionPane.showMessageDialog(ctx.frame,
                        "当前角色无权访问「" + text + "」",
                        "权限不足", JOptionPane.WARNING_MESSAGE);
                return;
            }
            selectNav(b, module, text);
        });
        ctx.navButtons.put(module, b);
        ctx.navPanel.add(b);
        ctx.navPanel.add(Box.createVerticalStrut(4));
    }

    private void selectNav(JButton btn, String module, String title) {
        if (ctx.activeNav != null) {
            ctx.activeNav.setBackground(Color.WHITE);
            ctx.activeNav.setFont(UiTheme.UI_FONT);
        }
        ctx.activeNav = btn;
        btn.setBackground(UiTheme.ACCENT_SOFT);
        btn.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        ctx.moduleTitleLabel.setText(title);
        ctx.moduleCards.show(ctx.modulePanel, module);
    }

    private JPanel buildModuleContentShell() {
        JPanel shell = new JPanel(new BorderLayout(8, 8));
        shell.setOpaque(false);
        ctx.moduleTitleLabel.setFont(UiTheme.SECTION_TITLE_FONT);
        ctx.moduleTitleLabel.setBorder(new EmptyBorder(4, 8, 0, 8));
        shell.add(ctx.moduleTitleLabel, BorderLayout.NORTH);
        ctx.modulePanel.setOpaque(true);
        ctx.modulePanel.setBackground(Color.WHITE);
        ctx.modulePanel.setBorder(BorderFactory.createLineBorder(UiTheme.PANEL_LINE));
        shell.add(ctx.modulePanel, BorderLayout.CENTER);
        return shell;
    }
}
