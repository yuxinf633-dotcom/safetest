package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * Librarian workbench for borrow approval, return registration, reservations, and shelf management.
 */
public final class StaffWorkbenchPanel extends JPanel {

    public static final Color STAFF_ACCENT = new Color(0, 150, 136);

    public interface Actions {
        void refreshPendingList(int bookId);

        void approveOrder(long orderId);

        void rejectOrder(long orderId);

        void registerReturn(long orderId);

        void refreshReservations(int bookId);

        void allocateReservation(long reservationId);

        void shelfOn(int bookId);

        void shelfOff(int bookId);
    }

    private static final String ALL_BOOKS = "全部";
    private static final String[] BOOK_IDS = {ALL_BOOKS, "1001", "1002", "2001", "2002", "3001", "3002"};
    private static final String[] MANAGED_BOOK_IDS = {"1001", "1002", "2001", "2002", "3001", "3002"};

    private final JTextArea auditResult = new JTextArea();
    private final JTextArea reservationResult = new JTextArea();
    private final JTextArea shelfResult = new JTextArea();
    private final JComboBox<String> auditBookBox = new JComboBox<>(BOOK_IDS);
    private final JComboBox<String> reservationBookBox = new JComboBox<>(BOOK_IDS);
    private final JComboBox<String> shelfBookBox = new JComboBox<>(MANAGED_BOOK_IDS);
    private final JTextField orderIdField = new JTextField();
    private final JTextField returnOrderIdField = new JTextField();
    private final JTextField reservationIdField = new JTextField();

    public StaffWorkbenchPanel(Actions actions) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel intro = new JLabel("<html><b>馆员工作台</b>（Level 2）<br/>"
                + "借还审核 action=6，预约处理复用 action=6，上下架管理 action=7。</html>");
        intro.setFont(UiTheme.UI_FONT);
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("借阅审核", buildAuditTab(actions));
        tabs.addTab("预约处理", buildReservationTab(actions));
        tabs.addTab("上下架管理", buildShelfTab(actions));
        add(tabs, BorderLayout.CENTER);
    }

    private JPanel buildAuditTab(Actions actions) {
        JPanel tab = baseTab();
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = baseConstraints();

        addLabel(form, g, 0, "图书筛选");
        g.gridx = 1;
        g.weightx = 1;
        auditBookBox.setFont(UiTheme.UI_FONT);
        form.add(auditBookBox, g);

        addLabel(form, g, 1, "借阅单 ID");
        g.gridx = 1;
        orderIdField.setFont(UiTheme.UI_FONT);
        form.add(orderIdField, g);

        addLabel(form, g, 2, "归还单 ID");
        g.gridx = 1;
        returnOrderIdField.setFont(UiTheme.UI_FONT);
        form.add(returnOrderIdField, g);

        g.gridx = 0;
        g.gridy = 3;
        g.gridwidth = 2;
        g.weightx = 0;
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新待审核", () -> actions.refreshPendingList(selectedBookId(auditBookBox, true))));
        buttons.add(primaryButton("批准借阅单", () -> runWithOrderId(orderIdField, actions::approveOrder)));
        buttons.add(plainButton("拒绝借阅单", () -> runWithOrderId(orderIdField, actions::rejectOrder)));
        buttons.add(plainButton("登记归还", () -> runWithOrderId(returnOrderIdField, actions::registerReturn)));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);
        UiTheme.styleMonoArea(auditResult, 12);
        auditResult.setText("点击“刷新待审核”后，按列表中的 orderId 进行批准、拒绝或归还登记。");
        tab.add(wrapArea(auditResult, "处理结果 / 待审核借阅单", 260), BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildReservationTab(Actions actions) {
        JPanel tab = baseTab();
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = baseConstraints();

        addLabel(form, g, 0, "图书筛选");
        g.gridx = 1;
        g.weightx = 1;
        reservationBookBox.setFont(UiTheme.UI_FONT);
        form.add(reservationBookBox, g);

        addLabel(form, g, 1, "预约单 ID");
        g.gridx = 1;
        reservationIdField.setFont(UiTheme.UI_FONT);
        form.add(reservationIdField, g);

        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        g.weightx = 0;
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新预约", () -> actions.refreshReservations(selectedBookId(reservationBookBox, true))));
        buttons.add(primaryButton("分配预约", () -> runWithOrderId(reservationIdField, actions::allocateReservation)));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);
        UiTheme.styleMonoArea(reservationResult, 12);
        reservationResult.setText("点击“刷新预约”后，按列表中的 reservationId 分配预约。");
        tab.add(wrapArea(reservationResult, "处理结果 / 待处理预约", 240), BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildShelfTab(Actions actions) {
        JPanel tab = baseTab();
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = baseConstraints();

        addLabel(form, g, 0, "图书 ID");
        g.gridx = 1;
        g.weightx = 1;
        shelfBookBox.setFont(UiTheme.UI_FONT);
        form.add(shelfBookBox, g);

        g.gridx = 0;
        g.gridy = 1;
        g.gridwidth = 2;
        JPanel buttons = buttonRow();
        buttons.add(primaryButton("上架", () -> actions.shelfOn(selectedBookId(shelfBookBox, false))));
        buttons.add(plainButton("下架", () -> actions.shelfOff(selectedBookId(shelfBookBox, false))));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);
        UiTheme.styleMonoArea(shelfResult, 8);
        shelfResult.setText("上架或下架后会在这里显示结果。");
        tab.add(wrapArea(shelfResult, "操作结果", 200), BorderLayout.CENTER);
        return tab;
    }

    public void setAuditResult(String text) {
        setArea(auditResult, text);
    }

    public void setReservationResult(String text) {
        setArea(reservationResult, text);
    }

    public void setShelfResult(String text) {
        setArea(shelfResult, text);
    }

    private static JPanel baseTab() {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));
        return tab;
    }

    private static GridBagConstraints baseConstraints() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        return g;
    }

    private static void addLabel(JPanel form, GridBagConstraints g, int row, String text) {
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0;
        form.add(UiTheme.label(text), g);
    }

    private static JPanel buttonRow() {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        buttons.setOpaque(false);
        return buttons;
    }

    private static JButton plainButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JButton primaryButton(String text, Runnable action) {
        JButton b = plainButton(text, action);
        UiTheme.stylePrimary(b);
        b.setBackground(STAFF_ACCENT);
        return b;
    }

    private static JScrollPane wrapArea(JTextArea area, String title, int height) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(new TitledBorder(title));
        scroll.setPreferredSize(new Dimension(0, height));
        return scroll;
    }

    private static int selectedBookId(JComboBox<String> box, boolean allowAll) {
        String selected = (String) box.getSelectedItem();
        if (selected == null || selected.isBlank() || ALL_BOOKS.equals(selected)) {
            return allowAll ? 0 : -1;
        }
        try {
            return Integer.parseInt(selected.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void runWithOrderId(JTextField field, LongAction action) {
        try {
            long id = Long.parseLong(field.getText().trim());
            if (id <= 0) {
                throw new NumberFormatException("non-positive");
            }
            action.run(id);
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(field, "请输入有效的单据 ID", "提示", JOptionPane.WARNING_MESSAGE);
        }
    }

    private static void setArea(JTextArea area, String text) {
        SwingUtilities.invokeLater(() -> {
            area.setText(text == null || text.isBlank() ? "（无内容）" : text);
            area.setCaretPosition(0);
        });
    }

    @FunctionalInterface
    private interface LongAction {
        void run(long id);
    }
}
