package com.netclass.library.client.ui;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;

public final class UiTheme {

    public static final Color ACCENT = new Color(41, 98, 255);
    public static final Color ACCENT_SOFT = new Color(232, 240, 255);
    public static final Color PAGE_BG = new Color(245, 247, 252);
    public static final Color PANEL_LINE = new Color(210, 218, 232);
    public static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 15);
    public static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 15);
    public static final Font SECTION_TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 17);
    public static final Font HOME_TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 26);
    public static final Font HOME_SUBTITLE_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    public static final Font HOME_BODY_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 16);

    private UiTheme() {
    }

    public static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(new Color(70, 80, 95));
        return l;
    }

    public static void stylePrimary(JButton b) {
        b.putClientProperty("JButton.buttonType", "default");
    }

    public static void styleMonoArea(JTextArea ta, int rows) {
        ta.setRows(rows);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        ta.setBackground(new Color(252, 253, 255));
        ta.setMargin(new Insets(6, 8, 6, 8));
    }

    public static Border sectionBorder(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PANEL_LINE, 1, true),
                title, TitledBorder.LEADING, TitledBorder.TOP, TITLE_FONT, new Color(55, 65, 85));
        return BorderFactory.createCompoundBorder(tb, new EmptyBorder(10, 12, 12, 12));
    }
}
