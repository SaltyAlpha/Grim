package ac.grim.grimac.manager.datastore;

import ac.grim.grimac.api.storage.DataStore;
import ac.grim.grimac.api.storage.category.Categories;
import ac.grim.grimac.api.storage.event.SettingEvent;
import ac.grim.grimac.api.storage.model.SettingRecord;
import ac.grim.grimac.api.storage.model.SettingScope;
import ac.grim.grimac.api.storage.query.Page;
import ac.grim.grimac.api.storage.query.Queries;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static ac.grim.grimac.manager.datastore.PlayerToggleStore.KEY_ALERTS;
import static ac.grim.grimac.manager.datastore.PlayerToggleStore.KEY_BRANDS;
import static ac.grim.grimac.manager.datastore.PlayerToggleStore.KEY_VERBOSE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerToggleStoreTest {
    private final UUID player = UUID.randomUUID();
    private String rejectedKey;
    private final Map<String, CompletableFuture<Page<SettingRecord>>> pending = new HashMap<>();
    private final Map<String, SettingRecord> saved = new HashMap<>();
    private final List<String> writes = new ArrayList<>();
    private final ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1);
    // Keep scheduled flushes well outside the test; logout and shutdown must drain them directly.
    private final PlayerToggleStoreImpl toggles = new PlayerToggleStoreImpl(recordingStore(),
            Logger.getLogger(getClass().getName()), scheduler, 60_000L, false);

    @AfterEach
    void stopScheduler() {
        scheduler.shutdownNow();
    }

    @Test
    void turningAlertsOffCannotBeUndoneByRestoringVerboseOnReconnect() {
        toggles.applyUserToggle(player, KEY_VERBOSE, true);
        toggles.applyUserToggle(player, KEY_ALERTS, true);
        reconnect();
        assertTrue(toggles.current(player, KEY_VERBOSE));
        assertTrue(toggles.current(player, KEY_ALERTS));

        toggles.applyUserToggle(player, KEY_ALERTS, false);
        reconnect();
        assertFalse(toggles.current(player, KEY_ALERTS));
        assertFalse(toggles.current(player, KEY_VERBOSE));
    }

    @Test
    void oldVerboseRowCannotUndoOptOutOnUpgradeOrWhenAlertsAreReenabled() {
        saved.put(KEY_ALERTS, savedAlerts(false).items().get(0));
        saved.put(KEY_VERBOSE, savedVerboseOn());

        toggles.prefetch(player);
        assertFalse(toggles.current(player, KEY_ALERTS));
        assertFalse(toggles.current(player, KEY_VERBOSE));
        assertTrue(writes.isEmpty(), "prefetch must not write on the query thread");
        toggles.applyUserToggle(player, KEY_ALERTS, true);
        reconnect();
        assertTrue(toggles.current(player, KEY_ALERTS));
        assertFalse(toggles.current(player, KEY_VERBOSE));
        assertEquals(0, saved.get(KEY_VERBOSE).value()[0]);
    }

    @Test
    void lateAlertsOptOutRepairsOnlyTheContradictoryVerboseRowOnLogout() {
        var read = delayAlerts();
        saved.put(KEY_VERBOSE, savedVerboseOn());
        toggles.prefetch(player);
        assertTrue(toggles.current(player, KEY_VERBOSE));
        read.complete(savedAlerts(false));
        assertFalse(toggles.current(player, KEY_VERBOSE));
        toggles.evict(player);
        assertEquals(List.of(KEY_VERBOSE), writes);
        assertEquals(0, saved.get(KEY_VERBOSE).value()[0]);
    }

    @Test
    void lateVerboseCannotReenableAnExistingOptOut() {
        saved.put(KEY_ALERTS, savedAlerts(false).items().get(0));
        var read = new CompletableFuture<Page<SettingRecord>>();
        pending.put(KEY_VERBOSE, read);
        toggles.prefetch(player);
        List<Boolean> restored = new ArrayList<>();
        toggles.restoreLateValue(player, KEY_VERBOSE, Runnable::run, restored::add);
        read.complete(new Page<>(List.of(savedVerboseOn()), null));
        assertEquals(List.of(false), restored);
        assertFalse(toggles.current(player, KEY_ALERTS));
    }

    @Test
    void explicitVerboseCommandWinsOverOldAlertsOptOut() {
        var read = delayAlerts();
        saved.put(KEY_VERBOSE, savedVerboseOn());
        toggles.prefetch(player);
        toggles.applyUserToggle(player, KEY_VERBOSE, true);
        read.complete(savedAlerts(false));
        toggles.evict(player);
        assertEquals(1, saved.get(KEY_ALERTS).value()[0]);
        assertEquals(1, saved.get(KEY_VERBOSE).value()[0]);
    }

    @Test
    void permissionDefaultIsNotEvidenceOfInconsistentStoredPreferences() {
        saved.put(KEY_VERBOSE, savedVerboseOn());
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, false);
        assertTrue(toggles.current(player, KEY_VERBOSE));
        toggles.evict(player);
        assertFalse(writes.contains(KEY_VERBOSE));
    }

    private SettingRecord savedVerboseOn() {
        // Older versions flushed alerts first, so this row may have the newer timestamp.
        return new SettingRecord(SettingScope.PLAYER, player.toString(), KEY_VERBOSE, new byte[]{1}, 2);
    }

    @Test
    void verboseImpliesAlertsButDisablingVerboseLeavesAlertsEnabled() {
        toggles.applyUserToggle(player, KEY_VERBOSE, true);
        reconnect();
        assertEquals(Boolean.TRUE, toggles.current(player, KEY_ALERTS));
        toggles.applyUserToggle(player, KEY_VERBOSE, false);
        reconnect();
        assertTrue(toggles.current(player, KEY_ALERTS));
        assertFalse(toggles.current(player, KEY_VERBOSE));
        assertNull(toggles.current(player, KEY_BRANDS));
    }

    @Test
    void shutdownDrainsPendingValuesOnceBeforeDatastoreClose() {
        toggles.applyUserToggle(player, KEY_ALERTS, true);
        toggles.applyUserToggle(player, KEY_ALERTS, false);
        toggles.applyUserToggle(player, KEY_BRANDS, true);
        assertTrue(writes.isEmpty());
        toggles.shutdown();
        toggles.shutdown();
        assertEquals(3, writes.size());
        assertEquals(0, saved.get(KEY_ALERTS).value()[0]);
        assertEquals(0, saved.get(KEY_VERBOSE).value()[0]);
        assertEquals(1, saved.get(KEY_BRANDS).value()[0]);
        assertNull(toggles.current(player, KEY_ALERTS));
        assertFalse(scheduler.isShutdown(), "an injected scheduler is owned by the caller");
    }

    @Test
    void rejectedWriteDoesNotInterruptRemainingShutdownSubmissions() {
        rejectedKey = KEY_ALERTS;
        toggles.applyUserToggle(player, KEY_ALERTS, false);
        toggles.applyUserToggle(player, KEY_BRANDS, true);
        toggles.shutdown();
        assertEquals(List.of(KEY_VERBOSE, KEY_BRANDS), writes);
    }

    @Test
    void pendingReadCannotOverwriteSavedOptOutWithPermissionDefault() {
        var read = delayAlerts();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        read.complete(savedAlerts(false));
        assertEquals(Boolean.FALSE, toggles.current(player, KEY_ALERTS));
        assertTrue(writes.isEmpty(), "defaults must not overwrite an existing row");
    }

    @Test
    void permissionDefaultIsWrittenOnceOnlyAfterAMissingRowIsConfirmed() {
        var read = delayAlerts();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        assertTrue(writes.isEmpty());
        read.complete(new Page<>(List.of(), null));
        toggles.applyPermissionDefault(player, KEY_ALERTS, false);
        assertEquals(List.of(KEY_ALERTS), writes);
        assertEquals(1, saved.get(KEY_ALERTS).value()[0]);
    }

    @Test
    void failedReadAllowsSessionDefaultButDoesNotOverwriteStorage() {
        var read = delayAlerts();
        toggles.prefetch(player);
        read.completeExceptionally(new IllegalStateException("simulated failed read"));
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        assertEquals(Boolean.TRUE, toggles.current(player, KEY_ALERTS));
        assertTrue(writes.isEmpty());
    }

    @Test
    void delayedReadIsAppliedOnEntityExecutorWithoutBlockingLogin() {
        var read = delayAlerts();
        List<Runnable> entityTasks = new ArrayList<>();
        List<Boolean> applied = new ArrayList<>();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        toggles.restoreLateValue(player, KEY_ALERTS, entityTasks::add, applied::add);
        assertTrue(entityTasks.isEmpty());
        read.complete(savedAlerts(false));
        assertTrue(applied.isEmpty());
        assertEquals(1, entityTasks.size());
        entityTasks.get(0).run();
        assertEquals(List.of(false), applied);
    }

    @Test
    void newerCommandWinsEvenIfOldReadHasAlreadyQueuedItsCorrection() {
        var read = delayAlerts();
        List<Runnable> entityTasks = new ArrayList<>();
        List<Boolean> applied = new ArrayList<>();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        toggles.restoreLateValue(player, KEY_ALERTS, entityTasks::add, applied::add);
        read.complete(savedAlerts(false));
        toggles.applyUserToggle(player, KEY_ALERTS, true);
        entityTasks.get(0).run();
        assertTrue(applied.isEmpty());
        assertTrue(toggles.current(player, KEY_ALERTS));
    }

    @Test
    void disconnectedSessionCannotApplyItsCorrectionToAnotherLogin() {
        var read = delayAlerts();
        List<Runnable> entityTasks = new ArrayList<>();
        List<Boolean> applied = new ArrayList<>();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        toggles.restoreLateValue(player, KEY_ALERTS, entityTasks::add, applied::add);
        read.complete(savedAlerts(false));
        toggles.evict(player);
        pending.clear();
        toggles.prefetch(player);
        entityTasks.get(0).run();
        assertTrue(applied.isEmpty());
        assertNull(toggles.current(player, KEY_ALERTS));
    }

    @Test
    void malformedSettingIsNotTreatedAsAnAbsentRow() {
        var read = delayAlerts();
        toggles.prefetch(player);
        read.complete(new Page<>(List.of(new SettingRecord(SettingScope.PLAYER, player.toString(),
                KEY_ALERTS, new byte[0], 1)), null));
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        assertTrue(toggles.current(player, KEY_ALERTS));
        assertTrue(writes.isEmpty());
    }

    @Test
    void textualZeroLoadsAsDisabledRatherThanNonzeroByte() {
        var read = delayAlerts();
        toggles.prefetch(player);
        read.complete(new Page<>(List.of(new SettingRecord(SettingScope.PLAYER, player.toString(),
                KEY_ALERTS, new byte[]{'0'}, 1)), null));
        assertEquals(Boolean.FALSE, toggles.current(player, KEY_ALERTS));
        assertTrue(writes.isEmpty());
    }

    @Test
    void lateMissingResultCannotReinstateSupersededDefault() {
        var read = delayAlerts();
        toggles.prefetch(player);
        toggles.applyPermissionDefault(player, KEY_ALERTS, true);
        toggles.applyUserToggle(player, KEY_ALERTS, false);
        read.complete(new Page<>(List.of(), null));
        assertTrue(writes.isEmpty());
        toggles.evict(player);
        assertEquals(0, saved.get(KEY_ALERTS).value()[0]);
    }

    private CompletableFuture<Page<SettingRecord>> delayAlerts() {
        var read = new CompletableFuture<Page<SettingRecord>>();
        pending.put(KEY_ALERTS, read);
        return read;
    }

    private Page<SettingRecord> savedAlerts(boolean enabled) {
        return new Page<>(List.of(new SettingRecord(SettingScope.PLAYER, player.toString(), KEY_ALERTS,
                new byte[]{(byte) (enabled ? 1 : 0)}, 1)), null);
    }

    private void reconnect() {
        toggles.evict(player);
        toggles.prefetch(player);
    }

    @SuppressWarnings({"unchecked", "removal"})
    private DataStore recordingStore() {
        return (DataStore) Proxy.newProxyInstance(DataStore.class.getClassLoader(), new Class<?>[]{DataStore.class},
                (proxy, method, args) -> {
                    assertEquals(Categories.SETTING, args[0]);
                    if (method.getName().equals("submit")) {
                        SettingEvent event = new SettingEvent();
                        ((Consumer<SettingEvent>) args[1]).accept(event);
                        assertEquals(SettingScope.PLAYER, event.scope());
                        assertEquals(player.toString(), event.scopeKey());
                        if (event.key().equals(rejectedKey)) throw new IllegalStateException("simulated write rejection");
                        writes.add(event.key());
                        saved.put(event.key(), new SettingRecord(event.scope(), event.scopeKey(),
                                event.key(), event.value(), event.updatedEpochMs()));
                        return null;
                    }
                    if (method.getName().equals("query")) {
                        Queries.GetSetting query = (Queries.GetSetting) args[1];
                        assertEquals(player.toString(), query.scopeKey());
                        if (pending.containsKey(query.key())) return pending.get(query.key());
                        SettingRecord row = saved.get(query.key());
                        return CompletableFuture.completedFuture(new Page<>(row == null ? List.of() : List.of(row), null));
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
