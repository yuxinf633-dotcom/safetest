package com.netclass.library.server.service;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.ApWireResponse;
import com.netclass.library.common.dto.AuditSignatureRecord;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.NonRepudiationEvidence;
import com.netclass.library.server.book.BookEntity;
import com.netclass.library.server.audit.AuditRepository;
import com.netclass.library.server.authz.AuthorizationResult;
import com.netclass.library.server.authz.AuthorizationService;
import com.netclass.library.server.business.LibraryBusinessService;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceEntity;
import com.netclass.library.server.resource.ResourceFileLoader;
import com.netclass.library.server.resource.ResourceRepository;
import com.netclass.library.server.security.NonRepudiationService;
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
    private final NonRepudiationService nonRepudiation;

    public LibraryApService(
            LibrarySettings settings,
            ResourceRepository resourceRepository,
            NonRepudiationService nonRepudiation
    ) {
        this.settings = settings;
        this.resourceRepository = resourceRepository;
        this.nonRepudiation = nonRepudiation;
        this.audit = AuditRepository.create(settings);
        this.businessService = new LibraryBusinessService(settings, audit, nonRepudiation);
        this.revocations = RevocationRepository.create(settings);
    }

    public String handle(ApAuthenticationService.ApAuthContext ctx, boolean externalNetwork) {
        var ticket = ctx.ticket();
        var request = ctx.businessRequest();
        var evidence = ctx.nonRepudiation();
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
                    null,
                    evidence
            );
        }

        if (action >= ActionCodes.BORROW_APPLY) {
            LibraryBusinessService.BusinessOutcome outcome =
                    businessService.dispatch(ticket, request, externalNetwork);
            return finishAndBuild(outcome.status(), outcome.message(), null, ticket, externalNetwork, action,
                    request.resourceId(), outcome.result(), evidence);
        }

        ResourceEntity resource = resolveResource(request);
        AuthorizationResult authz = authorizationService.authorizeAccess(
                ticket.userLevel(), request.action(), externalNetwork, resource);
        if (!authz.allowed()) {
            return finishAndBuild(authz.status(), authz.message(), resource, ticket, externalNetwork,
                    action, request.resourceId(), null, evidence);
        }

        BusinessResultPayload businessResult = null;
        if (action == ActionCodes.QUERY && request.resourceHint() != null) {
            List<String> matches = businessService.searchBooks(request.resourceHint(), request.levelFilter()).stream()
                    .map(this::formatBookLine)
                    .toList();
            businessResult = BusinessResultPayload.lines("bookSearch", "图书检索结果", matches);
        }
        return finishAndBuild(StatusCodes.SUCCESS, "Library Server AP_REQ accepted",
                resource, ticket, externalNetwork, action, request.resourceId(), businessResult, evidence);
    }

    private String finishAndBuild(
            int status,
            String message,
            ResourceEntity resource,
            DecryptedTicket ticket,
            boolean externalNetwork,
            int action,
            int requestResourceId,
            BusinessResultPayload businessResult,
            NonRepudiationEvidence evidence
    ) {
        Integer auditedResourceId = auditResourceId(resource, requestResourceId);
        String detail = message + (businessResult == null ? "" : " | " + businessResult);
        SignedWireAp wire = buildSignedApJson(status, message, resource, ticket, externalNetwork, action, null, businessResult);
        boolean clientVerified = evidence != null
                && nonRepudiation.verifyStoredClientSignature(
                ticket.clientId(), evidence.clientCanonical(), evidence.clientSignature());
        boolean serverVerified = nonRepudiation.verifyStoredServerSignature(
                wire.serverCanonical(), wire.serverSignature());
        AuditSignatureRecord signatures = evidence == null
                ? AuditSignatureRecord.unsigned()
                : new AuditSignatureRecord(
                evidence.clientSignature(),
                wire.serverSignature(),
                evidence.clientCanonical(),
                wire.serverCanonical(),
                clientVerified,
                serverVerified
        );
        audit.append(ticket.clientId(), action, status, externalNetwork ? "EXTERNAL" : "INTERNAL",
                auditedResourceId, detail, signatures);
        return wire.wireJson();
    }

    /** 审计日志中的 resource_id：有图书/资源时用正数 ID，否则写 NULL */
    private static Integer auditResourceId(ResourceEntity resource, int requestResourceId) {
        if (resource != null) {
            int id = resource.resourceId();
            return id > 0 ? id : null;
        }
        return requestResourceId > 0 ? requestResourceId : null;
    }

    private record SignedWireAp(
            String wireJson,
            String serverSignature,
            String serverCanonical
    ) {
    }

    private ResourceEntity resolveResource(com.netclass.library.common.dto.BusinessRequest request) {
        if (request.resourceHint() != null && !request.resourceHint().isBlank()) {
            return resourceRepository.findByHint(request.resourceHint(), request.levelFilter());
        }
        return request.resourceId() > 0 ? resourceRepository.findById(request.resourceId()) : null;
    }

    private SignedWireAp buildSignedApJson(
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
        return wrapPayload(payload, ticket).wireJson();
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

    private SignedWireAp wrapPayload(ApResponsePayload payload, DecryptedTicket ticket) {
        String plain = payload.toJson();
        NonRepudiationService.SignedResponse signed = nonRepudiation.signServerResponse(
                payload.clientId() == null ? "" : payload.clientId(),
                payload.action(),
                payload.status(),
                plain
        );
        String wireJson;
        if (ticket != null && ticket.sessionKey() != null) {
            try {
                String encrypted = SessionCrypto.sealToBase64(
                        plain.getBytes(StandardCharsets.UTF_8),
                        ticket.sessionKey()
                );
                wireJson = new ApWireResponse(encrypted, null, signed.serverSignature(), signed.responseTimestamp()).toJson();
            } catch (Exception e) {
                throw new IllegalStateException("AP_REP DES encryption failed", e);
            }
        } else {
            wireJson = new ApWireResponse(null, plain, signed.serverSignature(), signed.responseTimestamp()).toJson();
        }
        return new SignedWireAp(wireJson, signed.serverSignature(), signed.serverCanonical());
    }
}
