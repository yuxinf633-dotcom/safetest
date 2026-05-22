package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * 馆员工作台：借还审核、上下架管理。
 */
public final class StaffWorkbenchPanel extends JPanel {

    public static final Color STAFF_ACCENT = new Color(0, 150, 136);

    public interface Actions {
        /** 仅刷新待审核列表，不批准、不归还。bookId=0 表示全部。 */
        void refreshPendingList(int bookId);

        /** 批准待审借阅；bookId=0 表示批准全部待审。 */
        void approvePending(int bookId);

        /** 登记指定图书归还。 */
        void registerReturn(int bookId);

        void shelfOn(int bookId);

        void shelfOff(int bookId);
    }

    private static final String[] BOOK_IDS = {"全部", "1001", "1002", "2001", "2002", "3001", "3002"};

    private final JTextArea auditResult = new JTextArea();
    private final JTextArea shelfResult = new JTextArea();
    private final JComboBox<String> auditBookBox = new JComboBox<>(BOOK_IDS);
    private final JComboBox<String> shelfBookBox = new JComboBox<>(new String[]{"1001", "1002", "2001", "2002", "3001", "3002"});

    public StaffWorkbenchPanel(Actions actions) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel intro = new JLabel("<html><b>馆员工作台</b>（需 Level 2 馆员角色）<br/>"
                + "借还审核 action=6 · 上下架管理 action=7 · 请先完成 Kerberos TGS</html>");
        intro.setFont(UiTheme.UI_FONT);
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("借还审核", buildAuditTab(actions));
        tabs.addTab("上下架管理", buildShelfTab(actions));
        add(tabs, BorderLayout.CENTER);
    }

    private JPanel buildAuditTab(Actions actions) {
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
        form.add(UiTheme.label("图书 ID"), g);
        g.gridx = 1;
        g.weightx = 1;
        auditBookBox.setFont(UiTheme.UI_FONT);
        form.add(auditBookBox, g);

        g.gridx = 0;
        g.gridy = 1;
        g.gridwidth = 2;
        g.weightx = 0;
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(staffButton("刷新待审核列表", actions::refreshPendingList, auditBookBox, true));
        buttons.add(staffButton("批准待审借阅", actions::approvePending, auditBookBox, true));
        buttons.add(staffButton("登记归还", actions::registerReturn, auditBookBox, false));
        buttons.add(staffPrimaryButton("批准全部待审", () -> actions.approvePending(0)));
        form.add(buttons, g);

        JLabel tip = new JLabel("<html>说明：选「全部」刷新全部待审；批准/归还需指定图书 ID。</html>");
        tip.setFont(UiTheme.UI_FONT);
        tip.setForeground(new Color(100, 110, 128));
        g.gridy = 2;
        form.add(tip, g);

        tab.add(form, BorderLayout.NORTH);

        UiTheme.styleMonoArea(auditResult, 12);
        auditResult.setText("（点击「刷新待审核列表」查看待处理借阅单）");
        JScrollPane scroll = new JScrollPane(auditResult);
        scroll.setBorder(new TitledBorder("处理结果 / 待审核列表"));
        scroll.setPreferredSize(new Dimension(0, 240));
        tab.add(scroll, BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildShelfTab(Actions actions) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0;
        g.gridy = 0;
        form.add(UiTheme.label("图书 ID"), g);
        g.gridx = 1;
        g.weightx = 1;
        shelfBookBox.setFont(UiTheme.UI_FONT);
        form.add(shelfBookBox, g);

        g.gridx = 0;
        g.gridy = 1;
        g.gridwidth = 2;
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(staffButton("上架", actions::shelfOn, shelfBookBox, false));
        buttons.add(staffButton("下架", actions::shelfOff, shelfBookBox, false));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);

        UiTheme.styleMonoArea(shelfResult, 8);
        shelfResult.setText("（上架/下架后在此显示结果）");
        JScrollPane scroll = new JScrollPane(shelfResult);
        scroll.setBorder(new TitledBorder("操作结果"));
        scroll.setPreferredSize(new Dimension(0, 200));
        tab.add(scroll, BorderLayout.CENTER);
        return tab;
    }

    private static JButton staffButton(String text, BookAction action, JComboBox<String> box, boolean allowAll) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        b.addActionListener(e -> {
            int bookId = parseBookId((String) box.getSelectedItem(), allowAll);
            if (bookId < 0) {
                JOptionPane.showMessageDialog(b, "请选择图书 ID", "提示", JOptionPane.WARNING_MESSAGE);
                return;
            }
            action.run(bookId);
        });
        return b;
    }

    private static JButton staffPrimaryButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        UiTheme.stylePrimary(b);
        b.setBackground(STAFF_ACCENT);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static int parseBookId(String selected, boolean allowAll) {
        if (selected == null || selected.isBlank() || "全部".equals(selected)) {
            return allowAll ? 0 : -1;
        }
        try {
            return Integer.parseInt(selected.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public void setAuditResult(String text) {
        SwingUtilities.invokeLater(() -> {
            auditResult.setText(text == null || text.isBlank() ? "（无内容）" : text);
            auditResult.setCaretPosition(0);
        });
    }

    public void setShelfResult(String text) {
        SwingUtilities.invokeLater(() -> {
            shelfResult.setText(text == null || text.isBlank() ? "（无内容）" : text);
            shelfResult.setCaretPosition(0);
        });
    }

    @FunctionalInterface
    private interface BookAction {
        void run(int bookId);
    }
}
