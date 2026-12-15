package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.init.ReloadableInitable;
import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.world.PlatformWorld;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.math.Location;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

public class SpectateManager implements StartableInitable, ReloadableInitable {

    private final Map<UUID, SpectateSession> spectatingPlayers = new ConcurrentHashMap<>();
    private final Set<UUID> hiddenPlayers = ConcurrentHashMap.newKeySet();
    private final Set<String> allowedWorlds = ConcurrentHashMap.newKeySet();

    private boolean checkWorld = false;

    private final BiConsumer<PlatformPlayer, Runnable> entityExecutor;

    public SpectateManager() {
        this((player, task) -> GrimAPI.INSTANCE.getScheduler().getEntityScheduler()
                .run(player, GrimAPI.INSTANCE.getGrimPlugin(), task, null));
    }

    SpectateManager(BiConsumer<PlatformPlayer, Runnable> entityExecutor) {
        this.entityExecutor = entityExecutor;
    }

    @Override
    public void start() {
        reload();
    }

    @Override
    public void reload() {
        allowedWorlds.clear();
        allowedWorlds.addAll(GrimAPI.INSTANCE.getConfigManager().getConfig().getStringListElse("spectators.allowed-worlds", new ArrayList<>()));
        checkWorld = !(allowedWorlds.isEmpty() || new ArrayList<>(allowedWorlds).get(0).isEmpty());
    }

    public boolean isSpectating(UUID uuid) {
        return spectatingPlayers.containsKey(uuid);
    }

    public boolean shouldHidePlayer(GrimPlayer receiver, WrapperPlayServerPlayerInfo.PlayerData playerData) {
        return playerData.getUserProfile() != null
                && playerData.getUserProfile().getUUID() != null
                && shouldHidePlayer(receiver, playerData.getUserProfile().getUUID());
    }

    public boolean shouldHidePlayer(GrimPlayer receiver, UUID uuid) {
        return !Objects.equals(uuid, receiver.uuid) // don't hide to yourself
                && (spectatingPlayers.containsKey(uuid) || hiddenPlayers.contains(uuid)) //hide if you are a spectator
                && !(receiver.uuid != null && (spectatingPlayers.containsKey(receiver.uuid) || hiddenPlayers.contains(receiver.uuid))) // don't hide to other spectators
                && (!checkWorld || (receiver.platformPlayer != null && allowedWorlds.contains(receiver.platformPlayer.getWorld().getName()))); // hide if you are in a specific world
    }

    public boolean enable(PlatformPlayer player) {
        UUID uuid = player.getUniqueId();
        SpectateSession current = spectatingPlayers.get(uuid);
        if (current != null && (!current.disconnected || player.getGameMode() == GameMode.SPECTATOR)) {
            return false;
        }
        // If another plugin changed the mode while offline, don't carry that stale state into a new session.
        SpectateSession next = new SpectateSession(PreviousState.capture(player), false);
        return current == null ? spectatingPlayers.putIfAbsent(uuid, next) == null
                : spectatingPlayers.replace(uuid, current, next);
    }

    public void spectate(PlatformPlayer player, Location destination, Runnable onStarted) {
        PlatformWorld world = destination.getWorld();
        entityExecutor.accept(player, () -> {
            if (!player.isOnline()) return;
            UUID uuid = player.getUniqueId();
            boolean started = enable(player);
            SpectateSession session = spectatingPlayers.get(uuid);
            if (session == null || !session.busy.compareAndSet(false, true)) return;

            try {
                player.setGameMode(GameMode.SPECTATOR);
                if (player.getGameMode() != GameMode.SPECTATOR) {
                    spectatingPlayers.remove(uuid, session);
                    player.sendMessage(Component.text("Could not enter spectator mode.", NamedTextColor.RED));
                    session.busy.set(false);
                    return;
                }
                player.teleportAsync(destination).whenComplete((success, error) ->
                        entityExecutor.accept(player, () ->
                                completeEntry(player, uuid, session, started, error == null && Boolean.TRUE.equals(success), onStarted)));
            } catch (RuntimeException exception) {
                completeEntry(player, uuid, session, started, false, onStarted);
            } finally {
                // Location uses a weak world reference; keep the destination wrapper alive during conversion.
                Reference.reachabilityFence(world);
            }
        });
    }

    private void completeEntry(PlatformPlayer player, UUID uuid, SpectateSession session,
                               boolean started, boolean teleported, Runnable onStarted) {
        try {
            if (!isCurrent(player, uuid, session)) return;
            if (teleported) {
                if (started && canRestore(player, uuid, session)) onStarted.run();
            } else {
                // A failed target switch must not discard the original return point.
                if (started && canRestore(player, uuid, session)) restoreGameMode(player, uuid, session);
                player.sendMessage(Component.text("Teleport failed, please try again.", NamedTextColor.RED));
            }
        } finally {
            session.busy.set(false);
        }
    }

