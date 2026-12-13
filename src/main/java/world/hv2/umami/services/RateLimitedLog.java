package world.hv2.umami.services;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Lets a given message key through at most once per interval, so a failing endpoint can't flood the log. */
public final class RateLimitedLog {

    private final long intervalMillis;
    private final LongSupplier clock;
    private final Map<String, Long> lastLogged = new ConcurrentHashMap<>();

    public RateLimitedLog(long intervalMillis, LongSupplier clock) {
        this.intervalMillis = intervalMillis;
        this.clock = clock;
    }

    public boolean shouldLog(String key) {
        long now = clock.getAsLong();
        boolean[] allowed = {false};
        lastLogged.compute(key, (k, last) -> {
            if (last == null || now - last >= intervalMillis) {
                allowed[0] = true;
                return now;
            }
            return last;
        });
        return allowed[0];
    }
}
