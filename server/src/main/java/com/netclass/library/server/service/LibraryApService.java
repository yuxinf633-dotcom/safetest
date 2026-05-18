package com.netclass.library.server.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.server.authz.AuthorizationResult;
import com.netclass.library.server.authz.AuthorizationService;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceEntity;
import com.netclass.library.server.resource.ResourceFileLoader;
import com.netclass.library.server.resource.ResourceRepository;

import java.nio.charset.StandardCharsets;

/**
 * AP 业务层：资源解析、鉴权、组装 AP_REP JSON。
 */
public final class LibraryApService {

    private final LibrarySettings settings;
    private final ResourceRepository resourceRepository;
    private final AuthorizationService authorizationService = new AuthorizationService();

    public LibraryApService(LibrarySettings settings, ResourceRepository resourceRepository) {
        this.settings = settings;
        this.resourceRepository = resourceRepository;
    }

    public String handle(ApAuthenticationService.ApAuthContext ctx, boolean externalNetwork) {
        var ticket = ctx.ticket();
        var request = ctx.businessRequest();

        ResourceEntity resource = resolveResource(request);
        AuthorizationResult authz = authorizationService.authorizeAccess(
                ticket.userLevel(), request.action(), externalNetwork, resource);
        if (!authz.allowed()) {
            return buildApJson(authz.status(), authz.message(), resource, ticket, externalNetwork, request.action());
        }
        return buildApJson(StatusCodes.SUCCESS, "Library Server AP_REQ accepted",
                resource, ticket, externalNetwork, request.action());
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
            DecryptedTicket ticket,
            boolean externalNetwork,
            int requestedAction
    ) {
        String dataField = "null";
        String downloadField = "null";
        if (resource != null && status == StatusCodes.SUCCESS) {
            if (requestedAction == 2) {
                try {
                    downloadField = "\"" + escape(ResourceFileLoader.loadAsDownloadBase64(resource.storagePath())) + "\"";
                    dataField = "\"(download, see downloadBase64)\"";
                } catch (Exception e) {
                    dataField = "\"下载失败: " + escape(e.getMessage()) + "\"";
                }
            } else {
                dataField = "\"" + escape(resource.data()) + "\"";
            }
        }
        String resourcePart = resource == null
                ? "\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null"
                : "\"resourceId\":" + resource.resourceId()
                + ",\"resourceName\":\"" + escape(resource.resourceName()) + "\""
                + ",\"requiredLevel\":" + resource.requiredLevel();
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escape(message) + "\""
                + ",\"clientId\":\"" + escape(ticket.clientId()) + "\""
                + ",\"userLevel\":" + ticket.userLevel()
                + ",\"network\":\"" + (externalNetwork ? "EXTERNAL" : "INTERNAL") + "\""
                + ",\"action\":" + requestedAction
                + "," + resourcePart
                + ",\"data\":" + dataField
                + ",\"downloadBase64\":" + downloadField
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

    public String buildErrorJson(int status, String message, DecryptedTicket ticket) {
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
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
