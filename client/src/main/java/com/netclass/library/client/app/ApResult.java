package com.netclass.library.client.app;

import com.netclass.library.common.dto.ApResponsePayload;

/** AP 请求结果（UI 层封装） */
public record ApResult(boolean success, ApResponsePayload payload, String displayText) {
}
