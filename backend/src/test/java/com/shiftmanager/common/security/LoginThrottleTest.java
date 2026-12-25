package com.shiftmanager.common.security;

import com.shiftmanager.common.error.TooManyAttemptsException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginThrottleTest {

    /** Reloj que se puede adelantar. */
    static class MovableClock extends Clock {
        Instant now = Instant.parse("2026-12-17T12:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static MockHttpServletRequest from(String ip) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.addHeader("X-Forwarded-For", ip + ", 10.0.0.1");
        return r;
    }

    private static void failOnce(LoginThrottle t, String email, String ip) {
        assertThatThrownBy(() -> t.attempt(email, from(ip), () -> { throw new BadCredentialsException("x"); }))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void locksAnEmailAfterTheLimitUntilTheWindowEnds() {
        MovableClock clock = new MovableClock();
        LoginThrottle t = new LoginThrottle(3, 0, Duration.ofMinutes(15), clock);
        for (int i = 0; i < 3; i++) failOnce(t, "Ana@x.com", "1.1.1.1");
        assertThatThrownBy(() -> t.attempt("ana@x.com", from("2.2.2.2"), () -> "ok"))
                .isInstanceOf(TooManyAttemptsException.class)
                .satisfies(ex -> assertThat(((TooManyAttemptsException) ex).retryAfterSeconds()).isEqualTo(900));
        clock.now = clock.now.plus(Duration.ofMinutes(15));
        assertThat(t.attempt("ana@x.com", from("1.1.1.1"), () -> "ok")).isEqualTo("ok");
    }

    @Test
    void successClearsTheFailuresOfThatEmail() {
        LoginThrottle t = new LoginThrottle(3, 0, Duration.ofMinutes(15), new MovableClock());
        failOnce(t, "ana@x.com", "1.1.1.1");
        failOnce(t, "ana@x.com", "1.1.1.1");
        t.attempt("ana@x.com", from("1.1.1.1"), () -> "ok");
        failOnce(t, "ana@x.com", "1.1.1.1");
        failOnce(t, "ana@x.com", "1.1.1.1");
        assertThat(t.attempt("ana@x.com", from("1.1.1.1"), () -> "ok")).isEqualTo("ok");
    }

    @Test
    void anIntermediateStepDoesNotClearTheFailures() {
        LoginThrottle t = new LoginThrottle(3, 0, Duration.ofMinutes(15), new MovableClock());
        failOnce(t, "ana@x.com", "1.1.1.1");
        failOnce(t, "ana@x.com", "1.1.1.1");
        // La contraseña correcta sin el código no cuenta como fallo, pero tampoco reinicia la cuenta
        for (int i = 0; i < 3; i++) t.attempt("ana@x.com", from("1.1.1.1"), () -> "falta el código", r -> false);
        failOnce(t, "ana@x.com", "1.1.1.1");
        assertThatThrownBy(() -> t.attempt("ana@x.com", from("1.1.1.1"), () -> "ok"))
                .isInstanceOf(TooManyAttemptsException.class);
    }

    @Test
    void aSimultaneousBurstDoesNotPassTheLimit() throws Exception {
        LoginThrottle t = new LoginThrottle(3, 0, Duration.ofMinutes(15), new MovableClock());
        var tried = new java.util.concurrent.atomic.AtomicInteger();
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(20)) {
            var results = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 20; i++) results.add(pool.submit(() -> {
                try {
                    t.attempt("ana@x.com", from("1.1.1.1"), () -> {
                        tried.incrementAndGet();
                        try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        throw new BadCredentialsException("x");
                    });
                } catch (BadCredentialsException | TooManyAttemptsException expected) { /* rechazado */ }
            }));
            long rejected = 0;
            for (long end = System.nanoTime() + 10_000_000_000L; rejected < 17 && System.nanoTime() < end; Thread.sleep(5)) {
                rejected = results.stream().filter(java.util.concurrent.Future::isDone).count();
            }
            release.countDown();
            for (var r : results) r.get();
        }
        assertThat(tried.get()).isEqualTo(3);
    }

    @Test
    void ipLimitOnlyWhenEnabled() {
        LoginThrottle off = new LoginThrottle(100, 0, Duration.ofMinutes(15), new MovableClock());
        for (int i = 0; i < 5; i++) failOnce(off, "u" + i + "@x.com", "1.1.1.1");
        assertThat(off.attempt("otro@x.com", from("1.1.1.1"), () -> "ok")).isEqualTo("ok");

        LoginThrottle on = new LoginThrottle(100, 3, Duration.ofMinutes(15), new MovableClock());
        for (int i = 0; i < 3; i++) failOnce(on, "u" + i + "@x.com", "1.1.1.1");
        assertThatThrownBy(() -> on.attempt("otro@x.com", from("1.1.1.1"), () -> "ok"))
                .isInstanceOf(TooManyAttemptsException.class);
        assertThat(on.attempt("otro@x.com", from("3.3.3.3"), () -> "ok")).isEqualTo("ok");
    }
}
