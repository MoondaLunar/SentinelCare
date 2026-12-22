package com.sentinelcare.security;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prototype-only single-process session registry. A frontend must explicitly
 * report genuine user interaction; API reads, polling and background sync do not refresh idle time.
 * Use a shared durable/centralized store before multi-instance deployment.
 */
@Component
public class IdleSessionRegistry {
    public static final Duration IDLE_LIMIT = Duration.ofMinutes(5);
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final Clock clock;

    public IdleSessionRegistry() { this(Clock.systemUTC()); }
    IdleSessionRegistry(Clock clock) { this.clock = clock; }

    public String create(String username) {
        String id = UUID.randomUUID().toString();
        sessions.put(id, new Session(username, clock.instant()));
        return id;
    }

    /** Number of session records currently held. Diagnostic only; not an authorization check. */
    int trackedSessions() { return sessions.size(); }

    // Sweep independently of logins. Authorization still checks the exact idle deadline.
    // Recheck under the per-key map computation to preserve a concurrently refreshed session.
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void evictExpired() {
        Instant now = clock.instant();
        sessions.forEach((id, session) -> {
            if (expired(session, now)) {
                sessions.computeIfPresent(id, (key, current) ->
                    expired(current, clock.instant()) ? null : current);
            }
        });
    }

    public boolean valid(String id, String username) {
        if (id == null || username == null) return false;
        Session session = sessions.computeIfPresent(id, (key, old) ->
            expired(old, clock.instant()) ? null : old);
        return session != null && username.equals(session.username());
    }

    public boolean activity(String id, String username) {
        if (id == null || username == null) return false;
        Session session = sessions.computeIfPresent(id, (key, old) -> {
            Instant now = clock.instant();
            if (expired(old, now)) return null;
            if (!username.equals(old.username())) return old;
            // A backward clock adjustment must not shorten the last activity time.
            return new Session(old.username(), now.isAfter(old.lastActivity()) ? now : old.lastActivity());
        });
        return session != null && username.equals(session.username());
    }

    private boolean expired(Session session, Instant now) {
        return !now.isBefore(session.lastActivity().plus(IDLE_LIMIT));
    }

    public void revoke(String id) { if (id != null) sessions.remove(id); }
    private record Session(String username, Instant lastActivity) {}
}
