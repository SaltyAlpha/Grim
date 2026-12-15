package ac.grim.grimac.manager.datastore;

import ac.grim.grimac.api.storage.model.SettingScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Persistence facade for the per-player toggle state behind {@code /grim alerts},
 * {@code /grim verbose}, {@code /grim brands}. Per-online-player cache; the DB
 * is the source of truth across restarts.
 *
 * <p>Datastore-disabled or init-failed paths get {@link #NOOP}, which
 * implements every method as a no-op so callers don't null-check.
 */
public interface PlayerToggleStore {

    /**
     * Keys persisted under {@link SettingScope#PLAYER}, keyed by
     * {@link UUID#toString()} as the scope key. Stable strings — don't rename
     * without a migration.
     */
    String KEY_ALERTS = "alerts";
    String KEY_VERBOSE = "verbose";
    String KEY_BRANDS = "brands";

    /**
     * Kick off async reads for {@code alerts}, {@code verbose}, {@code brands}
     * keyed by this player's UUID. Returns immediately; results land in the
     * slot via the CompletionStage callback. Safe to call from any thread.
     */
    void prefetch(@NotNull UUID uuid);

    /**
     * Read the slot's current best-known value. Returns {@code null} if no
     * source has won the slot yet (prefetch in flight + no permission-default
     * applied).
     */
    @Nullable Boolean current(@NotNull UUID uuid, @NotNull String key);

    /**
     * Apply a permission-default value to the slot. No-op if anything else has
     * already settled the slot. Persist the default only when a successful
     * read confirmed a missing row; a failed read is not proof of absence.
     */
    void applyPermissionDefault(@NotNull UUID uuid, @NotNull String key, boolean value);

    /**
     * Register after using the login fallback. If an outstanding read supplies
     * a stored choice, silently reconcile on the entity thread, unless a newer
     * command or a disconnect has already superseded it.
     */
    default void restoreLateValue(@NotNull UUID uuid, @NotNull String key,
                                  @NotNull Executor entityExecutor, @NotNull Consumer<Boolean> restore) {}

    /**
     * Apply a user-driven toggle. Stomps any prior source unconditionally; the
     * write goes through the coalesced flush. Multiple toggles within the
     * debounce window collapse into one DB write of the final value. Mirrors
     * AlertManager's coupled transitions: verbose on implies alerts on;
     * alerts off implies verbose off.
     */
    void applyUserToggle(@NotNull UUID uuid, @NotNull String key, boolean value);

    /**
     * Drop the in-memory slot. Cancels the pending flush and runs any deferred
     * persists synchronously so a staff member who quits immediately after
     * toggling still has their last choice written.
     */
    void evict(@NotNull UUID uuid);

    /** Called from {@code DataStoreLifecycle.stop()}. Idempotent. */
    void shutdown();

    /**
     * No-op store returned by {@code DataStoreLifecycle.playerToggleStore()}
     * when the v1 datastore is disabled or its init failed.
     */
    PlayerToggleStore NOOP = new PlayerToggleStore() {
        @Override public void prefetch(@NotNull UUID uuid) {}
        @Override public @Nullable Boolean current(@NotNull UUID uuid, @NotNull String key) { return null; }
        @Override public void applyPermissionDefault(@NotNull UUID uuid, @NotNull String key, boolean value) {}
        @Override public void applyUserToggle(@NotNull UUID uuid, @NotNull String key, boolean value) {}
        @Override public void evict(@NotNull UUID uuid) {}
        @Override public void shutdown() {}
    };
}
