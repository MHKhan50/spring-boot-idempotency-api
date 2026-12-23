package com.mhkhan.idempotency.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Makes POST requests on the configured paths safe to retry.
 *
 * <ul>
 *   <li>No Idempotency-Key header: 400.</li>
 *   <li>First request with a key: claims the key, runs the request and stores the response.</li>
 *   <li>Same key, same payload, request finished: the stored response is returned again
 *       (header {@code Idempotent-Replayed: true}) and nothing runs twice.</li>
 *   <li>Same key while the first request is still running: 409 with {@code Retry-After}.</li>
 *   <li>Same key with a different payload: 422, because the key must identify one operation.</li>
 *   <li>The request fails on the server (5xx or an exception): the key is released so the client can retry.</li>
 * </ul>
 */
@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED = "Idempotent-Replayed";
    private static final Pattern VALID_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,255}");

    private final IdempotencyStore store;
    private final IdempotencyProperties properties;
    private final ObjectMapper mapper;
    private final AntPathMatcher matcher = new AntPathMatcher();

    public IdempotencyFilter(IdempotencyStore store, IdempotencyProperties properties, ObjectMapper mapper) {
        this.store = store;
        this.properties = properties;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return properties.paths().stream().noneMatch(p -> matcher.match(p, path));
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String key = request.getHeader(HEADER);
        if (key == null || key.isBlank()) {
            problem(response, HttpStatus.BAD_REQUEST, "Idempotency-Key required",
                    "POST requests to this endpoint need an Idempotency-Key header, for example a UUID.");
            return;
        }
        if (!VALID_KEY.matcher(key).matches()) {
            problem(response, HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key",
                    "The key must be 8 to 255 characters: letters, digits, '.', '_', ':' or '-'.");
            return;
        }

        CachedBodyRequest cached = new CachedBodyRequest(request);
        String hash = fingerprint(request.getMethod(), request.getRequestURI(), cached.body());

        Optional<IdempotencyRecord> existing = store.find(key);
        if (existing.isPresent() && store.isExpired(existing.get())) {
            store.release(key);
            existing = Optional.empty();
        }
        if (existing.isEmpty()) {
            try {
                store.insert(key, hash);
            } catch (DataIntegrityViolationException raced) {
                existing = store.find(key);
                if (existing.isEmpty()) {           // claimed and released between the two calls
                    inProgress(response);
                    return;
                }
            }
        }
        if (existing.isPresent()) {
            answerFromRecord(existing.get(), hash, response);
            return;
        }

        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(cached, wrapped);
        } catch (IOException | ServletException | RuntimeException e) {
            store.release(key);
            throw e;
        }
        int status = wrapped.getStatus();
        if (status >= 500) {
            store.release(key);
        } else {
            store.complete(key, status, new String(wrapped.getContentAsByteArray(), StandardCharsets.UTF_8),
                    wrapped.getContentType(), wrapped.getHeader(HttpHeaders.LOCATION));
        }
        wrapped.copyBodyToResponse();
    }

    private void answerFromRecord(IdempotencyRecord record, String hash, HttpServletResponse response) throws IOException {
        if (!record.getRequestHash().equals(hash)) {
            problem(response, HttpStatus.UNPROCESSABLE_ENTITY, "Idempotency-Key reused",
                    "This key was already used with a different request. Use a new key for a new operation.");
        } else if (record.getStatus() == IdempotencyRecord.Status.IN_PROGRESS) {
            inProgress(response);
        } else {
            response.setStatus(record.getResponseStatus());
            response.setHeader(REPLAYED, "true");
            if (record.getResponseContentType() != null) {
                response.setContentType(record.getResponseContentType());
            }
            if (record.getResponseLocation() != null) {
                response.setHeader(HttpHeaders.LOCATION, record.getResponseLocation());
            }
            byte[] body = record.getResponseBody() == null ? new byte[0]
                    : record.getResponseBody().getBytes(StandardCharsets.UTF_8);
            response.setContentLength(body.length);
            response.getOutputStream().write(body);
        }
    }

    private void inProgress(HttpServletResponse response) throws IOException {
        response.setHeader(HttpHeaders.RETRY_AFTER, "1");
        problem(response, HttpStatus.CONFLICT, "Request in progress",
                "A request with this Idempotency-Key is still being processed. Retry shortly.");
    }

    private void problem(HttpServletResponse response, HttpStatus status, String title, String detail) throws IOException {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setTitle(title);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getOutputStream().write(mapper.writeValueAsBytes(p));
    }

    static String fingerprint(String method, String path, byte[] body) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update((method.toUpperCase() + " " + path + "\n").getBytes(StandardCharsets.UTF_8));
            sha.update(body);
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
