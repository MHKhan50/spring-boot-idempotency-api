# Idempotency API: safe retries for payment requests

[![CI](https://github.com/MHKhan50/spring-boot-idempotency-api/actions/workflows/ci.yml/badge.svg)](https://github.com/MHKhan50/spring-boot-idempotency-api/actions/workflows/ci.yml)

A Spring Boot payments API that a client can retry without charging twice. A network timeout does not tell the
client whether its payment went through; with an `Idempotency-Key` header it can simply send the same request again,
and the server returns the original result instead of creating a second payment.

**Stack:** Java 17, Spring Boot 3.3, Spring Data JPA, H2 (swap the datasource for PostgreSQL in production), Maven.

## How a key is handled

| Situation | Response |
|---|---|
| POST without `Idempotency-Key` | `400` problem details |
| First request with a key | the key is claimed, the request runs, and its response is stored |
| Same key, same body, first request finished | the stored response again, with `Idempotent-Replayed: true`; nothing runs twice |
| Same key while the first request is still running | `409` with `Retry-After: 1` |
| Same key, different body | `422`: a key identifies one operation |
| The request fails on the server (5xx or an exception) | the key is released, so the client can retry |
| Key older than the replay window (24 h by default) | treated as new; a scheduled job deletes expired keys |

Design points:
- **Race-safe claim.** The key is the primary key of `idempotency_keys`. Two requests that arrive together both try
  to insert it; the database lets exactly one through, and the other gets `409` or the replayed result.
- **Payload fingerprint.** Each key stores a SHA-256 of method, path and body, so a reused key with a different
  request is rejected rather than silently answered with someone else's result.
- **Client errors are final, server errors are not.** A `400` for an invalid body is stored and replayed; a `500`
  releases the key.
- **No retry logic in controllers.** One servlet filter covers every path listed in `app.idempotency.paths`.
- **Errors as problem details** (`application/problem+json`, RFC 9457), with field errors for invalid bodies.

## Run

```bash
mvn spring-boot:run
```

```bash
KEY=$(uuidgen)
curl -i -X POST localhost:8080/api/payments \
  -H "Content-Type: application/json" -H "Idempotency-Key: $KEY" \
  -d '{"amountMinor":2500,"currency":"GBP","reference":"INV-1001"}'
# send the same command again: same 201 body, plus "Idempotent-Replayed: true"
```

Or with Docker:

```bash
docker build -t idempotency-api . && docker run -p 8080:8080 idempotency-api
```

## Endpoints

| Method | Path | Notes |
|---|---|---|
| `POST` | `/api/payments` | needs `Idempotency-Key` (8–255 characters: letters, digits, `.` `_` `:` `-`) |
| `GET` | `/api/payments/{id}` | `404` problem details if unknown |
| `GET` | `/actuator/health` | health check |

Amounts are in minor units (pence, cents), so no rounding is involved.

## Configuration

| Property | Default | Meaning |
|---|---|---|
| `app.idempotency.ttl` | `PT24H` | how long a response is replayed for the same key |
| `app.idempotency.cleanup-interval` | `PT10M` | how often expired keys are deleted |
| `app.idempotency.paths` | `/api/payments` | Ant patterns whose POST requests need a key |

## Tests

`mvn verify` runs integration tests with MockMvc against the real filter and database: first request, replay,
reused key with a different body, missing and malformed keys, a key still in progress, replayed validation errors,
key expiry and cleanup, and eight concurrent retries that must create exactly one payment.

## Limitations

- **Keys are global.** A key is not tied to a client or account, because the demo has no authentication; two
  clients that pick the same key would collide. A real service scopes keys to the authenticated caller.
- **In-memory database by default.** H2 keeps keys and payments only while the process runs; use PostgreSQL (or
  another shared database) for more than one instance or for anything that must survive a restart.
- **Responses are stored in full** until they expire, so storage grows with traffic and response size.
- **The cleanup job runs on every instance.** Deleting expired keys twice is harmless, but with many replicas a
  single scheduler (or a database job) is tidier.
- No authentication, rate limiting or real payment provider: the payment itself is a database row.

## Licence

MIT.

## Authors

**Muzammal Hussain**

Software engineer, data scientist and AI researcher based in Glasgow, United Kingdom (ORCID: [0009-0001-2570-5686](https://orcid.org/0009-0001-2570-5686)).
