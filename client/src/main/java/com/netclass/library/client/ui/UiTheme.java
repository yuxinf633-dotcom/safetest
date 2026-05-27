/**
 * UiTheme - 客户端 UI 主题与样式工具
 *
 * 功能：
 * 1. 定义全局配色（主色、背景、边框）
 * 2. 定义统一字体（标题、正文、首页）
 * 3. 提供常用组件样式方法（主按钮、等宽日志区、分区边框）
 *
 * 设计：静态工具类，不可实例化；所有 Panel 共用同一套视觉风格
 */
package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * UI 主题常量与样式辅助方法
 */
public final class UiTheme {

    // ========== 配色 ==========
    public static final Color ACCENT = new Color(41, 98, 255);           // 主色（按钮、标题强调）
    public static final Color ACCENT_SOFT = new Color(232, 240, 255);      // 浅主色（导航选中背景）
    public static final Color PAGE_BG = new Color(245, 247, 252);        // 页面背景
    public static final Color PANEL_LINE = new Color(210, 218, 232);     // 面板边框线

    // ========== 字体 ==========
    public static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 15);
    public static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 15);
    public static final Font SECTION_TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 17);
    public static final Font HOME_TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 26);
    public static final Font HOME_SUBTITLE_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    public static final Font HOME_BODY_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 16);

    private UiTheme() {
    }

    /** 表单标签（灰色文字） */
    public static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(new Color(70, 80, 95));
        return l;
    }

    /** 主按钮样式（FlatLaf 默认按钮） */
    public static void stylePrimary(JButton b) {
        b.putClientProperty("JButton.buttonType", "default");
    }

    /**
     * 等宽只读文本区（用于日志、查询结果、协议输出）
     * @param ta 文本区
     * @param rows 可见行数
     */
    public static void styleMonoArea(JTextArea ta, int rows) {
        ta.setRows(rows);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        ta.setBackground(new Color(252, 253, 255));
        ta.setMargin(new Insets(6, 8, 6, 8));
    }

    /** 带标题的分区边框（用于表单分组） */
    public static Border sectionBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                title, TitledBorder.LEADING, TitledBorder.TOP, TITLE_FONT, new Color(55, 65, 85));
        return BorderFactory.createCompoundBorder(tb, new EmptyBorder(10, 12, 12, 12));
    }
}
