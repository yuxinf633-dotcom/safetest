package com.netclass.library.common.dto;

/**
 * BusinessRequest - AP 内层业务请求（先 JSON 再 DES 密封为 businessPayload）
 *
 * @param resourceId   资源 ID（如 1001）
 * @param action       见 ActionCodes（1 查询、2 下载…）
 * @param resourceHint 扩展命令串（审批、冻结等）
 * @param levelFilter  查询时按等级过滤，可 null
 */
public record BusinessRequest(
        int resourceId,
        int action,
        String resourceHint,
        Integer levelFilter
) {
}
