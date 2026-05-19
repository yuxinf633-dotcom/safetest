package com.netclass.library.server.service;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.ApWireResponse;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.server.book.BookEntity;
import com.netclass.library.server.audit.AuditRepository;
import com.netclass.library.server.authz.AuthorizationResult;
import com.netclass.library.server.authz.AuthorizationService;
import com.netclass.library.server.business.LibraryBusinessService;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceEntity;
import com.netclass.library.server.resource.ResourceFileLoader;
import com.netclass.library.server.resource.ResourceRepository;
import com.netclass.library.server.security.RevocationRepository;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * AP business layer: resource query/download plus library workflows.
 */
public final class LibraryApService {

    private final LibrarySettings settings;
    private final ResourceRepository resourceRepository;
    private final AuthorizationService authorizationService = new AuthorizationService();
    private final LibraryBusinessService businessService;
    private final RevocationRepository revocations;
    private final AuditRepository audit;

    public LibraryApService(LibrarySettings settings, ResourceRepository resourceRepository) {
        this.settings = settings;
        this.resourceRepository = resourceRepository;
        this.businessService = new LibraryBusinessService(settings);
        this.revocations = RevocationRepository.create(settings);
        this.audit = AuditRepository.create(settings);
    }

    public String handle(ApAuthenticationService.ApAuthContext ctx, boolean externalNetwork) {
        var ticket = ctx.ticket();
        var request = ctx.businessRequest();
        int action = request.action();
        if (revocations.isTicketRevoked(ticket.clientId(), ticket.issuedAt())) {
            return finishAndBuild(
                    StatusCodes.ERR_TICKET_EXPIRED,
                    "Account was forced offline; ticket revoked",
                    null,
                    ticket,
                    externalNetwork,
                    action,
                    request.resourceId(),
                    null
            );
        }

        if (action >= ActionCodes.BORROW_APPLY) {
            LibraryBusinessService.BusinessOutcome outcome =
                    businessService.dispatch(ticket, request, externalNetwork);
            return buildApJson(outcome.status(), outcome.message(), null, ticket, externalNetwork, action,
                    null, outcome.result());
        }

        ResourceEntity resource = resolveResource(request);
        AuthorizationResult authz = authorizationService.authorizeAccess(
                ticket.userLevel(), request.action(), externalNetwork, resource);
        if (!authz.allowed()) {
            return finishAndBuild(authz.status(), authz.message(), resource, ticket, externalNetwork,
                    action, request.resourceId(), null);
        }

        BusinessResultPayload businessResult = null;
        if (action == ActionCodes.QUERY && request.resourceHint() != null) {
            List<String> matches = businessService.searchBooks(request.resourceHint(), request.levelFilter()).stream()
                    .map(this::formatBookLine)
                    .toList();
            businessResult = BusinessResultPayload.lines("bookSearch", "图书检索结果", matches);
        }
        return finishAndBuild(StatusCodes.SUCCESS, "Library Server AP_REQ accepted",
                resource, ticket, externalNetwork, action, request.resourceId(), businessResult);
    }

    private String finishAndBuild(
            int status,
            String message,
            ResourceEntity resource,
            DecryptedTicket ticket,
            boolean externalNetwork,
            int action,
            Integer requestResourceId,
            BusinessResultPayload businessResult
    ) {
        Integer auditedResourceId = resource == null ? requestResourceId : resource.resourceId();
        audit.append(ticket.clientId(), action, status, externalNetwork ? "EXTERNAL" : "INTERNAL",
                auditedResourceId, message + (businessResult == null ? "" : " | " + businessResult));
        return buildApJson(status, message, resource, ticket, externalNetwork, action, null, businessResult);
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
            int requestedAction,
            String businessData,
            BusinessResultPayload businessResult
    ) {
        String data = null;
        String downloadBase64 = null;
        if (resource != null && status == StatusCodes.SUCCESS) {
            if (requestedAction == ActionCodes.DOWNLOAD) {
                try {
                    downloadBase64 = ResourceFileLoader.loadAsDownloadBase64(resource.storagePath());
                    data = "(download, see downloadBase64)";
                } catch (Exception e) {
                    data = "Download failed: " + e.getMessage();
                }
            } else {
                data = resource.data();
            }
            if (businessResult == null) {
                businessResult = BusinessResultPayload.attributes("resource", "资源详情", Map.of(
                        "resourceId", Integer.toString(resource.resourceId()),
                        "resourceName", resource.resourceName(),
                        "requiredLevel", Integer.toString(resource.requiredLevel())
                ));
            }
        } else if (businessData != null) {
            data = businessData;
        }

        ApResponsePayload payload = new ApResponsePayload(
                status,
                message,
                ticket.clientId(),
                ticket.userLevel(),
                externalNetwork ? "EXTERNAL" : "INTERNAL",
                requestedAction,
                resource == null ? null : resource.resourceId(),
                resource == null ? null : resource.resourceName(),
                resource == null ? null : resource.requiredLevel(),
                data,
                downloadBase64,
                businessData,
                businessResult
        );
        return wrapPayload(payload, ticket);
    }

    public String buildErrorJson(int status, String message, DecryptedTicket ticket) {
        ApResponsePayload payload = new ApResponsePayload(
                status,
                message,
                ticket == null ? null : ticket.clientId(),
                ticket == null ? 0 : ticket.userLevel(),
                null,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        return wrapPayload(payload, ticket);
    }

    private String formatBookLine(BookEntity book) {
        return book.bookId() + " | " + book.title() + " | " + book.author()
                + " | L" + book.securityLevel()
                + " | 可借 " + book.availableCount() + "/" + book.totalCount()
                + " | " + (book.onShelf() ? "在架" : "下架");
    }

    public static String buildWireError(int status, String code, String message) {
        return ErrorPayload.of(status, code, message).toJson();
    }

    private String wrapPayload(ApResponsePayload payload, DecryptedTicket ticket) {
        String plain = payload.toJson();
        if (ticket != null && ticket.sessionKey() != null) {
            try {
                String encrypted = SessionCrypto.sealToBase64(
                        plain.getBytes(StandardCharsets.UTF_8),
                        ticket.sessionKey()
                );
                return new ApWireResponse(encrypted, plain).toJson();
            } catch (Exception ignored) {
            }
        }
        return new ApWireResponse(null, plain).toJson();
    }
}
