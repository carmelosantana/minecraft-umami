package world.hv2.umami.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class DeliveryClientTest {

    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final List<Long> sleeps = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    private DeliveryClient client(int maxAttempts, int... statuses) {
        DeliveryClient.Transport transport = (json, ip) -> {
            int i = calls.getAndIncrement();
            int status = statuses[Math.min(i, statuses.length - 1)];
            if (status == -1) {
                throw new IOException("boom");
            }
            return status;
        };
        return new DeliveryClient(transport, maxAttempts, 1000, sleeps::add, now::get, Logger.getLogger("test"));
    }

    @Test
    void unauthorizedStopsAfterOneAttemptAndHalts() {
        DeliveryClient c = client(3, 401);
        assertEquals(DeliveryClient.Outcome.HALTED, c.deliver("{}", null));
        assertEquals(1, calls.get(), "a 401 must not be retried");
        assertTrue(c.isHalted());
        assertEquals(DeliveryClient.Outcome.HALTED, c.deliver("{}", null));
        assertEquals(1, calls.get(), "halted client must not call the endpoint again");
    }

    @Test
    void serverErrorIsBoundedWithExponentialBackoffThenCoolsDown() {
        DeliveryClient c = client(3, 500);
        assertEquals(DeliveryClient.Outcome.FAILED, c.deliver("{}", null));
        assertEquals(3, calls.get(), "every attempt counts, including HTTP errors");
        assertEquals(List.of(1000L, 2000L), sleeps);

        assertTrue(c.isPaused());
        assertEquals(DeliveryClient.Outcome.SUSPENDED, c.deliver("{}", null));
        assertEquals(3, calls.get(), "cooling down: no request");

        now.addAndGet(DeliveryClient.MIN_COOLDOWN_MS);
        assertFalse(c.isPaused());
    }

    @Test
    void tooManyRequestsAndIoErrorsAreRetried() {
        DeliveryClient c = client(3, 429, -1, 202);
        assertEquals(DeliveryClient.Outcome.SENT, c.deliver("{}", null));
        assertEquals(3, calls.get());
    }

    @Test
    void otherClientErrorDropsWithoutRetry() {
        DeliveryClient c = client(5, 400);
        assertEquals(DeliveryClient.Outcome.DROPPED, c.deliver("{}", null));
        assertEquals(1, calls.get());
        assertFalse(c.isPaused());
    }

    @Test
    void classification() {
        assertEquals(DeliveryClient.Kind.HALT, DeliveryClient.classify(302));
        assertEquals(DeliveryClient.Kind.HALT, DeliveryClient.classify(403));
        assertEquals(DeliveryClient.Kind.HALT, DeliveryClient.classify(404));
        assertEquals(DeliveryClient.Kind.RETRY, DeliveryClient.classify(503));
        assertEquals(DeliveryClient.Kind.RETRY, DeliveryClient.classify(-1));
        assertEquals(DeliveryClient.Kind.SUCCESS, DeliveryClient.classify(200));
        assertEquals(DeliveryClient.Kind.DROP, DeliveryClient.classify(422));
    }

    @Test
    void backoffIsCapped() {
        assertEquals(1000, DeliveryClient.backoff(1000, 1));
        assertEquals(4000, DeliveryClient.backoff(1000, 3));
        assertEquals(DeliveryClient.MAX_BACKOFF_MS, DeliveryClient.backoff(30000, 50));
    }
}
