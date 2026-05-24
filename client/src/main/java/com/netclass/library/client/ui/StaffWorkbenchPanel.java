package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Librarian workbench for borrow approval, return registration, reservations, and shelf management.
 */
public final class StaffWorkbenchPanel extends JPanel {

    public static final Color STAFF_ACCENT = new Color(0, 150, 136);

    public record ShelfBookRow(int bookId, String title, boolean onShelf, String detail) {
    }

    public interface Actions {
        void refreshPendingList(int bookId);

        void refreshReturnList(int bookId);

        void approveOrder(long orderId);

        void rejectOrder(long orderId);

        void registerReturn(long orderId);

        void queryBorrowOrder(long orderId);

        void queryReturnOrder(long orderId);

        void refreshReservations(int bookId);

        void allocateReservation(long reservationId);

        void refreshAllBooks();

        void shelfOn(int bookId);

        void shelfOff(int bookId);
    }

    private static final String ALL_BOOKS = "全部";
    private static final String[] BOOK_IDS = {ALL_BOOKS, "1001", "1002", "2001", "2002", "3001", "3002"};

    private final JTextArea pendingResult = new JTextArea();
    private final JTextArea returnResult = new JTextArea();
    private final JTextArea reservationResult = new JTextArea();
    private final JTextArea shelfOpResult = new JTextArea();
    private final JPanel shelfBookListPanel = new JPanel();
    private final JComboBox<String> auditBookBox = new JComboBox<>(BOOK_IDS);
    private final JComboBox<String> reservationBookBox = new JComboBox<>(BOOK_IDS);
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
        form.add(fieldWithQueryButton(orderIdField, () -> runWithOrderId(orderIdField, actions::queryBorrowOrder)), g);

        addLabel(form, g, 2, "归还单 ID");
        g.gridx = 1;
        returnOrderIdField.setFont(UiTheme.UI_FONT);
        form.add(fieldWithQueryButton(returnOrderIdField, () -> runWithOrderId(returnOrderIdField, actions::queryReturnOrder)), g);

