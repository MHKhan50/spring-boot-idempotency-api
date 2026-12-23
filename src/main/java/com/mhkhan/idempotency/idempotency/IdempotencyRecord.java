package com.mhkhan.idempotency.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;

/**
 * One Idempotency-Key. The key is the primary key, so two requests racing with the same key cannot both claim it:
 * the second insert fails on the database constraint.
 */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord implements Persistable<String> {

    public enum Status { IN_PROGRESS, COMPLETED }

    @Id
    @Column(name = "idempotency_key", length = 255)
    private String key;

    /** SHA-256 of method, path and body: the same key with a different payload is rejected. */
    @Column(nullable = false, length = 64)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    private Integer responseStatus;

    @Lob
    private String responseBody;

    private String responseContentType;

    private String responseLocation;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    @Transient
    private boolean isNew;

    protected IdempotencyRecord() {
    }

    static IdempotencyRecord claim(String key, String requestHash, Instant now, Instant expiresAt) {
        IdempotencyRecord r = new IdempotencyRecord();
        r.key = key;
        r.requestHash = requestHash;
        r.status = Status.IN_PROGRESS;
        r.createdAt = now;
        r.expiresAt = expiresAt;
        r.isNew = true;
        return r;
    }

    void complete(int status, String body, String contentType, String location) {
        this.status = Status.COMPLETED;
        this.responseStatus = status;
        this.responseBody = body;
        this.responseContentType = contentType;
        this.responseLocation = location;
    }

    @Override
    public String getId() { return key; }

    /** Always insert a new key rather than merging into an existing row. */
    @Override
    public boolean isNew() { return isNew; }

    public String getKey() { return key; }
    public String getRequestHash() { return requestHash; }
    public Status getStatus() { return status; }
    public Integer getResponseStatus() { return responseStatus; }
    public String getResponseBody() { return responseBody; }
    public String getResponseContentType() { return responseContentType; }
    public String getResponseLocation() { return responseLocation; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
}
