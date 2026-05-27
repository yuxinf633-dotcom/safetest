/**
 * StaffWorkbenchPanel - 馆员工作台面板
 * 
 * 功能模块：
 * 1. 借阅审核 - 批准/拒绝读者的借阅申请
 * 2. 归还登记 - 处理图书归还
 * 3. 预约处理 - 管理图书预约和分配
 * 4. 上下架管理 - 图书的上架/下架操作
 * 
 * 权限要求：Level 2（图书馆馆员）及以上
 */
package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 馆员工作台面板（final类表示不可继承）
 * 为图书馆工作人员提供日常管理功能
 */
public final class StaffWorkbenchPanel extends JPanel {
    public static final Color STAFF_ACCENT = new Color(0, 150, 136);

    /**
     * 图书行数据记录类
     * 用于上下架管理模块的图书列表显示
     * 
     * @param bookId 图书ID
     * @param title 图书标题
     * @param onShelf 是否在架（true=在架，false=已下架）
     * @param detail 详细信息（作者、出版社等）
     */
    public record ShelfBookRow(int bookId, String title, boolean onShelf, String detail) {
    }
    
    //馆员操作接口 - 定义所有馆员可以执行的操作
    public interface Actions {
        // 借阅审核相关
        void refreshPendingList(int bookId);      // 刷新待审核借阅列表
        void refreshReturnList(int bookId);       // 刷新待归还列表
        void approveOrder(long orderId);          // 批准借阅订单
        void rejectOrder(long orderId);           // 拒绝借阅订单
        void registerReturn(long orderId);        // 登记图书归还
        void queryBorrowOrder(long orderId);      // 查询借阅订单详情
        void queryReturnOrder(long orderId);      // 查询归还订单详情
        
        // 预约管理相关
        void refreshReservations(int bookId);     // 刷新图书预约列表
        void allocateReservation(long reservationId);  // 分配预约图书
        
        // 上下架管理相关
        void refreshAllBooks();                   // 刷新全部图书列表
        void shelfOn(int bookId);                 // 图书上架
        void shelfOff(int bookId);                // 图书下架
    }

    // UI常量
    private static final String ALL_BOOKS = "全部";  // 全部图书选项
    private static final String[] BOOK_IDS = {ALL_BOOKS, "1001", "1002", "2001", "2002", "3001", "3002"};

    // 结果显示区域
    private final JTextArea pendingResult = new JTextArea();      // 待审核结果显示
    private final JTextArea returnResult = new JTextArea();       // 待归还结果显示
    private final JTextArea reservationResult = new JTextArea();  // 预约结果显示
    private final JTextArea shelfOpResult = new JTextArea();      // 上下架操作结果
    
    // 图书列表面板
    private final JPanel shelfBookListPanel = new JPanel();       // 全部图书列表容器
    
    // 输入组件
    private final JComboBox<String> auditBookBox = new JComboBox<>(BOOK_IDS);      // 借阅审核-图书筛选
    private final JComboBox<String> reservationBookBox = new JComboBox<>(BOOK_IDS); // 预约处理-图书筛选
    private final JTextField orderIdField = new JTextField();      // 借阅单ID输入
    private final JTextField returnOrderIdField = new JTextField(); // 归还单ID输入
    private final JTextField reservationIdField = new JTextField(); // 预约单ID输入

