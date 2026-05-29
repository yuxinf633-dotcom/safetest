/**
 * ClientUI - 客户端主窗口（智慧图书馆管理系统）
 *
 * 职责：
 * 1. 组装所有 UI 面板（登录、首页、图书、馆员、管理员、Kerberos 调试）
 * 2. 路由与权限控制（按 userLevel 显示导航）
 * 3. 调度 Kerberos 流程（AS / TGS / AP / KDC 管理）
 * 4. 将网络结果分发到对应 Panel 显示
 *
 * 架构：
 * - CardLayout：LOGIN ↔ MAIN
 * - 侧边导航 + 模块 CardLayout
 * - SwingWorker：所有网络请求在后台线程执行
 */
package com.netclass.library.client;

// 导入现代化UI皮肤
import com.formdev.flatlaf.FlatLightLaf;
// 客户端配置管理
import com.netclass.library.client.config.ClientSettings;
// kerberos核心服务
import com.netclass.library.client.service.KerberosClientService;
// UI组件
import com.netclass.library.client.ui.BusinessPanel;
import com.netclass.library.client.ui.HomePanel;
import com.netclass.library.client.ui.KerberosTracePanel;
import com.netclass.library.client.ui.LibraryManagePanel;
import com.netclass.library.client.ui.LoginPanel;
import com.netclass.library.client.ui.AdminWorkbenchPanel;
import com.netclass.library.client.ui.StaffWorkbenchPanel;
import com.netclass.library.client.ui.RegisterDialog;
import com.netclass.library.client.ui.UiTheme;
// 公共模块
import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.BusinessResultPayload;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端主窗口
 * 组装登录/首页/图书/馆员/管理员/Kerberos 各面板，调度 AS·TGS·AP 并分发结果到 UI
 */
public class ClientUI extends JFrame {
  // 时间格式化工具
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // 模块标识常量
    private static final String MOD_HOME = "HOME";           // 首页模块
    private static final String MOD_LIBRARY = "LIBRARY";     // 图书管理模块
    private static final String MOD_STAFF = "STAFF";         // 馆员工作台模块
    private static final String MOD_ADMIN = "ADMIN";         // 系统管理模块
    private static final String MOD_KERBEROS = "KERBEROS";   // Kerberos协议调试模块

    // UI组件 - 布局管理
    private final CardLayout rootCards = new CardLayout();        // 根布局（登录/主界面）
    private final JPanel rootPanel = new JPanel(rootCards);       // 根容器
    private final CardLayout moduleCards = new CardLayout();      // 模块布局
    private final JPanel modulePanel = new JPanel(moduleCards);   // 模块容器
    private final Map<String, JButton> navButtons = new LinkedHashMap<>();  // 导航按钮映射
    private final JPanel navPanel = new JPanel();                 // 侧边导航栏

    // 状态栏组件
    private final JLabel statusBar = new JLabel("未登录");        // 底部状态栏
    private final JLabel roleLabel = new JLabel("角色: -");       // 角色显示
    private final JLabel moduleTitleLabel = new JLabel("首页");   // 当前模块标题

    // 核心服务与面板
    private final ClientSettings settings;                        // 客户端配置（加载.conf文件）
    private final KerberosClientService kerberos;                // Kerberos核心服务
    private final LoginPanel loginPanel;                          // 登录面板
    private final KerberosTracePanel tracePanel;                  // Kerberos调试面板
    private final LibraryManagePanel libraryManagePanel;          // 图书管理面板
    private final StaffWorkbenchPanel staffWorkbenchPanel;        // 馆员工作台面板
    private final StaffWorkbenchPanel.Actions staffActions;       // 馆员操作接口
    private final AdminWorkbenchPanel adminWorkbenchPanel;        // 管理员面板

    /**
     * 馆员操作结果模式
     * 用于区分不同的API回调场景
     */
    private enum StaffResultMode {
        NONE,                    // 无特殊模式
        AUDIT_PANEL,            // 审核面板
        RETURN_PANEL,           // 归还面板
        AUDIT_PANEL_DIALOG,     // 审核弹窗
        RESERVATION_PANEL,      // 预约面板
        RESERVATION_PANEL_DIALOG, // 预约弹窗
        SHELF_PANEL_DIALOG,     // 上架弹窗
        SHELF_CATALOG_PANEL,    // 图书目录面板
        ORDER_BORROW_QUERY,     // 借阅单查询
        ORDER_RETURN_QUERY      // 归还单查询
    }

    /**
     * 管理员操作结果模式
     */
    private enum AdminResultMode {
        NONE, USER_PANEL, USER_DIALOG, SECURITY_LOG_PANEL
    }

    // 当前模式状态
    private StaffResultMode staffResultMode = StaffResultMode.NONE;
    private AdminResultMode adminResultMode = AdminResultMode.NONE;

    // UI状态
    private JButton activeNav;           // 当前激活的导航按钮
    private boolean hasTgt;              // 是否已获取TGT（票据授权票据）
    private boolean hasSt;               // 是否已获取ST（服务票据）
    private int loggedInUserLevel;       // 用户权限级别：1-普通读者，2-馆员，3-管理员

