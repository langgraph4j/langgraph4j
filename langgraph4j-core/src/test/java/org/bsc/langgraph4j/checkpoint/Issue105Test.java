package org.bsc.langgraph4j.checkpoint;

import org.bsc.langgraph4j.RunnableConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static java.lang.String.format;
import static org.junit.jupiter.api.Assertions.*;

public class Issue105Test {

    // Test using the following code in Memory Saver, since the '_checkpointsByThread' is private.
    @Test
    public void concurrentExceptionTest() throws Exception {
        final var memorySaver = new MemorySaver();

        final var executorService = Executors.newCachedThreadPool();
        int count = 100;
        CountDownLatch latch = new CountDownLatch(count);
        var index = new AtomicInteger(0);
        final var futures = new ArrayList<Future<?>>();

        for (int i = 0; i < count; i++) {

            var future = executorService.submit(() -> {
                try {

                    var threadName = format("thread-%d", index.incrementAndGet());
                    System.out.println(threadName);
                    memorySaver.list(RunnableConfig.builder().threadId(threadName).build());

                } finally {
                    latch.countDown();
                }
            });

            futures.add(future);
        }

        latch.await();
        executorService.shutdown();

        for (var future : futures) {

            assertTrue(future.isDone());
            assertNull(future.get());
        }

        int size = memorySaver.cache().size();
        // size must be equals to count

        assertEquals(count, size, "Checkpoint Lost during concurrency");

    }
}
