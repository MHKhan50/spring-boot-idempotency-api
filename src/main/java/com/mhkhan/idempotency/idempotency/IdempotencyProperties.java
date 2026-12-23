package com.mhkhan.idempotency.idempotency;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * @param ttl             how long a completed response is replayed for the same key
 * @param cleanupInterval how often expired keys are deleted
 * @param paths           Ant patterns of the endpoints whose POST requests need an Idempotency-Key
 */
@ConfigurationProperties(prefix = "app.idempotency")
public record IdempotencyProperties(Duration ttl, Duration cleanupInterval, List<String> paths) {
}
