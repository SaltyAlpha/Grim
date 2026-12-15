package ac.grim.grimac.manager;

import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.world.PlatformWorld;
import ac.grim.grimac.utils.math.Location;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpectateManagerTest {
    @Test
    void reconnectKeepsManualReturnAndRunsBothTeleportPhasesOnEntityScheduler() {
        Fixture f = new Fixture();
        Player initial = f.begin(GameMode.ADVENTURE);
        // Bukkit can replace the wrapper even when the underlying world has stayed loaded.
        PlatformWorld rewrappedWorld = world(f.availableWorld, true);
        f.availableWorld.set(rewrappedWorld);
        Player reconnected = f.reconnect(initial, GameMode.SPECTATOR);
        f.scheduler.drain();
        assertTrue(f.manager.isSpectating(reconnected.id));
        assertEquals(0, reconnected.teleports);
        assertEquals(0, reconnected.gameModeWrites);

        f.manager.disable(reconnected.platform, true);
        assertEquals(0, reconnected.teleports);
        f.scheduler.drain();
        assertEquals(1, reconnected.teleports);
        assertNotNull(reconnected.teleportTarget);
        assertSame(rewrappedWorld, reconnected.teleportTarget.getWorld());
        assertEquals(14, reconnected.teleportTarget.getX());
        assertEquals(64, reconnected.teleportTarget.getY());
        assertEquals(-9, reconnected.teleportTarget.getZ());
        assertEquals(90, reconnected.teleportTarget.getYaw());
        assertEquals(15, reconnected.teleportTarget.getPitch());
        assertEquals(GameMode.SPECTATOR, reconnected.mode);

        reconnected.teleportFuture.complete(true);
        assertEquals(GameMode.SPECTATOR, reconnected.mode);
        f.scheduler.drain();
        assertEquals(GameMode.ADVENTURE, reconnected.mode);
        assertEquals(1, reconnected.gameModeWrites);
        assertFalse(f.manager.isSpectating(reconnected.id));
    }

    @Test
    void externallyChangedModeOnJoinIsNotOverwritten() {
        Fixture f = new Fixture();
        Player reconnected = f.reconnect(f.begin(GameMode.CREATIVE), GameMode.SURVIVAL);
        f.scheduler.drain();
        f.manager.disable(reconnected.platform, true);
        f.scheduler.drain();
        assertEquals(GameMode.SURVIVAL, reconnected.mode);
        assertEquals(0, reconnected.gameModeWrites);
        assertEquals(0, reconnected.teleports);
        assertFalse(f.manager.isSpectating(reconnected.id));
    }

    @Test
    void modeChangedDuringTeleportIsNotOverwrittenByCompletion() {
        Fixture f = new Fixture();
        Player reconnected = f.reconnect(f.begin(GameMode.CREATIVE), GameMode.SPECTATOR);
        f.manager.disable(reconnected.platform, true);
        f.scheduler.drain();
        reconnected.mode = GameMode.SURVIVAL;
        reconnected.teleportFuture.complete(true);
        f.scheduler.drain();
        assertEquals(GameMode.SURVIVAL, reconnected.mode);
        assertEquals(0, reconnected.gameModeWrites);
        assertFalse(f.manager.isSpectating(reconnected.id));
    }

    @Test
    void missingOrUnloadedWorldRestoresModeWithoutTeleport() {
        for (boolean resolved : new boolean[]{false, true}) {
            Fixture f = new Fixture();
            Player initial = f.begin(GameMode.SURVIVAL);
            f.availableWorld.set(resolved ? world(f.availableWorld, false) : null);
            Player reconnected = f.reconnect(initial, GameMode.SPECTATOR);
            f.manager.disable(reconnected.platform, true);
            f.scheduler.drain();
            assertEquals(GameMode.SURVIVAL, reconnected.mode);
            assertEquals(0, reconnected.teleports);
            assertFalse(f.manager.isSpectating(reconnected.id));
        }
    }

    @Test
    void staleTeleportCannotClearTheSnapshotAfterAnotherReconnect() {
        Fixture f = new Fixture();
        Player firstJoin = f.reconnect(f.begin(GameMode.SURVIVAL), GameMode.SPECTATOR);
        f.manager.disable(firstJoin.platform, true);
        f.scheduler.drain();

        Player secondJoin = f.reconnect(firstJoin, GameMode.SPECTATOR);
        // A platform's UUID-level online lookup can appear true again after reconnect.
        firstJoin.online = true;
        firstJoin.teleportFuture.complete(true);
        f.scheduler.drain();
        assertEquals(0, firstJoin.gameModeWrites);
        assertTrue(f.manager.isSpectating(secondJoin.id));

        f.manager.disable(secondJoin.platform, false);
        f.scheduler.drain();
        assertEquals(GameMode.SURVIVAL, secondJoin.mode);
        assertEquals(0, secondJoin.teleports);
        assertFalse(f.manager.isSpectating(secondJoin.id));
    }

    @Test
    void canceledOrExceptionalTeleportLeavesStateForRetryWithoutDuplicatingInFlightRequest() {
        for (boolean exceptionally : new boolean[]{false, true}) {
            Fixture f = new Fixture();
            Player player = f.begin(GameMode.SURVIVAL);
            f.manager.disable(player.platform, true);
            f.manager.disable(player.platform, true);
            f.scheduler.drain();
            assertEquals(1, player.teleports);
            if (exceptionally) {
                player.teleportFuture.completeExceptionally(new IllegalStateException("World disappeared"));
            } else {
                player.teleportFuture.complete(false);
            }
            f.scheduler.drain();
            assertEquals(1, player.messages);
            assertEquals(GameMode.SPECTATOR, player.mode);
            assertTrue(f.manager.isSpectating(player.id));

            player.teleportFuture = new CompletableFuture<>();
            f.manager.disable(player.platform, true);
            f.scheduler.drain();
            assertEquals(2, player.teleports);
            player.teleportFuture.complete(true);
            f.scheduler.drain();
            assertEquals(GameMode.SURVIVAL, player.mode);
            assertFalse(f.manager.isSpectating(player.id));
        }
    }

    @Test
    void externallyChangedModeIsCapturedForANewSpectateBeforeQueuedJoinCleanup() {
        Fixture f = new Fixture();
        Player player = f.reconnect(f.begin(GameMode.CREATIVE), GameMode.ADVENTURE);
        assertTrue(f.manager.enable(player.platform));
        player.mode = GameMode.SPECTATOR;
        f.scheduler.drain();

        f.manager.disable(player.platform, false);
        f.scheduler.drain();
        assertEquals(GameMode.ADVENTURE, player.mode);
        assertFalse(f.manager.isSpectating(player.id));
    }

    private static PlatformWorld world(AtomicReference<PlatformWorld> availableWorld, boolean loaded) {
        return (PlatformWorld) Proxy.newProxyInstance(PlatformWorld.class.getClassLoader(),
                new Class<?>[]{PlatformWorld.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "createWorldLookup" -> (java.util.function.Supplier<PlatformWorld>) availableWorld::get;
                    case "isLoaded" -> loaded;
                    default -> throw new AssertionError(method.getName());
                });
    }

    private static final class Fixture {
        private final Scheduler scheduler = new Scheduler();
        private final SpectateManager manager = new SpectateManager((player, task) -> scheduler.tasks.add(task));
        private final AtomicReference<PlatformWorld> availableWorld = new AtomicReference<>();

        private Fixture() {
            availableWorld.set(world(availableWorld, true));
        }

        private Player begin(GameMode previousMode) {
            Player player = new Player(UUID.randomUUID(), previousMode, availableWorld.get(), scheduler);
            assertTrue(manager.enable(player.platform));
            player.mode = GameMode.SPECTATOR;
            return player;
        }

        private Player reconnect(Player old, GameMode mode) {
            old.online = false;
            manager.onQuit(old.id);
            Player reconnected = new Player(old.id, mode, availableWorld.get(), scheduler);
            manager.onJoin(reconnected.platform);
            return reconnected;
        }
    }

    private static final class Scheduler {
        private final Queue<Runnable> tasks = new ArrayDeque<>();
        private boolean running;

        private void drain() {
            while (!tasks.isEmpty()) {
                running = true;
                try {
                    tasks.remove().run();
                } finally {
                    running = false;
                }
            }
        }
    }

    private static final class Player {
        private final UUID id;
        private final PlatformPlayer platform;
        private boolean online = true;
        private GameMode mode;
        private int gameModeWrites;
        private int teleports;
        private int messages;
        private Location teleportTarget;
        private CompletableFuture<Boolean> teleportFuture = new CompletableFuture<>();

        private Player(UUID id, GameMode mode, PlatformWorld origin, Scheduler scheduler) {
            this.id = id;
            this.mode = mode;
            Location position = new Location(origin, 14, 64, -9, 90, 15);
            this.platform = (PlatformPlayer) Proxy.newProxyInstance(PlatformPlayer.class.getClassLoader(),
                    new Class<?>[]{PlatformPlayer.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getUniqueId" -> id;
                        case "isOnline" -> online;
                        case "getGameMode" -> this.mode;
                        case "getLocation" -> position;
                        case "setGameMode" -> {
                            assertTrue(scheduler.running, "game mode changes must use the entity scheduler");
                            gameModeWrites++;
                            this.mode = (GameMode) args[0];
                            yield null;
                        }
                        case "teleportAsync" -> {
                            assertTrue(scheduler.running, "teleports must use the entity scheduler");
                            teleports++;
                            teleportTarget = (Location) args[0];
                            yield teleportFuture;
                        }
                        case "sendMessage" -> {
                            assertTrue(scheduler.running, "messages must use the entity scheduler");
                            messages++;
                            yield null;
                        }
                        default -> throw new AssertionError(method.getName());
                    });
        }
    }
}