    /**
     * 构造函数 - 初始化整个客户端界面
     * 顺序：加载配置 → Kerberos 服务 → 各 UI 面板 → 布局
     */
    public ClientUI() throws IOException {
        // 【第一步核心】读 application.properties + application-local.properties
        settings = ClientSettings.load();

        // 注入配置：后续 AS/TGS/AP 均使用 settings 中的 host、密钥、超时
        kerberos = new KerberosClientService(settings, this::appendKerberosLog);

        // 3. 创建登录面板及事件监听
        loginPanel = new LoginPanel(new LoginPanel.Listener() {
            @Override
            public void onLogin(String userId, String password) {
                handleLogin(userId, password); // 处理登录事件
            }

            @Override
            public void onRegister() {
                openRegister();  // 打开注册窗口
            }
        });

        // 4. 创建图书管理面板并定义业务AP调用接口
        libraryManagePanel = new LibraryManagePanel(this::runBusinessAp);

        // 5. 创建馆员工作台面板及操作接口
        staffActions = new StaffWorkbenchPanel.Actions() {
            @Override
            public void refreshPendingList(int bookId) {
                // 刷新待审核借阅列表
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "list", StaffResultMode.AUDIT_PANEL);
            }

            @Override
            public void refreshReturnList(int bookId) {
                // 刷新归还审核列表
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "return-list", StaffResultMode.RETURN_PANEL);
            }

