/**
 * LibraryManagePanel - 读者图书管理面板
 *
 * 功能（均需先 TGS 获取 ST）：
 * 1. 图书查询 + 电子资源下载（action=1/2）
 * 2. 借阅申请（action=3）
 * 3. 预约图书（action=4）
 * 4. 续借（action=5）
 *
 * 设计：标签页组织；查询结果单独展示在下方文本区
 */
package com.netclass.library.client.ui;

import com.netclass.library.common.ActionCodes;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * 读者图书管理：查询（结果展示在下方）、借阅、预约、续借
 */
public final class LibraryManagePanel extends JPanel {

    private final JTextArea queryResult = new JTextArea();  // 查询结果展示区

    /**
     * 构建图书管理面板
     * @param submitHandler 业务提交回调（由 ClientUI 实现，内部发 AP 请求）
     */
    public LibraryManagePanel(BusinessPanel.SubmitHandler submitHandler) {
        super(new BorderLayout(10, 10));
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel intro = new JLabel("<html><b>图书管理</b><br/>"
                + "查询、借阅、预约、续借均需先完成 Kerberos TGS 获取 ST。</html>");
        intro.setForeground(new Color(70, 80, 95));
        add(intro, BorderLayout.NORTH);

        // 四个业务标签页
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.UI_FONT);
        tabs.addTab("图书查询", buildQueryTab(submitHandler));
        tabs.addTab("借阅申请", new BusinessPanel("借阅申请",
                "选择图书 ID 后提交借阅申请（action=3）",
                ActionCodes.BORROW_APPLY, "", false, submitHandler));
        tabs.addTab("预约图书", new BusinessPanel("预约图书",
                "预约所选图书（action=4）",
                ActionCodes.RESERVE, "", false, submitHandler));
        tabs.addTab("续借", new BusinessPanel("续借",
                "对当前在借图书续借 7 天（action=5）",
                ActionCodes.RENEW, "", false, submitHandler));
        add(tabs, BorderLayout.CENTER);
    }

    /** 查询标签页：上方 BusinessPanel + 下方结果区 */
    private JPanel buildQueryTab(BusinessPanel.SubmitHandler submitHandler) {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBackground(Color.WHITE);
        tab.setBorder(new EmptyBorder(8, 8, 8, 8));
        tab.add(new BusinessPanel("查询与电子资源",
                "支持 action=1 查询、action=2 电子资源下载。",
                ActionCodes.QUERY, "", true, submitHandler), BorderLayout.NORTH);

        UiTheme.styleMonoArea(queryResult, 10);
        queryResult.setText("（点击「查询」后在此显示结果）");
        JScrollPane scroll = new JScrollPane(queryResult);
        scroll.setBorder(new TitledBorder("查询结果"));
        scroll.setPreferredSize(new Dimension(0, 220));
        tab.add(scroll, BorderLayout.CENTER);
        return tab;
    }

    /**
     * 更新查询结果（线程安全，在 EDT 执行）
     * @param text 服务器返回的格式化文本
     */
    public void setQueryResult(String text) {
        SwingUtilities.invokeLater(() -> {
            queryResult.setText(text == null || text.isBlank() ? "（无查询结果）" : text);
            queryResult.setCaretPosition(0);
        });
    }
}
