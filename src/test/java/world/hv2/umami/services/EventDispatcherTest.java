package world.hv2.umami.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class EventDispatcherTest {

    @Test
    void fullQueueDropsAndCounts() throws Exception {
        EventDispatcher dispatcher = new EventDispatcher(2);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        assertTrue(dispatcher.submit(() -> {
            started.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertTrue(started.await(5, TimeUnit.SECONDS));

        assertTrue(dispatcher.submit(() -> { }));
        assertTrue(dispatcher.submit(() -> { }));
        assertFalse(dispatcher.submit(() -> { }), "third queued task must be dropped");
        assertFalse(dispatcher.submit(() -> { }));
        assertEquals(2, dispatcher.droppedCount());

        release.countDown();
        dispatcher.shutdown(5000);
        assertTrue(dispatcher.isShutdown());
        assertFalse(dispatcher.submit(() -> { }), "no work after shutdown");
    }

    @Test
    void workerThreadIsDaemonAndNamed() throws Exception {
        EventDispatcher dispatcher = new EventDispatcher(10);
        boolean[] daemon = new boolean[1];
        String[] name = new String[1];
        CountDownLatch done = new CountDownLatch(1);
        dispatcher.submit(() -> {
            daemon[0] = Thread.currentThread().isDaemon();
            name[0] = Thread.currentThread().getName();
            done.countDown();
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertTrue(daemon[0]);
        assertEquals("Umami-Sender", name[0]);
        dispatcher.shutdown(1000);
    }
}
