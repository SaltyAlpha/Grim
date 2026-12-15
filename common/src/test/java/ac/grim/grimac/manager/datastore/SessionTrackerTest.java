package ac.grim.grimac.manager.datastore;

import ac.grim.grimac.api.storage.DataStore;
import ac.grim.grimac.api.storage.category.Categories;
import ac.grim.grimac.api.storage.event.SessionEvent;
import ac.grim.grimac.api.storage.model.SessionRecord;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTrackerTest {
    private static final String DEFERRED_WRITE = "test-session-write";
    private static final SessionTracker.ClientMeta META = SessionTracker.ClientMeta.empty();
    private final UUID player = UUID.randomUUID();
    private final List<Write> writes = Collections.synchronizedList(new ArrayList<>());

    @Test
    void heartbeatAlreadyPreparingItsWriteDoesNotReopenADisconnectedSession() throws Exception {
        var beforeHeartbeat = new CountDownLatch(1);
        var allowHeartbeat = new CountDownLatch(1);
        var tracker = tracker(() -> {
            beforeHeartbeat.countDown();
            await(allowHeartbeat);
        });
        UUID session = tracker.observeActivity(player, 100, META);
        raceWithClose(tracker, () -> tracker.pollHeartbeat(player, 200), beforeHeartbeat, allowHeartbeat);

        assertNull(tracker.currentSessionId(player));
        assertEquals(List.of(
                new Write(session, 100, SessionRecord.OPEN),
                new Write(session, 200, 300),
                new Write(session, 200, 300)), writes);
    }

    @Test
    void firstActivityDelayedPastCloseKeepsTerminalStateAndReconnectStartsFresh() throws Exception {
        var beforeOpen = new CountDownLatch(1);
        var allowOpen = new CountDownLatch(1);
        var tracker = tracker(() -> {
            beforeOpen.countDown();
            await(allowOpen);
        });

        raceWithClose(tracker, () -> tracker.observeActivity(player, 100, META), beforeOpen, allowOpen);

        assertNull(tracker.currentSessionId(player));
        UUID firstId = writes.get(0).id();
        assertEquals(List.of(new Write(firstId, 100, 300), new Write(firstId, 100, 300)), writes);

        UUID next = tracker.observeActivity(player, 400, META);
        assertNotEquals(firstId, next);
        assertEquals(new Write(next, 400, SessionRecord.OPEN), writes.get(2));
    }

    @Test
    void heartbeatIsThrottledAndCannotWriteAfterDisconnect() {
        var tracker = tracker(() -> {});
        UUID current = tracker.observeActivity(player, 100, META);
        tracker.pollHeartbeat(player, 149);
        tracker.pollHeartbeat(player, 150);
        tracker.pollHeartbeat(player, 151);
        tracker.close(player, 200, META);
        tracker.pollHeartbeat(player, 250);
        tracker.close(player, 300, META);

        assertNull(tracker.currentSessionId(player));
        assertEquals(List.of(
                new Write(current, 100, SessionRecord.OPEN),
                new Write(current, 150, SessionRecord.OPEN),
                new Write(current, 150, 200)), writes);
    }

    private void raceWithClose(SessionTracker tracker, Runnable write, CountDownLatch beforeWrite,
                               CountDownLatch allowWrite) throws Exception {
        var writer = new FutureTask<Void>(write, null);
        var closer = new FutureTask<Void>(() -> tracker.close(player, 300, META), null);
        var writeThread = new Thread(writer, DEFERRED_WRITE);
        var closeThread = new Thread(closer, "test-session-close");
        writeThread.setDaemon(true);
        closeThread.setDaemon(true);
        writeThread.start();
        try {
            await(beforeWrite);
            closeThread.start();
            // Model a producer paused before reserving its queue position.
            // Disconnect must publish without waiting for that producer.
            closer.get(3, TimeUnit.SECONDS);
        } finally {
            allowWrite.countDown();
            writer.get(3, TimeUnit.SECONDS);
            if (closeThread.getState() != Thread.State.NEW) closer.get(3, TimeUnit.SECONDS);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "test publication barrier was not reached");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    @SuppressWarnings("unchecked")
    private SessionTracker tracker(Runnable beforeDeferredAdmission) {
        DataStore store = (DataStore) Proxy.newProxyInstance(DataStore.class.getClassLoader(),
                new Class<?>[]{DataStore.class}, (proxy, method, args) -> {
                    assertEquals("submit", method.getName());
                    assertEquals(Categories.SESSION, args[0]);
                    if (Thread.currentThread().getName().equals(DEFERRED_WRITE)) {
                        beforeDeferredAdmission.run();
                    }
                    SessionEvent event = new SessionEvent();
                    ((Consumer<SessionEvent>) args[1]).accept(event);
                    writes.add(new Write(event.sessionId(), event.lastActivityEpochMs(), event.closedAtEpochMs()));
                    return null;
                });
        return new SessionTrackerImpl(store, "fixture", 50);
    }

    private record Write(UUID id, long activity, long closed) {}
}
