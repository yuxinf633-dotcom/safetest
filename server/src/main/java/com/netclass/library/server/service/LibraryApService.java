package com.netclass.library.server.service;

import com.google.gson.JsonObject;
import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.server.authz.AuthorizationResult;
import com.netclass.library.server.authz.AuthorizationService;
import com.netclass.library.server.business.LibraryBusinessService;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceEntity;
import com.netclass.library.server.resource.ResourceFileLoader;
import com.netclass.library.server.resource.ResourceRepository;

import java.nio.charset.StandardCharsets;

/**
 * AP 业务层：资源查询/下载 + 借还预约管理（action 1–9）。
 */
public final class LibraryApService {

    private final LibrarySettings settings;
    private final ResourceRepository resourceRepository;
    private final AuthorizationService authorizationService = new AuthorizationService();
    private final LibraryBusinessService businessService;

    public LibraryApService(LibrarySettings settings, ResourceRepository resourceRepository) {
        this.settings = settings;
        this.resourceRepository = resourceRepository;
        this.businessService = new LibraryBusinessService(settings);
    }

    public String handle(ApAuthenticationService.ApAuthContext ctx, boolean externalNetwork) {
        var ticket = ctx.ticket();
        var request = ctx.businessRequest();
        int action = request.action();

        if (action >= ActionCodes.BORROW_APPLY) {
            LibraryBusinessService.BusinessOutcome outcome =
                    businessService.dispatch(ticket, request, externalNetwork);
            return buildApJson(outcome.status(), outcome.message(), null, ticket, externalNetwork, action, outcome.data());
        }

        ResourceEntity resource = resolveResource(request);
        AuthorizationResult authz = authorizationService.authorizeAccess(
                ticket.userLevel(), request.action(), externalNetwork, resource);
        if (!authz.allowed()) {
            return buildApJson(authz.status(), authz.message(), resource, ticket, externalNetwork, action, null);
        }
        String extra = null;
        if (action == ActionCodes.QUERY && request.resourceHint() != null) {
            extra = businessService.searchBooks(request.resourceHint(), request.levelFilter()).stream()
                    .map(b -> b.bookId() + " " + b.title() + " (L" + b.securityLevel() + ")")
                    .reduce((a, b) -> a + "\n" + b)
                    .orElse(null);
        }
        return buildApJson(StatusCodes.SUCCESS, "Library Server AP_REQ accepted",
                resource, ticket, externalNetwork, action, extra);
    }

    private ResourceEntity resolveResource(com.netclass.library.common.dto.BusinessRequest request) {
        if (request.resourceHint() != null && !request.resourceHint().isBlank()) {
            return resourceRepository.findByHint(request.resourceHint(), request.levelFilter());
        }
        return request.resourceId() > 0 ? resourceRepository.findById(request.resourceId()) : null;
    }

    private String buildApJson(
            int status,
            String message,
            ResourceEntity resource,
            com.netclass.library.common.dto.DecryptedTicket ticket,
            boolean externalNetwork,
            int requestedAction,
            String businessData
    ) {
        String dataField = "null";
        String downloadField = "null";
        if (resource != null && status == StatusCodes.SUCCESS) {
            if (requestedAction == ActionCodes.DOWNLOAD) {
                try {
                    downloadField = "\"" + escape(ResourceFileLoader.loadAsDownloadBase64(resource.storagePath())) + "\"";
                    dataField = "\"(download, see downloadBase64)\"";
                } catch (Exception e) {
                    dataField = "\"下载失败: " + escape(e.getMessage()) + "\"";
                }
            } else {
                dataField = "\"" + escape(resource.data()) + "\"";
            }
        } else if (businessData != null && status == StatusCodes.SUCCESS) {
            dataField = "\"" + escape(businessData) + "\"";
        } else if (businessData != null && status != StatusCodes.SUCCESS) {
            dataField = "\"" + escape(businessData) + "\"";
        }
        String resourcePart = resource == null
                ? "\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null"
                : "\"resourceId\":" + resource.resourceId()
                + ",\"resourceName\":\"" + escape(resource.resourceName()) + "\""
                + ",\"requiredLevel\":" + resource.requiredLevel();
        String bizPart = businessData == null ? "\"businessData\":null"
                : "\"businessData\":\"" + escape(businessData) + "\"";
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escape(message) + "\""
                + ",\"clientId\":\"" + escape(ticket.clientId()) + "\""
                + ",\"userLevel\":" + ticket.userLevel()
                + ",\"network\":\"" + (externalNetwork ? "EXTERNAL" : "INTERNAL") + "\""
                + ",\"action\":" + requestedAction
                + "," + resourcePart
                + ",\"data\":" + dataField
                + ",\"downloadBase64\":" + downloadField
                + "," + bizPart
                + "}";
        try {
            String encResponse = SessionCrypto.sealToBase64(
                    inner.getBytes(StandardCharsets.UTF_8),
                    ticket.sessionKey(),
                    settings.cryptoMode()
            );
            return "{\"encResponse\":\"" + encResponse + "\",\"plainResponse\":\"" + escape(inner) + "\"}";
        } catch (Exception e) {
            return "{\"encResponse\":null,\"plainResponse\":\"" + escape(inner) + "\"}";
        }
    }

    public String buildErrorJson(int status, String message, com.netclass.library.common.dto.DecryptedTicket ticket) {
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escape(message) + "\""
                + ",\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null,\"data\":null}";
        if (ticket != null && ticket.sessionKey() != null) {
            try {
                String enc = SessionCrypto.sealToBase64(inner.getBytes(StandardCharsets.UTF_8),
                        ticket.sessionKey(), settings.cryptoMode());
                return "{\"encResponse\":\"" + enc + "\",\"plainResponse\":\"" + escape(inner) + "\"}";
            } catch (Exception ignored) {
            }
        }
        return "{\"encResponse\":null,\"plainResponse\":\"" + escape(inner) + "\"}";
    }

    public static String buildWireError(int status, String code, String message) {
        return ErrorPayload.of(status, code, message).toJson();
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
}