            @Override
            public void approveOrder(long orderId) {
                // 批准借阅订单
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "approve:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void rejectOrder(long orderId) {
                // 拒绝借阅订单
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "reject:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void registerReturn(long orderId) {
                // 登记图书归还
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "return:" + orderId, StaffResultMode.AUDIT_PANEL_DIALOG);
            }

            @Override
            public void queryBorrowOrder(long orderId) {
                // 查询借阅订单详情
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_BORROW_QUERY);
            }

            @Override
            public void queryReturnOrder(long orderId) {
                // 查询归还订单详情
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "query:" + orderId, StaffResultMode.ORDER_RETURN_QUERY);
            }

            @Override
            public void refreshReservations(int bookId) {
                // 刷新图书的预约列表
                runStaffAp(ActionCodes.RETURN_AUDIT, bookId, "reservations", StaffResultMode.RESERVATION_PANEL);
            }

            @Override
            public void allocateReservation(long reservationId) {
                // 分配预约图书
                runStaffAp(ActionCodes.RETURN_AUDIT, 0, "allocate:" + reservationId, StaffResultMode.RESERVATION_PANEL_DIALOG);
            }

            @Override
            public void shelfOn(int bookId) {
                // 图书上架
                runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "on", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void shelfOff(int bookId) {
                // 图书下架
                runStaffAp(ActionCodes.SHELF_MANAGE, bookId, "off", StaffResultMode.SHELF_PANEL_DIALOG);
            }

            @Override
            public void refreshAllBooks() {
                // 刷新所有图书列表
                runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
            }
        };
        staffWorkbenchPanel = new StaffWorkbenchPanel(staffActions);

        // 6. 创建管理员面板及操作接口
        adminWorkbenchPanel = new AdminWorkbenchPanel(new AdminWorkbenchPanel.Actions() {
            @Override
            public void refreshUserList() {
                // 刷新用户列表
                runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
            }

            @Override
            public void freezeUser(String userId) {
                // 冻结用户账号
                runAdminAp(ActionCodes.USER_ADMIN, "freeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void unfreezeUser(String userId) {
                // 解冻用户账号
                runAdminAp(ActionCodes.USER_ADMIN, "unfreeze:" + userId, AdminResultMode.USER_DIALOG);
            }

            @Override
            public void refreshSecurityLog() {
                // 刷新安全日志
                runAdminAp(ActionCodes.AUDIT_LOG, null, AdminResultMode.SECURITY_LOG_PANEL);
            }
        });

        // 7. 创建Kerberos调试面板
        tracePanel = new KerberosTracePanel(new KerberosTracePanel.Actions() {
            @Override
            public void runAs() {
                runAsReq();  // 手动执行AS请求
            } 

            @Override
            public void runTgs() {
                runTgsReq();  // 手动执行TGS请求
            }

            @Override
            public void runAp() {
                runApReq(ActionCodes.QUERY);  // 手动执行AP请求
            }

            @Override
            public void viewCipher() {
                // 查看加密数据详情
                KerberosTracePanel.showCipherDialog(ClientUI.this, kerberos.buildCipherTextSections());
            }
        });

         // 8. 设置主窗口属性
        setTitle("智慧图书馆管理系统");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 800); // 宽屏尺寸
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);  // 屏幕居中
        setContentPane(rootPanel);

        // 9. 布局组装
        rootPanel.add(loginPanel, "LOGIN");          // 登录界面
        rootPanel.add(buildMainShell(), "MAIN");     // 主界面
        buildModulePanels();                          // 构建各个功能模块
        refreshTicketPanel();                         // 刷新票据显示
        
        // 10. 初始显示登录界面
        rootCards.show(rootPanel, "LOGIN");
    }

    // 注册对话框（成功后回填登录页账号）
    private void openRegister() {
        RegisterDialog dlg = new RegisterDialog(this, settings);
        dlg.setVisible(true);
        if (dlg.isRegistered()) {
            loginPanel.setRegisteredUser(dlg.registeredUserId());
        }
    }

    // ==================== UI构建方法 ====================

     /**
     * 构建主界面外壳（包含顶部栏、侧边栏、内容区）
     */
    private JPanel buildMainShell() {
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(UiTheme.PAGE_BG);
        shell.add(buildMainHeader(), BorderLayout.NORTH);  // 顶部栏

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(10, 10, 10, 10));
        body.add(buildSidebar(), BorderLayout.WEST);  // 侧边导航栏
        body.add(buildModuleContentShell(), BorderLayout.CENTER); // 内容区
        shell.add(body, BorderLayout.CENTER);
        return shell;
    }

     /**
     * 构建顶部栏（标题、角色、状态、退出按钮）
     */
    private JPanel buildMainHeader() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.PANEL_LINE),
                new EmptyBorder(10, 16, 10, 16)));

        // 左侧：标题和角色
        JLabel title = new JLabel("图书馆管理系统");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(title);
        roleLabel.setForeground(UiTheme.ACCENT.darker());
        roleLabel.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));
        left.add(roleLabel);

        // 右侧：状态和退出按钮
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        statusBar.setFont(UiTheme.UI_FONT);
        right.add(statusBar);
        JButton logout = new JButton("退出登录");
        UiTheme.stylePrimary(logout);
        logout.addActionListener(e -> logoutToLogin());
        right.add(logout);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

     /**
     * 构建侧边导航栏
     * 根据用户权限动态显示/隐藏菜单项
     */
    private JPanel buildSidebar() {
        navPanel.setLayout(new BoxLayout(navPanel, BoxLayout.Y_AXIS));
        navPanel.setOpaque(true);
        navPanel.setBackground(Color.WHITE);
        navPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.PANEL_LINE),
                new EmptyBorder(8, 6, 8, 6)));
        navPanel.setPreferredSize(new Dimension(188, 0));

        // 添加导航项（模块名，显示名称，所需最低权限级别）
        addNav("首页", MOD_HOME, 1);           // 所有人可见
        addNav("图书管理", MOD_LIBRARY, 1);     // 所有人可见
        addNav("馆员工作台", MOD_STAFF, 2);     // 馆员及以上
        addNav("系统管理", MOD_ADMIN, 3);       // 管理员
        navPanel.add(Box.createVerticalGlue());
        addNav("Kerberos 协议", MOD_KERBEROS, 1);  // 调试功能
        return navPanel;
    }

    /**
     * 添加侧边栏导航按钮
     * @param text 显示文字
     * @param module 模块标识（MOD_HOME 等）
     * @param minLevel 最低权限级别（1 读者 / 2 馆员 / 3 管理员）
     */
    private void addNav(String text, String module, int minLevel) {
        JButton b = new JButton(text);
        // 按钮样式设置
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setFont(UiTheme.UI_FONT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBackground(Color.WHITE);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        // 存储模块标识和权限级别
        b.putClientProperty("module", module);
        b.putClientProperty("minLevel", minLevel);

        b.addActionListener(e -> { // 点击事件处理
            if (loggedInUserLevel < minLevel) {
                JOptionPane.showMessageDialog(this,
                        "当前角色无权访问「" + text + "」",
                        "权限不足", JOptionPane.WARNING_MESSAGE);
                return;
            }
            selectNav(b, module, text); // 切换模块
        });
        navButtons.put(module, b);
        navPanel.add(b);
        navPanel.add(Box.createVerticalStrut(4));
    }
    /** 切换侧边栏选中项并显示对应模块 */
    private void selectNav(JButton btn, String module, String title) {
        // 1. 恢复上一个按钮的样式
        if (activeNav != null) {
            activeNav.setBackground(Color.WHITE);
            activeNav.setFont(UiTheme.UI_FONT);
        }

        // 2. 设置当前按钮为激活状态
        activeNav = btn;
        btn.setBackground(UiTheme.ACCENT_SOFT);
        btn.setFont(UiTheme.UI_FONT.deriveFont(Font.BOLD));

        // 3. 更新模块标题和显示内容
        moduleTitleLabel.setText(title);
        moduleCards.show(modulePanel, module);
    }

    /** 程序matic 跳转到指定模块（如登录后 navigate(MOD_HOME)） */
    private void navigate(String module) {
        JButton nav = navButtons.get(module);
        if (nav != null) {
            nav.doClick();
        }
    }
    // 构建模块容器
    private JPanel buildModuleContentShell() {
        // 外壳使用边框布局
        JPanel shell = new JPanel(new BorderLayout(8, 8));
        shell.setOpaque(false);
        // 顶部：模块标题
        moduleTitleLabel.setFont(UiTheme.SECTION_TITLE_FONT);
        moduleTitleLabel.setBorder(new EmptyBorder(4, 8, 0, 8));
        shell.add(moduleTitleLabel, BorderLayout.NORTH);
        // 中间：模块内容容器
        modulePanel.setOpaque(true);
        modulePanel.setBackground(Color.WHITE);
        modulePanel.setBorder(BorderFactory.createLineBorder(UiTheme.PANEL_LINE));
        shell.add(modulePanel, BorderLayout.CENTER);
        return shell;
    }
    /** 将各功能模块注册到 modulePanel 的 CardLayout */
    private void buildModulePanels() {
        modulePanel.add(new HomePanel(), MOD_HOME);
        modulePanel.add(libraryManagePanel, MOD_LIBRARY);
        modulePanel.add(staffWorkbenchPanel, MOD_STAFF);
        modulePanel.add(adminWorkbenchPanel, MOD_ADMIN);
        modulePanel.add(tracePanel, MOD_KERBEROS);
    }

    // ==================== Kerberos核心认证流程 ====================

    /**
     * 处理登录 - 执行AS认证
     * 流程：用户输入账号密码 -> KDC认证 -> 获取TGT -> 进入主界面
     */
    private void handleLogin(String userId, String pwd) {
        if (userId.isEmpty() || pwd.isEmpty()) {
            loginPanel.setHint("账号与口令不能为空");
            return;
        }

        loginPanel.setHint("正在连接 KDC...");
        // 使用SwingWorker在后台线程执行网络请求
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd); // 执行AS请求，返回是否成功
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        loginPanel.setHint("登录失败: " + kerberos.describeAsRepFailure());
                        return;
                    }
                    // AS认证成功
                    hasTgt = true;
                    tracePanel.setStepStatus(0, "成功");  // AS-REQ步骤
                    tracePanel.setStepStatus(1, "成功");  // AS-REP步骤
                    refreshTicketPanel();                   // 刷新TGT显示
                    applyRoleUi(kerberos.userLevel() > 0 ? kerberos.userLevel() : 1);
                    statusBar.setText("已登录 · " + userId);
                    appendKerberosLog("AS 登录成功，已获取 TGT");

                    // 切换到主界面
                    rootCards.show(rootPanel, "MAIN");
                    navigate(MOD_HOME);
                    loginPanel.resetHint();
                } catch (Exception ex) {
                    loginPanel.setHint("登录异常: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /** 退出登录：清空 Kerberos 会话，返回登录页 */
    private void logoutToLogin() {
        resetState();
        rootCards.show(rootPanel, "LOGIN");
    }

    /** 重置客户端状态（登出时调用）：票据、角色、日志、调试面板 */
    private void resetState() {
        hasTgt = false;
        hasSt = false;
        loggedInUserLevel = 0;
        roleLabel.setText("角色: -");
        kerberos.clearSessionState();
        tracePanel.initSteps();
        refreshTicketPanel();
        tracePanel.clearOutput();
        loginPanel.clearLog();
        statusBar.setText("未登录");
    }

   /**
    * 处理普通读者的业务操作
    * 支持：图书查询、下载、借阅申请、预约、续借
    * 
    * @param action 操作类型（QUERY/BORROW_APPLY/RESERVE/RENEW/DOWNLOAD）
    * @param resourceId 资源ID（如图书ID）
    * @param rawKeyword 原始搜索关键词
    * @param levelFilter 权限级别过滤（用于管理员）
    * @param adminCommand 管理员命令（普通读者不使用）
    */
    private void runBusinessAp(int action, String resourceId, String rawKeyword, Integer levelFilter, String adminCommand) {
        // 确保已获取ST才能执行AP请求
        if (!ensureSt()) {
            return;
        }
        // 规范化参数
        String keyword = normalizeKeyword(action, resourceId, rawKeyword, adminCommand);
        // 记录日志
        appendKerberosLog("业务 AP action=" + action + " keyword=" + keyword);

        //使用SwingWorker在后台线程执行网络请求，避免UI冻结
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                // 后台线程：发送AP请求到Library Server
                // onApReq() 内部会使用ST进行Kerberos认证
                return onApReq(keyword, levelFilter, action);
            }

            @Override
            protected void done() {
                try {
                    // 获取后台线程的执行结果
                    ApResult r = get();
                    String text = r.displayText() == null ? "" : r.displayText();

                    // 在Kerberos调试面板显示结果
                    tracePanel.setResult(text);
                    // 根据不同的action将结果显示到不同的UI组件
                    if (action == ActionCodes.QUERY) {
                        libraryManagePanel.setQueryResult(text);
                    } else if (action == ActionCodes.DOWNLOAD) {
                        showLibraryOpDialog(action, r);
                    } else if (action == ActionCodes.BORROW_APPLY
                            || action == ActionCodes.RESERVE
                            || action == ActionCodes.RENEW) {
                        showLibraryOpDialog(action, r);
                    }
                    applyStaffResult(r);
                    applyAdminResult(r);

                    // 如果成功，更新Kerberos调试面板的步骤状态
                    if (r.success()) {
                        tracePanel.setStepStatus(4, "成功");  // AP-REQ步骤
                        tracePanel.setStepStatus(5, "成功");  // AP-REP步骤
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                }
            }
        }.execute();
    }

    /**
    * 处理馆员工作台的业务操作
    * 支持：借阅审核、归还登记、预约管理、图书上下架等
    * 
    * @param action 操作类型（RETURN_AUDIT/SHELF_MANAGE）
    * @param bookId 图书ID
    * @param hint 命令提示（如"approve:123"、"list"等）
    * @param mode 结果处理模式（决定如何显示返回数据）
    */
    private void runStaffAp(int action, int bookId, String hint, StaffResultMode mode) {
        // 确保已获取ST才能执行AP请求
        if (!ensureSt()) {
            return;
        }
        // 设置当前的结果处理模式， applyStaffResult() 中使用，决定如何解析和显示返回数据
        staffResultMode = mode;

        // 记录日志
        appendKerberosLog("馆员 AP action=" + action + " bookId=" + bookId
                + (hint == null ? "" : " hint=" + hint));
        
        // 使用SwingWorker在后台线程执行网络请求，避免UI冻结
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                // 使用带资源ID的AP请求
                return onApReqWithResource(bookId, hint, action);
            }

            @Override
            protected void done() {
                try {
                    ApResult r = get();
                    String text = r.displayText() == null ? "" : r.displayText();
                    tracePanel.setResult(text);
                    // 根据之前设置的模式处理结果
                    applyStaffResult(r);
                    if (r.success()) {
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    // 无论成功与否，最后都重置结果模式，避免影响后续操作
                    staffResultMode = StaffResultMode.NONE;
                }
            }
        }.execute();
    }

    /**
    * 根据不同的操作模式，将返回结果分发到对应的UI组件
    * 这是整个馆员工作台的核心分发逻辑
    * 
    * @param r AP请求返回的结果
    */
    private void applyStaffResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();

        // 根据之前设置的 staffResultMode 进行不同的处理
        switch (staffResultMode) {
            // 模式1: 待审核借阅列表
            case AUDIT_PANEL -> staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
            // 模式2: 待归还列表
            case RETURN_PANEL -> staffWorkbenchPanel.setReturnAuditResult(formatBusinessLines(r, text));
            // 模式3: 审核操作 + 弹窗提示
            case AUDIT_PANEL_DIALOG -> {
                // 先更新列表显示
                staffWorkbenchPanel.setPendingAuditResult(formatBusinessLines(r, text));
                // 再弹出对话框显示操作结果（批准/拒绝成功或失败）
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            // 模式4: 预约列表显示
            case RESERVATION_PANEL -> staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
            // 模式5: 预约分配 + 弹窗提示
            case RESERVATION_PANEL_DIALOG -> {
                staffWorkbenchPanel.setReservationResult(formatBusinessLines(r, text));
                showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            }
            // 模式6: 上下架操作 + 弹窗提示
            case SHELF_PANEL_DIALOG -> {
                staffWorkbenchPanel.setShelfResult(text);
                showLibraryOpDialog(ActionCodes.SHELF_MANAGE, r);
                // 如果操作成功，自动刷新图书列表
                if (r.success()) {
                    runStaffAp(ActionCodes.SHELF_MANAGE, 0, "list", StaffResultMode.SHELF_CATALOG_PANEL);
                }
            }
            // 模式7: 显示图书目录（用于上下架管理）
            case SHELF_CATALOG_PANEL -> {
                BusinessResultPayload br = businessResult(r);
                if (br != null && br.lines() != null && !br.lines().isEmpty()) {
                    staffWorkbenchPanel.setShelfBooks(
                            StaffWorkbenchPanel.parseShelfBooks(br.lines()),
                            staffActions);
                } else {
                    staffWorkbenchPanel.setShelfResult(text);
                }
            }
            // 模式8: 借阅订单查询
            case ORDER_BORROW_QUERY -> showOrderQueryDialog(r, true);
            // 模式9: 归还订单查询
            case ORDER_RETURN_QUERY -> showOrderQueryDialog(r, false);
            default -> {
            }
        }
    }

    /**
    * 显示订单详情对话框，并提供审核/归还操作
    * 这是馆员工作台最复杂的交互逻辑
    * 
    * @param r AP请求返回的结果
    * @param forApproveReject true=借阅审核模式，false=归还登记模式
    */
    private void showOrderQueryDialog(ApResult r, boolean forApproveReject) {
        // 步骤1: 检查请求是否成功
        if (!r.success()) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        // 步骤2: 获取业务结果负载
        BusinessResultPayload br = businessResult(r);
        if (br == null || br.attributes() == null || br.attributes().isEmpty()) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        // 步骤3: 解析订单属性
        Map<String, String> attrs = br.attributes();
        String status = attrs.getOrDefault("status", "-");
        long orderId;
        try {
            orderId = Long.parseLong(attrs.getOrDefault("orderId", "0"));
        } catch (NumberFormatException e) {
            showLibraryOpDialog(ActionCodes.RETURN_AUDIT, r);
            return;
        }
        // 步骤4: 格式化订单详情（用于显示）
        String detail = formatOrderDetail(attrs);

        // ========== 借阅审核模式 ==========
        if (forApproveReject) {
            // 检查订单状态是否为"待审核(PENDING)"
            if (!"PENDING".equals(status)) {
                // 状态不对，提示用户无法进行审核操作
                JOptionPane.showMessageDialog(this,
                        detail + "\n\n当前状态为「" + status + "」，仅待审核（PENDING）订单可批准或拒绝。",
                        "借阅单查询 — 无法审核",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            // 显示选项对话框，让馆员选择操作
            int choice = JOptionPane.showOptionDialog(this,
                    detail + "\n\n请选择操作：",
                    "借阅单查询 — 待审核",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE,
                    null,
                    new Object[]{"批准", "拒绝", "取消"},
                    "批准");
            // 根据用户选择执行相应操作
            if (choice == 0) {
                staffActions.approveOrder(orderId);
            } else if (choice == 1) {
                staffActions.rejectOrder(orderId);
            }
            return;
        }
        // ========== 归还登记模式 ==========
        // 检查订单状态是否为"已借出(BORROWED)"或"逾期(OVERDUE)"
        if (!"BORROWED".equals(status) && !"OVERDUE".equals(status)) {
            JOptionPane.showMessageDialog(this,
                    detail + "\n\n当前状态为「" + status + "」，仅在借（BORROWED/OVERDUE）订单可登记归还。",
                    "归还单查询 — 无法归还",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        // 显示确认对话框
        int choice = JOptionPane.showOptionDialog(this,
                detail + "\n\n确认登记归还？",
                "归还单查询 — 在借",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                new Object[]{"登记归还", "取消"},
                "登记归还");
        // 用户确认后执行归还操作
        if (choice == 0) {
            staffActions.registerReturn(orderId);
        }
    }

    /**
    * 格式化订单详情，用于对话框显示
    * 示例输出：
    * 借阅单 ID: 10086
    * 读者: zhangsan
    * 图书: 12345 · Kerberos权威指南
    * 状态: PENDING
    * 借出时间: 2024-01-15 10:30:00
    * 应还时间: 2024-02-15 23:59:59
    * 审核人: librarian001
    */
    private static String formatOrderDetail(Map<String, String> attrs) {
        StringBuilder sb = new StringBuilder();
        sb.append("借阅单 ID: ").append(attrs.getOrDefault("orderId", "-")).append('\n');
        sb.append("读者: ").append(attrs.getOrDefault("userId", "-")).append('\n');
        sb.append("图书: ").append(attrs.getOrDefault("bookId", "-"))
                .append(" · ").append(attrs.getOrDefault("title", "-")).append('\n');
        sb.append("状态: ").append(attrs.getOrDefault("status", "-"));
        if (attrs.containsKey("borrowAt")) {
            sb.append("\n借出时间: ").append(attrs.get("borrowAt"));
        }
        if (attrs.containsKey("dueAt")) {
            sb.append("\n应还时间: ").append(attrs.get("dueAt"));
        }
        if (attrs.containsKey("approvedBy")) {
            sb.append("\n审核人: ").append(attrs.get("approvedBy"));
        }
        return sb.toString();
    }

    /**
    * 格式化业务行数据
    * 将服务器返回的lines列表格式化为可读文本
    */
    private static String formatBusinessLines(ApResult r, String fallback) {
        BusinessResultPayload br = businessResult(r);
        if (br != null && br.lines() != null && !br.lines().isEmpty()) {
            return StaffWorkbenchPanel.formatResultLines(br.lines());
        }
        return fallback;
    }

    /** 从 AP 结果中提取 businessResult 负载 */
    private static BusinessResultPayload businessResult(ApResult r) {
        if (r.payload() == null) {
            return null;
        }
        return r.payload().businessResult();
    }

    /**
    * 处理管理员工作台的业务操作
    * 支持：用户管理（冻结/解冻）、审计日志查询
    * 
    * 特殊说明：
    * - 用户管理操作直接与KDC通信（使用TGT）
    * - 审计日志查询通过Library Server（使用ST）
    * 
    * @param action 操作类型（USER_ADMIN/AUDIT_LOG）
    * @param hint 命令提示（如"freeze:zhangsan"、"unfreeze:lisi"等）
    * @param mode 结果处理模式（决定如何显示返回数据）
    */
    private void runAdminAp(int action, String hint, AdminResultMode mode) {
        // 步骤1: 票据检查（关键！）
        // 用户管理使用TGT（因为要操作KDC的用户数据库）
        // 审计日志使用ST（因为要查询Library Server的日志）
        // 三元运算符：action == USER_ADMIN ? 检查TGT : 检查ST
        if (action == ActionCodes.USER_ADMIN ? !ensureTgt() : !ensureSt()) {
            return;  // 票据不足，退出
        }
        adminResultMode = mode;
        // 记录日志
        appendKerberosLog((action == ActionCodes.USER_ADMIN ? "KDC 用户管理" : "管理 AP")
                + " action=" + action + (hint == null ? "" : " hint=" + hint));
        // 使用SwingWorker在后台线程执行网络请求，避免UI冻结
        new SwingWorker<ApResult, Void>() {
            @Override
            protected ApResult doInBackground() {
                // 根据操作类型调用不同的处理方法
                if (action == ActionCodes.USER_ADMIN) {
                    // 用户管理操作直接与KDC通信，使用TGT进行认证
                    return onKdcUserAdmin(hint);
                }
                // 审计日志通过Library Server，使用ST进行认证
                return onApReqWithResource(0, hint, action);
            }

            @Override
            protected void done() {
                try {
                    ApResult result = get();
                    String text = result.displayText() == null ? "" : result.displayText();
                    tracePanel.setResult(text);
                    // 根据之前设置的 adminResultMode 进行不同的处理
                    applyAdminResult(result);
                    // 如果操作成功，更新Kerberos调试面板的步骤状态
                    if (result.success()) {
                        tracePanel.setStepStatus(4, "成功");
                        tracePanel.setStepStatus(5, "成功");
                    }
                } catch (Exception e) {
                    tracePanel.setResult("错误: " + e.getMessage());
                } finally {
                    // 无论成功与否，最后都重置结果模式，避免影响后续操作
                    adminResultMode = AdminResultMode.NONE;
                }
            }
        }.execute();
    }

    /**
    * 根据不同的操作模式，将结果分发到对应的UI组件
    * 
    * @param r AP请求返回的结果
    */
    private void applyAdminResult(ApResult r) {
        String text = r.displayText() == null ? "" : r.displayText();
        // 根据之前设置的 adminResultMode 进行不同的处理
        switch (adminResultMode) {
            // 模式1: 用户列表显示
            case USER_PANEL -> adminWorkbenchPanel.setUserResult(text);
            // 模式2: 用户冻结/解冻操作 + 弹窗提示
            case USER_DIALOG -> {
                adminWorkbenchPanel.setUserResult(text);
                showLibraryOpDialog(ActionCodes.USER_ADMIN, r);
                if (r.success()) {
                    runAdminAp(ActionCodes.USER_ADMIN, null, AdminResultMode.USER_PANEL);
                }
            }
            // 模式3: 安全日志显示
            case SECURITY_LOG_PANEL -> adminWorkbenchPanel.setSecurityLogResult(text);
            default -> {
            }
        }
    }

    /**
    * 发送带资源ID的AP请求（用于馆员和管理员的高级操作）
    * 
    * @param resourceId 资源ID（如图书ID、订单ID等）
    * @param resourceHint 资源提示（如"approve:123"、"list"等）
    * @param action 操作类型
    * @return AP请求结果
    */
    private ApResult onApReqWithResource(int resourceId, String resourceHint, int action) {
        try {
            // 调用Kerberos服务发送AP请求
            // sendApRequestWithResource 会：
            // 1. 使用ST（Service Ticket）进行认证
            // 2. 将resourceId和resourceHint作为参数传递给Library Server
            // 3. 自动处理ST过期续租
            KerberosClientService.ApExchangeResult result =
                    kerberos.sendApRequestWithResource(resourceId, resourceHint, true, action);
            return new ApResult(result.success(), result.payload(), result.displayText());
        } catch (Exception e) {
            // 捕获异常并构造错误消息，提示可能的原因
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（可能超时或服务端防重放静默丢弃，请退出重登并重新 TGS 后再试）";
            }
            return new ApResult(false, null, "访问失败: " + msg);
        }
    }

        /**
    * 通过KDC进行用户管理操作
    * 支持：列出用户、冻结用户、解冻用户
    * 
    * @param hint 命令字符串，格式：
    *        - null 或 空 → 列出所有用户
    *        - "freeze:username" → 冻结指定用户
    *        - "unfreeze:username" → 解冻指定用户
    * @return AP请求结果
    */
    private ApResult onKdcUserAdmin(String hint) {
        try {
            // 默认命令：列出所有用户
            String command = "LIST_USERS";
            String target = null;
            String normalized = hint == null ? "" : hint.trim();
            // 解析命令格式
            if (normalized.startsWith("freeze:")) {
                command = "FREEZE"; // 冻结用户命令
                target = normalized.substring(7).trim();
            } else if (normalized.startsWith("unfreeze:")) {
                command = "UNFREEZE"; // 解冻用户命令
                target = normalized.substring(9).trim();
            }
            // 发送请求到KDC进行用户管理操作，使用TGT进行认证
            KerberosClientService.ApExchangeResult result =
                    kerberos.sendKdcAdminRequest(command, target, true);
            return new ApResult(result.success(), result.payload(), result.displayText());
        } catch (Exception e) {
            // 捕获异常并构造错误消息，提示可能的原因
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（请确认 KDC 正在运行）";
            }
            return new ApResult(false, null, "KDC 用户管理失败: " + msg);
        }
    }

    /**
    * 显示操作结果的对话框
    * 根据成功或失败显示不同的图标和消息
    * 
    * @param action 操作类型（用于获取操作名称）
    * @param r AP请求结果
    */
    private void showLibraryOpDialog(int action, ApResult r) {
        // 获取操作的中文名称（如"借阅申请"、"预约图书"等）
        String op = ActionCodes.label(action);

        // 获取显示消息
        String msg = r.displayText();
        if (msg == null || msg.isBlank()) {
            msg = r.success() ? op + "已完成。" : op + "未成功，请查看 Kerberos 日志。";
        }
        // 显示对话框
        JOptionPane.showMessageDialog(this, msg,
                r.success() ? op + " — 成功" : op + " — 失败",
                r.success() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE);
    }

    /**
    * 规范化业务请求的关键字参数
    * 根据不同操作类型，将多个输入参数统一转换为keyword字符串
    * 
    * 优先级规则：
    * 1. 如果是管理员用户管理，优先使用adminCommand
    * 2. 否则使用rawKeyword
    * 3. 如果keyword为空，使用resourceId作为备选
    * 
    * @param action 操作类型（用于判断是否需要特殊处理）
    * @param resourceId 资源ID（如图书ID）
    * @param rawKeyword 原始搜索关键词
    * @param adminCommand 管理员命令（如"freeze:zhangsan"）
    * @return 规范化后的关键字
    */
    private String normalizeKeyword(int action, String resourceId, String rawKeyword, String adminCommand) {
        // 步骤1: 处理原始关键词
        String keyword = rawKeyword == null ? "" : rawKeyword.trim();
        // 步骤2: 特殊处理：管理员用户管理操作
        if (action == ActionCodes.USER_ADMIN && adminCommand != null && !adminCommand.isBlank()) {
            keyword = adminCommand.trim();
        }
        // 步骤3: 如果关键词仍为空，使用资源ID作为备选
        if (keyword.isEmpty() && resourceId != null) {
            keyword = resourceId;
        }
        return keyword;
    }

    /** Kerberos 调试面板：手动 AP 探测（action=1 查询） */
    private void runApReq(int action) {
        runBusinessAp(action, "1001", "", null, "");
    }


    /** 业务 AP 前检查：必须已有 ST（提示用户去 Kerberos 页执行 TGS） */
    private boolean ensureSt() {
        if (!hasSt) {
            JOptionPane.showMessageDialog(this,
                    "请先在「Kerberos 协议」模块执行 TGS 获取 ST。",
                    "需要服务票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }
    /** KDC 用户管理前检查：必须已有 TGT（登录后自动获取） */
    private boolean ensureTgt() {
        if (!hasTgt) {
            JOptionPane.showMessageDialog(this,
                    "请先登录获取 TGT。",
                    "需要认证票据", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    /**
    * 手动执行AS请求（通过Kerberos调试面板调用）
    * 用于测试或手动获取TGT
    * 
    * 注意：正常登录流程应使用 handleLogin() 方法
    */
    private void runAsReq() {
        // 从登录面板获取当前输入的账号密码
        String userId = loginPanel.currentUserId();
        String pwd = loginPanel.currentPassword();
        // 参数校验
        if (userId.isEmpty() || pwd.isEmpty()) {
            appendKerberosLog("AS 失败: 账号或口令为空");
            return;
        }
        // 后台执行AS请求
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return onAsReq(userId, pwd);
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get();
                    if (ok) {
                        // AS认证成功，更新状态和日志
                        hasTgt = true;
                        hasSt = false;
                        // 更新Kerberos调试面板的步骤状态
                         tracePanel.setStepStatus(0, "成功");  // AS-REQ
                    tracePanel.setStepStatus(1, "成功");  // AS-REP
                    tracePanel.setStepStatus(2, "待执行"); // TGS-REQ（待执行）
                    tracePanel.setStepStatus(3, "待执行"); // TGS-REP（待执行）
                        appendKerberosLog("AS 成功");
                    } else {
                        // AS认证失败，更新日志和步骤状态
                        tracePanel.setStepStatus(0, "失败");
                        tracePanel.setStepStatus(1, "失败");
                    }
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("AS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    /**
    * 执行TGS请求（Ticket Granting Service）
    * 使用已获取的TGT向KDC请求特定服务的ST（Service Ticket）
    * 这是Kerberos认证的第二步
    * 
    * 流程：TGT → KDC → ST
    */
    private void runTgsReq() {
        // 步骤1: 检查是否有TGT
        if (!hasTgt) {
            appendKerberosLog("请先完成 AS");
            return;
        }
        // 步骤2: 后台执行TGS请求
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                // 调用onTgsReq()发送TGS请求
                return onTgsReq();
            }

            @Override
            protected void done() {
                try {
                    boolean ok = get(); // 获取请求结果
                    if (ok) {
                        // TGS成功
                        hasSt = true;
                       // 更新Kerberos调试面板的步骤状态
                       tracePanel.setStepStatus(2, "成功");  // TGS-REQ步骤
                       tracePanel.setStepStatus(3, "成功");  // TGS-REP步骤
                        appendKerberosLog("TGS 成功，已获取 ST");
                    } else {
                        // TGS失败
                        tracePanel.setStepStatus(2, "失败");
                        tracePanel.setStepStatus(3, "失败");
                    }
                    // 刷新票据显示面板
                    refreshTicketPanel();
                } catch (Exception e) {
                    appendKerberosLog("TGS 异常: " + e.getMessage());
                }
            }
        }.execute();
    }

    /**
    * 刷新Kerberos调试面板中的票据信息显示
    * 显示TGT和ST的有无及过期时间
    */
    private void refreshTicketPanel() {
        tracePanel.refreshTickets(hasTgt, formatTime(kerberos.tgtExpireAtMillis()), hasSt,
                formatTime(kerberos.stExpireAtMillis()));
    }
    
    /** 毫秒时间戳 → yyyy-MM-dd HH:mm:ss */
    private String formatTime(long epoch) {
        if (epoch <= 0) {
            return "-";
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(TIME_FMT);
    }
   
    /**
    * 追加Kerberos协议日志
    * 同时更新两个地方：
    * 1. Kerberos调试面板的日志区域
    * 2. 登录面板的日志区域
    * 
    * @param message 日志消息
    */
    private void appendKerberosLog(String message) {
        // 使用SwingUtilities.invokeLater确保日志更新在事件调度线程执行，避免线程安全问题
        SwingUtilities.invokeLater(() -> {
            // 日志格式： [时间] 消息内容
            String line = "[" + LocalDateTime.now().format(TIME_FMT) + "] " + message;
            // 更新Kerberos调试面板
            tracePanel.appendLog(line);
            // 更新登录面板（用于显示AS认证日志）
            loginPanel.appendLog(message);
        });
    }

    /**
     * 执行AS请求（Authentication Service）
     * 向KDC请求TGT（Ticket Granting Ticket）
     */
    private boolean onAsReq(String userId, String password) {
        try {
            // 调用Kerberos服务发送AS请求
            return kerberos.sendAsRequest(userId, password, true);
        } catch (Exception e) {
            appendKerberosLog("AS 错误: " + e.getMessage());
            return false;
        }
    }

    /**
     * 执行TGS请求（Ticket Granting Service）
     * 使用TGT向KDC请求特定服务的ST（Service Ticket）
     */
    private boolean onTgsReq() {
        try {
            return kerberos.sendTgsRequest(true);
        } catch (Exception e) {
            appendKerberosLog("TGS 错误: " + e.getMessage());
            return false;
        }
    }

    /**
    * 执行AP请求（Application Service）
    * 使用ST向Library Server发起业务请求
    * 这是Kerberos认证的第三步
    * 
    * @param keyword 搜索关键词或业务参数
    * @param levelFilter 权限级别过滤
    * @param action 操作类型
    * @return AP请求结果
    */
    private ApResult onApReq(String keyword, Integer levelFilter, int action) {
        try {
            KerberosClientService.ApExchangeResult r =
                    kerberos.sendApRequest(keyword, levelFilter, true, action);
            return new ApResult(r.success(), r.payload(), r.displayText());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "无响应（可能超时或服务端防重放静默丢弃，请退出重登并重新 TGS 后再试）";
            }
            return new ApResult(false, null, "访问失败: " + msg);
        }
    }

    /**
    * 根据用户权限级别调整UI显示
    * 控制导航菜单的启用/禁用状态
    * 
    * 权限级别说明：
    * - 级别1: 普通读者（只能访问首页、图书管理、Kerberos调试）
    * - 级别2: 图书馆馆员（额外访问馆员工作台）
    * - 级别3: 超级管理员（访问所有模块）
    * 
    * @param level 用户权限级别（1-3）
    */
    private void applyRoleUi(int level) {
        // 保存当前用户级别
        loggedInUserLevel = level;
        // 设置角色名称显示
        String roleName = switch (level) {
            case 3 -> "超级管理员";
            case 2 -> "图书馆馆员";
            default -> "普通读者";
        };
        roleLabel.setText("角色: " + roleName + " (L" + level + ")");
        // 根据权限级别启用/禁用导航按钮
        for (Map.Entry<String, JButton> e : navButtons.entrySet()) {
            int min = (int) e.getValue().getClientProperty("minLevel");
            e.getValue().setEnabled(level >= min);
        }
    }

    /**
     * AP 请求结果（UI 层封装）
     * @param success 是否成功
     * @param payload 解析后的 ApResponsePayload
     * @param displayText 格式化后的展示文本
     */
    private record ApResult(boolean success, ApResponsePayload payload, String displayText) {
    }

    /**
     * 程序主入口（JVM 启动点）
     * 流程：EDT 线程 → 换主题 → new ClientUI()（内部 ClientSettings.load）→ 显示窗口
     */
    public static void main(String[] args) {
        // Swing 规定：UI 必须在事件分发线程 EDT 中创建
        SwingUtilities.invokeLater(() -> {
            try {
                // 安装 FlatLaf 浅色主题（失败则忽略，用系统默认外观）
                FlatLightLaf.setup();
                UIManager.put("defaultFont", new FontUIResource(UiTheme.UI_FONT));
            } catch (Exception ignored) {
            }
            try {
                // 构造主窗口：第 1 步 ClientSettings.load()，第 2 步 new KerberosClientService
                ClientUI ui = new ClientUI();
                ui.setVisible(true);  // 显示登录界面
            } catch (Exception e) {
                // 配置/RSA 加载失败等会在这里弹窗（如 server-public.pem 读不到）
                JOptionPane.showMessageDialog(null, "启动失败: " + e.getMessage(), "错误",
                        JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
