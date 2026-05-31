/**
 * ClientUI - 客户端主窗口入口
 *
 * 职责：组装 Panel、创建协调器、挂载布局。
 * 具体逻辑见 app 包：{@link com.netclass.library.client.app.ClientAuthCoordinator}、
 * {@link com.netclass.library.client.app.ClientApCoordinator}；
 * 布局见 {@link com.netclass.library.client.ui.MainShellBuilder}。
 */
package com.netclass.library.client;

import com.formdev.flatlaf.FlatLightLaf;
import com.netclass.library.client.app.ClientApCoordinator;
import com.netclass.library.client.app.ClientAuthCoordinator;
import com.netclass.library.client.app.ClientUiContext;
import com.netclass.library.client.app.StaffResultMode;
import com.netclass.library.client.app.AdminResultMode;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.service.KerberosClientService;
import com.netclass.library.client.ui.AdminWorkbenchPanel;
import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.LibraryManagePanel;
import com.netclass.library.client.ui.LoginPanel;
import com.netclass.library.client.ui.MainShellBuilder;
import com.netclass.library.client.ui.StaffWorkbenchPanel;
import com.netclass.library.client.ui.UiTheme;
import com.netclass.library.common.ActionCodes;

import javax.swing.*;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.io.IOException;

public class ClientUI extends JFrame {

    private final ClientUiContext ctx;
    private final ClientAuthCoordinator auth;
    private final ClientApCoordinator ap;
    private final MainShellBuilder shellBuilder;

    public ClientUI() throws IOException {
        ClientSettings settings = ClientSettings.load();
        ctx = new ClientUiContext(this, settings);
        auth = new ClientAuthCoordinator(ctx);
        ctx.kerberos = new KerberosClientService(settings, auth::appendKerberosLog, auth::appendWirePacket);
        ap = new ClientApCoordinator(ctx, auth);
        shellBuilder = new MainShellBuilder(ctx, auth::logoutToLogin);

        wirePanels();
        wireWindow();
    }

    private void wirePanels() {
        ctx.loginPanel = new LoginPanel(new LoginPanel.Listener() {
            @Override
            public void onLogin(String userId, String password) {
                auth.handleLogin(userId, password);
            }

            @Override
            public void onRegister() {
                auth.openRegister();
            }
        });

        ctx.libraryManagePanel = new LibraryManagePanel(ap::runBusinessAp);

        ctx.staffActions = new StaffWorkbenchPanel.Actions() {
            @Override
            public void refreshPendingList(int bookId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "list", StaffResultMode.AUDIT_PANEL);
            }

            @Override
            public void refreshReturnList(int bookId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "return-list", StaffResultMode.RETURN_PANEL);
            }

            @Override
            public void approveOrder(long orderId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "approve:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void rejectOrder(long orderId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "reject:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void registerReturn(long orderId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "return:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void queryBorrowOrder(long orderId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_BORROW_QUERY);
            }

            @Override
            public void queryReturnOrder(long orderId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_RETURN_QUERY);
            }

            @Override
            public void refreshReservations(int bookId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "reservations", StaffResultMode.RESERVATION_PANEL);
            }

            @Override
            public void allocateReservation(long reservationId) {
                ap.runStaffAp(ActionCodes.RETURN_AUDIT, 0, "allocate:" + reservationId,
                        StaffResultMode.RESERVATION_PANEL_DIALOG);
            }

            @Override
            public void shelfOn(int bookId) {
                ap.runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "on", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void shelfOff(int bookId) {
                ap.runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "off", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void refreshAllBooks() {
                ap.runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
            }
        };
        ctx.staffWorkbenchPanel = new StaffWorkbenchPanel(ctx.staffActions);

        ctx.adminWorkbenchPanel = new AdminWorkbenchPanel(new AdminWorkbenchPanel.Actions() {
            @Override
            public void refreshUserList() {
                ap.runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
            }

            @Override
            public void freezeUser(String userId) {
                ap.runAdminAp(ActionCodes.USER_ADMIN, "freeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void unfreezeUser(String userId) {
                ap.runAdminAp(ActionCodes.USER_ADMIN, "unfreeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void refreshSecurityLog() {
                ap.runAdminAp(ActionCodes.AUDIT_LOG, null, AdminResultMode.SECURITY_LOG_PANEL);
            }
        });

        ctx.tracePanel = new KerberosTracePanel(new KerberosTracePanel.Actions() {
            @Override
            public void runAs() {
                auth.runAsReq();
            }

            @Override
            public void runTgs() {
                auth.runTgsReq();
            }

            @Override
            public void runAp() {
                ap.runApProbe();
            }

            @Override
            public void viewCipher() {
                auth.viewCipher();
            }
        });
    }

    private void wireWindow() {
        setTitle("智慧图书馆管理系统");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);
        setContentPane(ctx.rootPanel);

        ctx.rootPanel.add(ctx.loginPanel, "LOGIN");
        ctx.rootPanel.add(shellBuilder.buildMainShell(), "MAIN");
        shellBuilder.buildModulePanels();
        auth.refreshTicketPanel();
        ctx.rootCards.show(ctx.rootPanel, "LOGIN");
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatLightLaf.setup();
                UIManager.put("defaultFont", new FontUIResource(UiTheme.UI_FONT));
            } catch (Exception ignored) {
            }
            try {
                ClientUI ui = new ClientUI();
                ui.setVisible(true);
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "启动失败: " + e.getMessage(), "错误",
                        JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
