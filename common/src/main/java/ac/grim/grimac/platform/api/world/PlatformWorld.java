package ac.grim.grimac.platform.api.world;

import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.function.Supplier;

public interface PlatformWorld {
    boolean isChunkLoaded(int chunkX, int chunkZ);

    WrappedBlockState getBlockAt(int x, int y, int z);

    String getName();

    @Nullable UUID getUID();

    PlatformChunk getChunkAt(int currChunkX, int currChunkZ);

    boolean isLoaded();

    /**
     * Captures a reference that can resolve this world later without keeping a world or player alive.
     * Call the returned supplier before using the world, and verify that the world is still loaded.
     */
    default Supplier<@Nullable PlatformWorld> createWorldLookup() {
        WeakReference<PlatformWorld> world = new WeakReference<>(this);
        return world::get;
    }
}
