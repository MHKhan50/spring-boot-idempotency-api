package com.mhkhan.idempotency.idempotency;

import com.mhkhan.idempotency.payment.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IdempotencyApiTests {

    private static final String BODY = "{\"amountMinor\":2500,\"currency\":\"GBP\",\"reference\":\"INV-1001\"}";
    private static final String OTHER_BODY = "{\"amountMinor\":9900,\"currency\":\"GBP\",\"reference\":\"INV-1002\"}";

    @TestConfiguration
    static class Clocks {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired PaymentRepository payments;
    @Autowired IdempotencyRecordRepository keys;
    @Autowired IdempotencyStore store;
    @Autowired MutableClock clock;

    @BeforeEach
    void clean() {
        keys.deleteAll();
        payments.deleteAll();
    }

    private static MockHttpServletRequestBuilder pay(String key, String body) {
        MockHttpServletRequestBuilder b = post("/api/payments").contentType(MediaType.APPLICATION_JSON).content(body);
        return key == null ? b : b.header(IdempotencyFilter.HEADER, key);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    @Test
    void firstRequestCreatesThePayment() throws Exception {
        mvc.perform(pay(newKey(), BODY))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED))
                .andExpect(jsonPath("$.amountMinor").value(2500))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void retryWithSameKeyReplaysTheResponseAndChargesOnce() throws Exception {
        String key = newKey();
        MvcResult first = mvc.perform(pay(key, BODY)).andExpect(status().isCreated()).andReturn();
        mvc.perform(pay(key, BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyFilter.REPLAYED, "true"))
                .andExpect(header().string("Location", first.getResponse().getHeader("Location")))
                .andExpect(content().json(first.getResponse().getContentAsString(), true));
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentPayloadIsRejected() throws Exception {
        String key = newKey();
        mvc.perform(pay(key, BODY)).andExpect(status().isCreated());
        mvc.perform(pay(key, OTHER_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Idempotency-Key reused"));
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void missingKeyIsRejected() throws Exception {
        mvc.perform(pay(null, BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Idempotency-Key required"));
        assertThat(payments.count()).isZero();
    }

    @Test
    void malformedKeyIsRejected() throws Exception {
        mvc.perform(pay("short", BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid Idempotency-Key"));
    }

    @Test
    void keyStillInProgressGetsConflictWithRetryAfter() throws Exception {
        String key = newKey();
        store.insert(key, IdempotencyFilter.fingerprint("POST", "/api/payments", BODY.getBytes(StandardCharsets.UTF_8)));
        mvc.perform(pay(key, BODY))
                .andExpect(status().isConflict())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.title").value("Request in progress"));
        assertThat(payments.count()).isZero();
    }

    @Test
    void validationErrorsAreProblemDetailsAndAreReplayed() throws Exception {
        String key = newKey();
        String bad = "{\"amountMinor\":-5,\"currency\":\"gbp\",\"reference\":\"\"}";
        mvc.perform(pay(key, bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amountMinor").exists())
                .andExpect(jsonPath("$.errors.currency").value("must be a three-letter ISO 4217 code"))
                .andExpect(jsonPath("$.errors.reference").exists());
        mvc.perform(pay(key, bad))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(IdempotencyFilter.REPLAYED, "true"));
    }

    @Test
    void expiredKeyCanBeUsedAgain() throws Exception {
        String key = newKey();
        mvc.perform(pay(key, BODY)).andExpect(status().isCreated());
        clock.advance(Duration.ofHours(25));
        mvc.perform(pay(key, OTHER_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED))
                .andExpect(jsonPath("$.amountMinor").value(9900));
        assertThat(payments.count()).isEqualTo(2);
    }

    @Test
    void cleanupDeletesOnlyExpiredKeys() throws Exception {
        mvc.perform(pay(newKey(), BODY)).andExpect(status().isCreated());
        clock.advance(Duration.ofHours(25));
        mvc.perform(pay(newKey(), OTHER_BODY)).andExpect(status().isCreated());
        assertThat(store.deleteExpired()).isEqualTo(1);
        assertThat(keys.count()).isEqualTo(1);
    }

    @Test
    void concurrentRetriesCreateExactlyOnePayment() throws Exception {
        String key = newKey();
        int n = 8;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            calls.add(() -> {
                start.await();
                return mvc.perform(pay(key, BODY)).andReturn().getResponse().getStatus();
            });
        }
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> c : calls) {
            futures.add(pool.submit(c));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get());
        }
        pool.shutdown();
        assertThat(statuses).allMatch(s -> s == 201 || s == 409);
        assertThat(statuses).contains(201);
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void getReturnsThePaymentAndUnknownIdsAre404() throws Exception {
        MvcResult created = mvc.perform(pay(newKey(), BODY)).andExpect(status().isCreated()).andReturn();
        mvc.perform(get(created.getResponse().getHeader("Location")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("INV-1001"));
        mvc.perform(get("/api/payments/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Payment not found"));
    }
}
