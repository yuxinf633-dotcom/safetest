package com.netclass.library.client.app;

/** 馆员 AP 回调后结果分发模式 */
public enum StaffResultMode {
    NONE,
    AUDIT_PANEL,
    RETURN_PANEL,
    AUDIT_PANEL_DIALOG,
    RESERVATION_PANEL,
    RESERVATION_PANEL_DIALOG,
    SHELF_PANEL_DIALOG,
    SHELF_CATALOG_PANEL,
    ORDER_BORROW_QUERY,
    ORDER_RETURN_QUERY
}
