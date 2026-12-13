package world.hv2.umami.services;

import java.io.IOException;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Delivers one JSON event with bounded retries.
 *
 * <ul>
 *   <li>Every attempt counts, whatever the outcome.</li>
 *   <li>Only 429, 5xx and I/O errors are retried, with exponential backoff capped at 30 s.</li>
 *   <li>3xx, 401, 403 and 404 mean the endpoint or key is wrong: delivery halts until reload.</li>
 *   <li>Other 4xx drop the event.</li>
 *   <li>When retries run out, delivery pauses for a cooldown (30 s doubling to 15 min) so a dead
 *       endpoint costs nothing until it comes back.</li>
 * </ul>
 */
public final class DeliveryClient {

    /** Sends a JSON body and returns the HTTP status code. */
    @FunctionalInterface
    public interface Transport {
        int post(String json, String clientIp) throws IOException;
    }

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    public enum Outcome { SENT, DROPPED, HALTED, FAILED, SUSPENDED }

    enum Kind { SUCCESS, RETRY, HALT, DROP }

    static final long MAX_BACKOFF_MS = 30_000L;
    static final long MIN_COOLDOWN_MS = 30_000L;
    static final long MAX_COOLDOWN_MS = 15 * 60_000L;

    private final Transport transport;
    private final int maxAttempts;
    private final long baseDelayMs;
    private final Sleeper sleeper;
    private final LongSupplier clock;
    private final Logger logger;
    private final RateLimitedLog rateLimitedLog;

    private volatile boolean halted;
    private volatile long cooldownUntil;
    private long cooldownMs;

    public DeliveryClient(Transport transport, int maxAttempts, long baseDelayMs,
                          Sleeper sleeper, LongSupplier clock, Logger logger) {
        this.transport = transport;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.baseDelayMs = Math.max(0, baseDelayMs);
        this.sleeper = sleeper;
        this.clock = clock;
        this.logger = logger;
        this.rateLimitedLog = new RateLimitedLog(60_000L, clock);
    }

    static Kind classify(int status) {
        if (status >= 200 && status < 300) {
            return Kind.SUCCESS;
        }
        if (status < 0 || status == 429 || status >= 500) {
            return Kind.RETRY;
        }
        if ((status >= 300 && status < 400) || status == 401 || status == 403 || status == 404) {
            return Kind.HALT;
        }
        return Kind.DROP;
    }

    static long backoff(long baseDelayMs, int attempt) {
        int shift = Math.min(Math.max(attempt - 1, 0), 20);
        long delay = baseDelayMs << shift;
        return Math.min(delay < 0 ? MAX_BACKOFF_MS : delay, MAX_BACKOFF_MS);
    }

    public boolean isHalted() {
        return halted;
    }

    /** True when sends are paused (halted or cooling down); callers can skip queueing work. */
    public boolean isPaused() {
        return halted || clock.getAsLong() < cooldownUntil;
    }

    public Outcome deliver(String json, String clientIp) {
        if (halted) {
            return Outcome.HALTED;
        }
        if (clock.getAsLong() < cooldownUntil) {
            return Outcome.SUSPENDED;
        }
        int lastStatus = 0;
        String lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            int status;
            try {
                status = transport.post(json, clientIp);
            } catch (IOException e) {
                status = -1;
                lastError = e.getClass().getSimpleName();
            }
            lastStatus = status;
            switch (classify(status)) {
                case SUCCESS:
                    cooldownMs = 0;
                    return Outcome.SENT;
                case HALT:
                    halted = true;
                    logger.severe("Umami endpoint answered HTTP " + status
                            + "; check umami.api.endpoint, website_id and api_key. "
                            + "Analytics are paused until /umami reload.");
                    return Outcome.HALTED;
                case DROP:
                    if (rateLimitedLog.shouldLog("drop-" + status)) {
                        logger.warning("Umami rejected an event with HTTP " + status + "; event dropped.");
                    }
                    return Outcome.DROPPED;
                case RETRY:
                default:
                    if (attempt < maxAttempts) {
                        try {
                            sleeper.sleep(backoff(baseDelayMs, attempt));
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            return Outcome.FAILED;
                        }
                    }
            }
        }
        cooldownMs = cooldownMs == 0 ? MIN_COOLDOWN_MS : Math.min(cooldownMs * 2, MAX_COOLDOWN_MS);
        cooldownUntil = clock.getAsLong() + cooldownMs;
        if (rateLimitedLog.shouldLog("failed")) {
            String reason = lastStatus < 0 ? lastError : "HTTP " + lastStatus;
            logger.warning("Umami unreachable after " + maxAttempts + " attempt(s) (" + reason
                    + "); pausing analytics for " + (cooldownMs / 1000) + " s.");
        }
        return Outcome.FAILED;
    }
}
