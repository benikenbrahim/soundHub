package com.soundhub.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicenseMessage(int version, String type, UUID messageId, UUID correlationId,
                             Instant occurredAt, UUID orderId, UUID trackId, UUID paymentId,
                             UUID requestId, UUID licenseId, String failureReason, String ownerUid) implements PurchaseMessage {

    public static final String REQUESTED = "LicenseRequested";
    public static final String ISSUED = "LicenseIssued";
    public static final String FAILED = "LicenseFailed";

    public LicenseMessage {
        if (ownerUid != null && !ownerUid.matches("[!-~]{1,128}")) {
            throw new IllegalArgumentException("Invalid license owner");
        }
        if (version != 1 || type == null || messageId == null || orderId == null || trackId == null
                || paymentId == null || occurredAt == null || !orderId.equals(correlationId)) {
            throw new IllegalArgumentException("Invalid license message envelope");
        }
        boolean valid = switch (type) {
            case REQUESTED -> requestId == null && licenseId == null && failureReason == null;
            case ISSUED -> requestId != null && licenseId != null && failureReason == null;
            case FAILED -> requestId != null && licenseId == null && failureReason != null && !failureReason.isBlank();
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Invalid license message payload");
        }
    }

    public static LicenseMessage request(UUID orderId, UUID trackId, UUID paymentId) {
        return request(orderId, trackId, paymentId, null);
    }

    public static LicenseMessage request(UUID orderId, UUID trackId, UUID paymentId, String ownerUid) {
        return new LicenseMessage(1, REQUESTED, UUID.randomUUID(), orderId, Instant.now(),
                orderId, trackId, paymentId, null, null, null, ownerUid);
    }

    public LicenseMessage result(UUID licenseId, String failureReason) {
        if (!REQUESTED.equals(type)) {
            throw new IllegalStateException("Expected a license request");
        }
        return new LicenseMessage(1, failureReason == null ? ISSUED : FAILED, UUID.randomUUID(),
                correlationId, Instant.now(), orderId, trackId, paymentId, messageId, licenseId, failureReason, ownerUid);
    }
}
