package com.mhkhan.idempotency.idempotency;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes keys whose replay window has passed, so the table does not grow without bound. */
@Component
public class ExpiredKeyCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredKeyCleanup.class);
    private final IdempotencyStore store;

    public ExpiredKeyCleanup(IdempotencyStore store) {
        this.store = store;
    }

    @Scheduled(fixedDelayString = "${app.idempotency.cleanup-interval}")
    public void run() {
        int removed = store.deleteExpired();
        if (removed > 0) {
            log.info("Removed {} expired idempotency keys", removed);
        }
    }
}
