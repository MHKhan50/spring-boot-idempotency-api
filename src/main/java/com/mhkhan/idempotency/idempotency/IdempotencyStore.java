package com.mhkhan.idempotency.idempotency;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/** Database operations on keys, each in its own short transaction so that a claim is visible at once. */
@Service
public class IdempotencyStore {

    private final IdempotencyRecordRepository repository;
    private final IdempotencyProperties properties;
    private final Clock clock;

    public IdempotencyStore(IdempotencyRecordRepository repository, IdempotencyProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Insert a new IN_PROGRESS row for the key. Throws DataIntegrityViolationException if the key already exists,
     * including when another request inserted it a moment ago; the transaction is then rolled back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(String key, String requestHash) {
        Instant now = clock.instant();
        repository.saveAndFlush(IdempotencyRecord.claim(key, requestHash, now, now.plus(properties.ttl())));
    }

    public boolean isExpired(IdempotencyRecord record) {
        return !record.getExpiresAt().isAfter(clock.instant());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<IdempotencyRecord> find(String key) {
        return repository.findById(key);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(String key, int status, String body, String contentType, String location) {
        repository.findById(key).ifPresent(r -> r.complete(status, body, contentType, location));
    }

    /** Forget a key whose request failed on the server side, so the client can retry it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(String key) {
        repository.deleteById(key);
    }

    @Transactional
    public int deleteExpired() {
        return repository.deleteExpired(clock.instant());
    }
}
