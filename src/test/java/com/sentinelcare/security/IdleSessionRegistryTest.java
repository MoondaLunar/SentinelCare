package com.sentinelcare.security;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class IdleSessionRegistryTest {
    @Test void idleSessionExpiresEvenWhenRequestsAreValidated() {
        MutableClock clock = new MutableClock();
        IdleSessionRegistry registry = new IdleSessionRegistry(clock);
        String id = registry.create("clinician");
        clock.advanceSeconds(299);
        assertTrue(registry.valid(id, "clinician"));
        clock.advanceSeconds(1);
        assertFalse(registry.valid(id, "clinician"));
        assertFalse(registry.activity(id, "clinician"));
    }

    @Test void onlyExplicitActivityRenewsIdleDeadline() {
        MutableClock clock = new MutableClock();
        IdleSessionRegistry registry = new IdleSessionRegistry(clock);
        String id = registry.create("clinician");
        clock.advanceSeconds(240);
        assertTrue(registry.activity(id, "clinician"));
        clock.advanceSeconds(240);
        assertTrue(registry.valid(id, "clinician"));
        assertFalse(registry.valid(id, "other-user"));
        assertTrue(registry.valid(id, "clinician"));
        registry.revoke(id);
        assertFalse(registry.valid(id, "clinician"));
    }

    @Test void expiredSessionsAreSweptWithoutAnotherLogin() {
        MutableClock clock = new MutableClock();
        IdleSessionRegistry registry = new IdleSessionRegistry(clock);
        for (int i = 0; i < 50; i++) registry.create("clinician");
        assertEquals(50, registry.trackedSessions());
        clock.advanceSeconds(300);
        registry.evictExpired();
        assertEquals(0, registry.trackedSessions());
    }

    @Test void cleanupPreservesRecentlyRefreshedSessions() {
        MutableClock clock = new MutableClock();
        IdleSessionRegistry registry = new IdleSessionRegistry(clock);
        String idle = registry.create("clinician");
        String active = registry.create("clinician");
        clock.advanceSeconds(240);
        assertTrue(registry.activity(active, "clinician"));
        clock.advanceSeconds(60);
        registry.evictExpired();
        assertEquals(1, registry.trackedSessions());
        assertFalse(registry.valid(idle, "clinician"));
        assertTrue(registry.valid(active, "clinician"));
    }

    @Test void wrongUsernameCannotRevokeOrRenewSomeoneElsesSession() {
        MutableClock clock = new MutableClock();
        IdleSessionRegistry registry = new IdleSessionRegistry(clock);
        String id = registry.create("clinician");
        clock.advanceSeconds(299);
        assertFalse(registry.valid(id, "other-user"));
        assertFalse(registry.activity(id, "other-user"));
        assertTrue(registry.valid(id, "clinician"));
        clock.advanceSeconds(1);
        assertFalse(registry.valid(id, "clinician"));
        assertFalse(registry.activity(id, "clinician"));
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        void advanceSeconds(long seconds) { now.updateAndGet(t -> t.plusSeconds(seconds)); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }
}
