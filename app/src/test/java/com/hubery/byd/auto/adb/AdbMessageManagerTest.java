package com.hubery.byd.auto.adb;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class AdbMessageManagerTest {
    @Test
    public void cleanupStreamsCanCloseStreamsThatRemoveThemselves() {
        AdbMessageManager manager = new AdbMessageManager(null, false);
        List<TestStream> streams = new ArrayList<>();
        for (int i = 1; i <= 64; i++) {
            TestStream stream = new TestStream(manager, i);
            streams.add(stream);
            manager.addAdbStream(i, stream);
        }

        manager.cleanupStreams();

        for (TestStream stream : streams) {
            assertTrue(stream.isClosed());
        }
    }

    @Test
    public void cleanupStreamsToleratesConcurrentAddsRemovesAndCloses() throws Exception {
        AdbMessageManager manager = new AdbMessageManager(null, false);
        List<TestStream> originalStreams = new ArrayList<>();
        for (int i = 1; i <= 128; i++) {
            TestStream stream = new TestStream(manager, i);
            originalStreams.add(stream);
            manager.addAdbStream(i, stream);
        }

        ExecutorService executor = Executors.newFixedThreadPool(3);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> cleanup = executor.submit(() -> {
                start.await();
                for (int i = 0; i < 50; i++) {
                    manager.cleanupStreams();
                }
                return null;
            });
            Future<?> closer = executor.submit(() -> {
                start.await();
                for (TestStream stream : originalStreams) {
                    stream.close();
                }
                return null;
            });
            Future<?> mutator = executor.submit(() -> {
                start.await();
                for (int i = 1000; i < 2000; i++) {
                    TestStream stream = new TestStream(manager, i);
                    manager.addAdbStream(i, stream);
                    if ((i & 1) == 0) {
                        manager.removeAdbStream(i);
                    }
                }
                return null;
            });

            start.countDown();
            cleanup.get(10, TimeUnit.SECONDS);
            closer.get(10, TimeUnit.SECONDS);
            mutator.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        for (TestStream stream : originalStreams) {
            assertTrue(stream.isClosed());
        }
    }

    private static final class TestStream extends AdbStream {
        private final AdbMessageManager manager;
        private final AtomicInteger closeCalls = new AtomicInteger();

        private TestStream(AdbMessageManager manager, int localId) {
            super(null, localId);
            this.manager = manager;
        }

        @Override
        public void close() {
            closeCalls.incrementAndGet();
            notifyClose();
            manager.removeAdbStream(getLocalId());
        }
    }
}
