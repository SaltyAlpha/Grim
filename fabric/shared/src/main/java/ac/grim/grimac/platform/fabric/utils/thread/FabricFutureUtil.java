package ac.grim.grimac.platform.fabric.utils.thread;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.platform.api.world.PlatformWorld;
import ac.grim.grimac.utils.math.Location;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

public class FabricFutureUtil {
    public static <U> CompletableFuture<U> supplySync(Supplier<U> supplier) {
        CompletableFuture<U> result = new CompletableFuture<>();
        GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            try {
                result.complete(supplier.get());
            } catch (RuntimeException exception) {
                result.completeExceptionally(exception);
            }
        });
        return result;
    }

    public static CompletableFuture<Boolean> teleportOnServerThread(Location location,
                                                                    Function<PlatformWorld, Boolean> teleport) {
        return supplySync(() -> {
            PlatformWorld world = location.getWorld();
            return world != null && world.isLoaded() && Boolean.TRUE.equals(teleport.apply(world));
        });
    }
}
