package com.netclass.library.client.app;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.AdminWorkbenchPanel;
import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.LibraryManagePanel;
import com.netclass.library.client.ui.LoginPanel;
import com.netclass.library.client.ui.StaffWorkbenchPanel;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client 主窗口共享上下文：配置、服务、各 Panel、导航与登录态。
 * 供 {@link ClientAuthCoordinator}、{@link ClientApCoordinator}、{@link MainShellBuilder} 使用。
 */
public final class ClientUiContext {

    public final ClientSettings settings;
    public KerberosClientService kerberos;
    public final JFrame frame;

    public final CardLayout rootCards = new CardLayout();
    public final JPanel rootPanel = new JPanel(rootCards);
    public final CardLayout moduleCards = new CardLayout();
    public final JPanel modulePanel = new JPanel(moduleCards);
    public final Map<String, JButton> navButtons = new LinkedHashMap<>();
    public final JPanel navPanel = new JPanel();

    public final JLabel statusBar = new JLabel("未登录");
    public final JLabel roleLabel = new JLabel("角色: -");
    public final JLabel moduleTitleLabel = new JLabel("首页");

    public LoginPanel loginPanel;
    public KerberosTracePanel tracePanel;
    public LibraryManagePanel libraryManagePanel;
    public StaffWorkbenchPanel staffWorkbenchPanel;
    public StaffWorkbenchPanel.Actions staffActions;
    public AdminWorkbenchPanel adminWorkbenchPanel;

    public JButton activeNav;
    public boolean hasTgt;
    public boolean hasSt;
    public int loggedInUserLevel;
    public StaffResultMode staffResultMode = StaffResultMode.NONE;
    public AdminResultMode adminResultMode = AdminResultMode.NONE;

    public ClientUiContext(JFrame frame, ClientSettings settings) {
        this.frame = frame;
        this.settings = settings;
    }
}
