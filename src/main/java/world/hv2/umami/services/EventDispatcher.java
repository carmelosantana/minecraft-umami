package world.hv2.umami.services;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One daemon worker with a bounded queue. When the queue is full new events are dropped and
 * counted, so a slow endpoint can never grow memory or threads.
 */
public final class EventDispatcher {

    private final ThreadPoolExecutor executor;
    private final AtomicLong dropped = new AtomicLong();

    public EventDispatcher(int queueCapacity) {
        this.executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, queueCapacity)),
                runnable -> {
                    Thread t = new Thread(runnable, "Umami-Sender");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }

    /** @return false if the task was dropped (queue full or shut down). */
    public boolean submit(Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException e) {
            dropped.incrementAndGet();
            return false;
        }
    }

    public long droppedCount() {
        return dropped.get();
    }

    public int queuedCount() {
        return executor.getQueue().size();
    }

    public boolean isShutdown() {
        return executor.isShutdown();
    }

    /** Stops accepting work, waits up to {@code waitMillis} for the queue to drain, then interrupts. */
    public void shutdown(long waitMillis) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(Math.max(0, waitMillis), TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