        g.gridx = 0;
        g.gridy = 3;
        g.gridwidth = 2;
        g.weightx = 0;
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新待审核", () -> actions.refreshPendingList(selectedBookId(auditBookBox))));
        buttons.add(plainButton("刷新待归还", () -> actions.refreshReturnList(selectedBookId(auditBookBox))));
        buttons.add(primaryButton("批准借阅单", () -> runWithOrderId(orderIdField, actions::approveOrder)));
        buttons.add(plainButton("拒绝借阅单", () -> runWithOrderId(orderIdField, actions::rejectOrder)));
        buttons.add(plainButton("登记归还", () -> runWithOrderId(returnOrderIdField, actions::registerReturn)));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);

        UiTheme.styleMonoArea(pendingResult, 10);
        pendingResult.setText("点击「刷新待审核」查看 PENDING 借阅单。");
        UiTheme.styleMonoArea(returnResult, 10);
        returnResult.setText("点击「刷新待归还」查看 BORROWED/OVERDUE 借阅单。");

        JPanel lists = new JPanel(new GridLayout(1, 2, 8, 0));
        lists.setOpaque(false);
        lists.add(wrapArea(pendingResult, "待审核借阅单", 220));
        lists.add(wrapArea(returnResult, "待归还（在借）", 220));
        tab.add(lists, BorderLayout.CENTER);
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
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新预约", () -> actions.refreshReservations(selectedBookId(reservationBookBox))));
        buttons.add(primaryButton("分配预约", () -> runWithOrderId(reservationIdField, actions::allocateReservation)));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);
        UiTheme.styleMonoArea(reservationResult, 12);
        reservationResult.setText("点击「刷新预约」后，按列表中的 reservationId 分配预约。");
        tab.add(wrapArea(reservationResult, "处理结果 / 待处理预约", 240), BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildShelfTab(Actions actions) {
        JPanel tab = baseTab();

        JPanel top = new JPanel(new BorderLayout(8, 8));
        top.setOpaque(false);
        JLabel hint = new JLabel("展示全部图书（含已下架），可逐本快捷上架/下架。");
        hint.setFont(UiTheme.UI_FONT);
        hint.setForeground(new Color(90, 100, 115));
        top.add(hint, BorderLayout.NORTH);

        JPanel buttons = buttonRow();
        buttons.add(primaryButton("刷新全部图书", actions::refreshAllBooks));
        top.add(buttons, BorderLayout.SOUTH);
        tab.add(top, BorderLayout.NORTH);

        shelfBookListPanel.setLayout(new BoxLayout(shelfBookListPanel, BoxLayout.Y_AXIS));
        shelfBookListPanel.setBackground(Color.WHITE);
        JScrollPane catalogScroll = new JScrollPane(shelfBookListPanel);
        catalogScroll.setBorder(new TitledBorder("全部图书"));
        catalogScroll.setPreferredSize(new Dimension(0, 320));
        tab.add(catalogScroll, BorderLayout.CENTER);

        UiTheme.styleMonoArea(shelfOpResult, 6);
        shelfOpResult.setText("上下架操作结果将显示在下方。");
        tab.add(wrapArea(shelfOpResult, "最近操作", 80), BorderLayout.SOUTH);
        return tab;
    }

    public void setPendingAuditResult(String text) {
        setArea(pendingResult, text);
    }

    public void setReturnAuditResult(String text) {
        setArea(returnResult, text);
    }

    /** @deprecated use {@link #setPendingAuditResult} */
    public void setAuditResult(String text) {
        setPendingAuditResult(text);
    }

    public void setReservationResult(String text) {
        setArea(reservationResult, text);
    }

    public void setShelfResult(String text) {
        setArea(shelfOpResult, text);
    }

    public void setShelfBooks(List<ShelfBookRow> books, Actions actions) {
        SwingUtilities.invokeLater(() -> {
            shelfBookListPanel.removeAll();
            if (books == null || books.isEmpty()) {
                shelfBookListPanel.add(new JLabel("（暂无图书，请点击「刷新全部图书」）"));
            } else {
                for (ShelfBookRow book : books) {
                    shelfBookListPanel.add(buildShelfRow(book, actions));
                    shelfBookListPanel.add(Box.createVerticalStrut(4));
                }
            }
            shelfBookListPanel.revalidate();
            shelfBookListPanel.repaint();
        });
    }

    private JPanel buildShelfRow(ShelfBookRow book, Actions actions) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(true);
        row.setBackground(new Color(248, 250, 252));
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(8, 10, 8, 10)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

        String status = book.onShelf() ? "在架" : "下架";
        JLabel label = new JLabel("<html><b>" + book.bookId() + "</b> · " + book.title()
                + " <span style='color:#666'>[" + status + "]</span>"
                + (book.detail() == null || book.detail().isBlank() ? "" : " · " + book.detail())
                + "</html>");
        label.setFont(UiTheme.UI_FONT);
        row.add(label, BorderLayout.CENTER);

        JPanel ops = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        ops.setOpaque(false);
        if (book.onShelf()) {
            JButton off = plainButton("下架", () -> actions.shelfOff(book.bookId()));
            off.setForeground(new Color(180, 60, 40));
            ops.add(off);
        } else {
            JButton on = primaryButton("上架", () -> actions.shelfOn(book.bookId()));
            ops.add(on);
        }
        row.add(ops, BorderLayout.EAST);
        return row;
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

    private static JPanel fieldWithQueryButton(JTextField field, Runnable queryAction) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(field, BorderLayout.CENTER);
        JButton query = plainButton("查询", queryAction);
        row.add(query, BorderLayout.EAST);
        return row;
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

    private static int selectedBookId(JComboBox<String> box) {
        String selected = (String) box.getSelectedItem();
        if (selected == null || selected.isBlank() || ALL_BOOKS.equals(selected)) {
            return 0;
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

    public static List<ShelfBookRow> parseShelfBooks(List<String> lines) {
        List<ShelfBookRow> rows = new ArrayList<>();
        if (lines == null) {
            return rows;
        }
        for (String line : lines) {
            if (line == null || line.isBlank() || line.startsWith("(")) {
                continue;
            }
            String[] parts = line.split("\\|");
            if (parts.length < 4) {
                continue;
            }
            try {
                int bookId = Integer.parseInt(parts[0].trim());
                String title = parts[1].trim();
                boolean onShelf = parts[3].trim().contains("在架");
                String detail = parts.length > 4 ? parts[4].trim() : "";
                rows.add(new ShelfBookRow(bookId, title, onShelf, detail));
            } catch (NumberFormatException ignored) {
            }
        }
        return rows;
    }

    public static String formatResultLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "（无内容）";
        }
        return String.join("\n", lines);
    }

    @FunctionalInterface
    private interface LongAction {
        void run(long id);
    }
}