    /**
     * 构造函数 - 构建馆员工作台
     * @param actions 操作接口实现（由ClientUI提供）
     */
    public StaffWorkbenchPanel(Actions actions) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        // 顶部说明区域
        JLabel intro = new JLabel("<html><b>馆员工作台</b>（Level 2）<br/>"
                + "借还审核 action=6，预约处理复用 action=6，上下架管理 action=7。</html>");
        intro.setFont(UiTheme.UI_FONT);
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        // 标签页容器
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("借阅审核", buildAuditTab(actions));      // 标签页1：借阅审核
        tabs.addTab("预约处理", buildReservationTab(actions)); // 标签页2：预约处理
        tabs.addTab("上下架管理", buildShelfTab(actions));     // 标签页3：上下架管理
        add(tabs, BorderLayout.CENTER);
    }

    /**
     * 构建借阅审核标签页
     * 功能：查看待审核/待归还列表，批准/拒绝借阅，登记归还
     */
    private JPanel buildAuditTab(Actions actions) {
        JPanel tab = baseTab();  // 基础面板
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = baseConstraints();

        // 第0行：图书筛选下拉框
        addLabel(form, g, 0, "图书筛选");
        g.gridx = 1;
        g.weightx = 1;
        auditBookBox.setFont(UiTheme.UI_FONT);
        form.add(auditBookBox, g);

        // 第1行：借阅单ID输入框（带查询按钮）
        addLabel(form, g, 1, "借阅单 ID");
        g.gridx = 1;
        orderIdField.setFont(UiTheme.UI_FONT);
        form.add(fieldWithQueryButton(orderIdField, () -> runWithOrderId(orderIdField, actions::queryBorrowOrder)), g);

        // 第2行：归还单ID输入框（带查询按钮）
        addLabel(form, g, 2, "归还单 ID");
        g.gridx = 1;
        returnOrderIdField.setFont(UiTheme.UI_FONT);
        form.add(fieldWithQueryButton(returnOrderIdField, () -> runWithOrderId(returnOrderIdField, actions::queryReturnOrder)), g);

        // 第3行：操作按钮组
        g.gridx = 0;
        g.gridy = 3;
        g.gridwidth = 2;
        g.weightx = 0;
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新待审核", () -> actions.refreshPendingList(selectedBookId(auditBookBox))));
        buttons.add(plainButton("刷新待归还", () -> actions.refreshReturnList(selectedBookId(auditBookBox))));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);

        // 结果显示区域（两列布局）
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

    /**
     * 构建预约处理标签页
     * 功能：查看图书预约列表，分配预约给读者
     */
    private JPanel buildReservationTab(Actions actions) {
        JPanel tab = baseTab();
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints g = baseConstraints();

        // 第0行：图书筛选
        addLabel(form, g, 0, "图书筛选");
        g.gridx = 1;
        g.weightx = 1;
        reservationBookBox.setFont(UiTheme.UI_FONT);
        form.add(reservationBookBox, g);

        // 第1行：预约单ID输入
        addLabel(form, g, 1, "预约单 ID");
        g.gridx = 1;
        reservationIdField.setFont(UiTheme.UI_FONT);
        form.add(reservationIdField, g);

        // 第2行：操作按钮
        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 2;
        JPanel buttons = buttonRow();
        buttons.add(plainButton("刷新预约", () -> actions.refreshReservations(selectedBookId(reservationBookBox))));
        buttons.add(primaryButton("分配预约", () -> runWithOrderId(reservationIdField, actions::allocateReservation)));
        form.add(buttons, g);

        tab.add(form, BorderLayout.NORTH);
        
        // 结果显示区域
        UiTheme.styleMonoArea(reservationResult, 12);
        reservationResult.setText("点击「刷新预约」后，按列表中的 reservationId 分配预约。");
        tab.add(wrapArea(reservationResult, "处理结果 / 待处理预约", 240), BorderLayout.CENTER);
        return tab;
    }

    /**
     * 构建上下架管理标签页
     * 功能：查看全部图书，执行上架/下架操作
     */
    private JPanel buildShelfTab(Actions actions) {
        JPanel tab = baseTab();

        // 顶部区域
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

        // 图书列表区域
        shelfBookListPanel.setLayout(new BoxLayout(shelfBookListPanel, BoxLayout.Y_AXIS));
        shelfBookListPanel.setBackground(Color.WHITE);
        JScrollPane catalogScroll = new JScrollPane(shelfBookListPanel);
        catalogScroll.setBorder(new TitledBorder("全部图书"));
        catalogScroll.setPreferredSize(new Dimension(0, 320));
        tab.add(catalogScroll, BorderLayout.CENTER);

        // 操作结果显示区域
        UiTheme.styleMonoArea(shelfOpResult, 6);
        shelfOpResult.setText("上下架操作结果将显示在下方。");
        tab.add(wrapArea(shelfOpResult, "最近操作", 80), BorderLayout.SOUTH);
        return tab;
    }

    /**
     * 设置待审核借阅单显示结果
     */
    public void setPendingAuditResult(String text) {
        setArea(pendingResult, text);
    }

    /** @deprecated use {@link #setPendingAuditResult} */
    public void setAuditResult(String text) {
        setPendingAuditResult(text);
    }

    /**
     * 设置待归还借阅单显示结果
     */
    public void setReturnAuditResult(String text) {
        setArea(returnResult, text);
    }

    /**
     * 设置预约结果显示
     */
    public void setReservationResult(String text) {
        setArea(reservationResult, text);
    }

    /**
     * 设置上下架操作结果显示
     */
    public void setShelfResult(String text) {
        setArea(shelfOpResult, text);
    }

    /**
     * 设置全部图书列表（用于上下架管理）
     * @param books 图书列表
     * @param actions 操作接口（用于上架/下架回调）
     */
    public void setShelfBooks(List<ShelfBookRow> books, Actions actions) {
        SwingUtilities.invokeLater(() -> {
            shelfBookListPanel.removeAll();  // 清空现有列表
            
            if (books == null || books.isEmpty()) {
                shelfBookListPanel.add(new JLabel("（暂无图书，请点击「刷新全部图书」）"));
            } else {
                // 为每本图书创建一行
                for (ShelfBookRow book : books) {
                    shelfBookListPanel.add(buildShelfRow(book, actions));
                    shelfBookListPanel.add(Box.createVerticalStrut(4));  // 行间距
                }
            }
            shelfBookListPanel.revalidate();  // 刷新布局
            shelfBookListPanel.repaint();     // 重绘
        });
    }

    /**
     * 构建单行图书显示（用于上下架列表）
     * @param book 图书数据
     * @param actions 操作接口
     * @return 图书行面板
     */
    private JPanel buildShelfRow(ShelfBookRow book, Actions actions) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(true);
        row.setBackground(new Color(248, 250, 252));  // 浅灰背景
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(8, 10, 8, 10)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

        // 图书信息标签
        String status = book.onShelf() ? "在架" : "下架";
        JLabel label = new JLabel("<html><b>" + book.bookId() + "</b> · " + book.title()
                + " <span style='color:#666'>[" + status + "]</span>"
                + (book.detail() == null || book.detail().isBlank() ? "" : " · " + book.detail())
                + "</html>");
        label.setFont(UiTheme.UI_FONT);
        row.add(label, BorderLayout.CENTER);

        // 操作按钮（根据状态显示上架或下架）
        JPanel ops = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        ops.setOpaque(false);
        if (book.onShelf()) {
            // 在架图书：显示下架按钮
            JButton off = plainButton("下架", () -> actions.shelfOff(book.bookId()));
            off.setForeground(new Color(180, 60, 40));
            ops.add(off);
        } else {
            // 下架图书：显示上架按钮
            JButton on = primaryButton("上架", () -> actions.shelfOn(book.bookId()));
            ops.add(on);
        }
        row.add(ops, BorderLayout.EAST);
        return row;
    }


    /**
     * 创建基础面板
     */
    private static JPanel baseTab() {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));
        return tab;
    }

    /**
     * 创建GridBagLayout基础约束
     */
    private static GridBagConstraints baseConstraints() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        return g;
    }

    /**
     * 添加标签到表单
     */
    private static void addLabel(JPanel form, GridBagConstraints g, int row, String text) {
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0;
        form.add(UiTheme.label(text), g);
    }

    /**
     * 创建带查询按钮的输入框组件
     */
    private static JPanel fieldWithQueryButton(JTextField field, Runnable queryAction) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(field, BorderLayout.CENTER);
        JButton query = plainButton("查询", queryAction);
        row.add(query, BorderLayout.EAST);
        return row;
    }

    /**
     * 创建按钮行容器
     */
    private static JPanel buttonRow() {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        buttons.setOpaque(false);
        return buttons;
    }

    /**
     * 创建普通按钮
     */
    private static JButton plainButton(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setFont(UiTheme.UI_FONT);
        b.addActionListener(e -> action.run());
        return b;
    }

    /**
     * 创建主按钮（带主题色）
     */
    private static JButton primaryButton(String text, Runnable action) {
        JButton b = plainButton(text, action);
        UiTheme.stylePrimary(b);
        b.setBackground(STAFF_ACCENT);
        return b;
    }

    /**
     * 将文本区域包装为带标题的滚动面板
     */
    private static JScrollPane wrapArea(JTextArea area, String title, int height) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(new TitledBorder(title));
        scroll.setPreferredSize(new Dimension(0, height));
        return scroll;
    }

    /**
     * 获取选中的图书ID
     * @return 图书ID，如果是"全部"或无效则返回0
     */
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

    /**
     * 执行带订单ID的操作（带输入验证）
     */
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

    /**
     * 设置文本区域内容（线程安全）
     */
    private static void setArea(JTextArea area, String text) {
        SwingUtilities.invokeLater(() -> {
            area.setText(text == null || text.isBlank() ? "（无内容）" : text);
            area.setCaretPosition(0);  // 滚动到顶部
        });
    }

    /**
     * 解析服务器返回的图书列表文本为ShelfBookRow对象列表
     * 用于上下架管理模块
     * 
     * 输入格式示例：
     * "1001|Java编程思想|在架|作者: Bruce Eckel"
     * 
     * @param lines 服务器返回的行数据
     * @return 图书行对象列表
     */
    public static List<ShelfBookRow> parseShelfBooks(List<String> lines) {
        List<ShelfBookRow> rows = new ArrayList<>();
        if (lines == null) {
            return rows;
        }
        for (String line : lines) {
            if (line == null || line.isBlank() || line.startsWith("(")) {
                continue;  // 跳过空行和注释行
            }
            String[] parts = line.split("\\|");
            if (parts.length < 4) {
                continue;  // 格式不正确，跳过
            }
            try {
                int bookId = Integer.parseInt(parts[0].trim());
                String title = parts[1].trim();
                boolean onShelf = parts[3].trim().contains("在架");
                String detail = parts.length > 4 ? parts[4].trim() : "";
                rows.add(new ShelfBookRow(bookId, title, onShelf, detail));
            } catch (NumberFormatException ignored) {
                // 解析失败，跳过此行
            }
        }
        return rows;
    }

    /**
     * 格式化结果行列表为字符串
     * @param lines 行列表
     * @return 用换行符连接的字符串
     */
    public static String formatResultLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "（无内容）";
        }
        return String.join("\n", lines);
    }

    /**
     * 长整型操作函数式接口
     * 用于传递订单ID/预约ID的操作
     */
    @FunctionalInterface
    private interface LongAction {
        void run(long id);
    }
}