package com.netclass.library.common.dto;

/**
 * Library business request carried inside AP_REQ.
 */
public record BusinessRequest(
        int resourceId,
        int action,
        String resourceHint,
        Integer levelFilter
) {
}