    public void onLogin(UUID uuid) {
        hiddenPlayers.add(uuid);
    }

    public void onJoin(PlatformPlayer player) {
        UUID uuid = player.getUniqueId();
        SpectateSession session = spectatingPlayers.get(uuid);
        if (session == null || !session.disconnected) return;

        entityExecutor.accept(player, () -> {
            if (isCurrent(player, uuid, session) && player.getGameMode() != GameMode.SPECTATOR) {
                spectatingPlayers.remove(uuid, session);
            }
        });
    }

    public void onQuit(UUID uuid) {
        hiddenPlayers.remove(uuid);
        // Keep only the snapshot until the next stop or mode change, for this server process.
        // Replacing the session invalidates all callbacks scheduled for the old connection.
        spectatingPlayers.computeIfPresent(uuid, (key, session) -> new SpectateSession(session.previous, true));
    }

    public void disable(@NotNull PlatformPlayer player, boolean teleportBack) {
        UUID uuid = player.getUniqueId();
        SpectateSession session = spectatingPlayers.get(uuid);
        if (session == null) return;

        entityExecutor.accept(player, () -> {
            if (!canRestore(player, uuid, session) || !session.busy.compareAndSet(false, true)) return;

            PlatformWorld world;
            try {
                world = teleportBack ? session.previous.worldLookup.get() : null;
                if (world != null && !world.isLoaded()) world = null;
            } catch (RuntimeException exception) {
                session.busy.set(false);
                throw exception;
            }
            if (world == null) {
                // A missing/unloaded world must not strand the player in spectator mode.
                restoreGameMode(player, uuid, session);
                return;
            }

            CompletableFuture<Boolean> teleport;
            try {
                teleport = player.teleportAsync(session.previous.locationIn(world));
            } catch (RuntimeException exception) {
                teleportFailed(player, session);
                return;
            } finally {
                // Location uses a weak world reference; keep newly resolved wrappers alive during conversion.
                Reference.reachabilityFence(world);
            }
            teleport.whenComplete((success, error) -> entityExecutor.accept(player, () -> {
                if (!canRestore(player, uuid, session)) return;
                if (error == null && Boolean.TRUE.equals(success)) {
                    restoreGameMode(player, uuid, session);
                } else {
                    teleportFailed(player, session);
                }
            }));
        });
    }

    private boolean isCurrent(PlatformPlayer player, UUID uuid, SpectateSession session) {
        return spectatingPlayers.get(uuid) == session && player.isOnline();
    }

    private boolean canRestore(PlatformPlayer player, UUID uuid, SpectateSession session) {
        if (!isCurrent(player, uuid, session)) return false;
        if (player.getGameMode() != GameMode.SPECTATOR) {
            spectatingPlayers.remove(uuid, session);
            return false;
        }
        return true;
    }

    private void restoreGameMode(PlatformPlayer player, UUID uuid, SpectateSession session) {
        try {
            player.setGameMode(session.previous.gameMode);
            if (session.previous.gameMode == GameMode.SPECTATOR || player.getGameMode() != GameMode.SPECTATOR) {
                spectatingPlayers.remove(uuid, session);
            } else {
                player.sendMessage(Component.text("Could not restore your previous game mode, please try again.", NamedTextColor.RED));
            }
        } finally {
            session.busy.set(false);
        }
    }

    private void teleportFailed(PlatformPlayer player, SpectateSession session) {
        session.busy.set(false);
        player.sendMessage(Component.text("Teleport failed, please try again.", NamedTextColor.RED));
    }

    public void handlePlayerStopSpectating(UUID uuid) {
        spectatingPlayers.remove(uuid);
    }

    private static final class SpectateSession {
        private final PreviousState previous;
        private final boolean disconnected;
        private final AtomicBoolean busy = new AtomicBoolean();

        private SpectateSession(PreviousState previous, boolean disconnected) {
            this.previous = previous;
            this.disconnected = disconnected;
        }
    }

    private record PreviousState(GameMode gameMode, Supplier<@Nullable PlatformWorld> worldLookup,
                                 double x, double y, double z, float yaw, float pitch) {
        private static PreviousState capture(PlatformPlayer player) {
            Location location = player.getLocation();
            PlatformWorld world = location.getWorld();
            return new PreviousState(player.getGameMode(), world == null ? () -> null : world.createWorldLookup(),
                    location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
        }

        private Location locationIn(PlatformWorld world) {
            return new Location(world, x, y, z, yaw, pitch);
        }
    }
}
