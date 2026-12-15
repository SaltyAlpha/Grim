package ac.grim.grimac.platform.bukkit.sender;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.platform.api.sender.SenderFactory;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import ac.grim.grimac.utils.anticheat.LogUtil;
import net.kyori.adventure.platform.bukkit.BukkitAudiences;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.incendo.cloud.SenderMapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.UUID;

public class BukkitSenderFactory extends SenderFactory<CommandSender> implements SenderMapper<CommandSender, Sender>, AutoCloseable {
    private static final @Nullable PaperRichMessages PAPER_RICH_MESSAGES = PaperRichMessages.create();
    private volatile @Nullable BukkitAudiences audiences = BukkitAudiences.create(GrimACBukkitLoaderPlugin.LOADER);

    public void reopen() {
        if (audiences == null) audiences = BukkitAudiences.create(GrimACBukkitLoaderPlugin.LOADER);
    }

    @Override
    public void close() {
        BukkitAudiences current = audiences;
        audiences = null;
        if (current != null) current.close();
    }

    @Override
    protected String getName(CommandSender sender) {
        return sender instanceof Player ? sender.getName() : Sender.CONSOLE_NAME;
    }

    @Override
    protected UUID getUniqueId(CommandSender sender) {
        return sender instanceof Player player ? player.getUniqueId() : Sender.CONSOLE_UUID;
    }

    @Override
    protected void sendMessage(CommandSender sender, String message) {
        sender.sendMessage(message);
    }

    @Override
    protected void sendMessage(CommandSender sender, Component message) {
        BukkitAudiences current = audiences;
        if (current == null) return;
        if (sender instanceof Player && PAPER_RICH_MESSAGES != null && hasInteraction(message)
                && PAPER_RICH_MESSAGES.send(sender, message)) {
            return;
        }

        // we can safely send async for players and the console - otherwise, send it sync
        if (sender instanceof Player || sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender) {
            current.sender(sender).sendMessage(message);
        } else {
            GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(
                    GrimAPI.INSTANCE.getGrimPlugin(),
                    () -> {
                        if (audiences == current) current.sender(sender).sendMessage(message);
                    }
            );
        }
    }

    private static boolean hasInteraction(Component component) {
        if (component.clickEvent() != null || component.hoverEvent() != null) return true;
        for (Component child : component.children()) {
            if (hasInteraction(child)) return true;
        }
        return false;
    }

    /**
     * The old Bukkit audience drops click/hover styles when its rich chat facets are incompatible
     * with modern Paper. Cross the shaded Adventure boundary through the public native API instead.
     */
    private record PaperRichMessages(Method sendMessage, Object serializer, Method deserialize) {
        private static @Nullable PaperRichMessages create() {
            try {
                // Ask the server API for its own (not Grim's shaded) Adventure type.
                Class<?> component = CommandSender.class.getMethod("name").getReturnType();
                ClassLoader loader = component.getClassLoader();
                String serializerPackage = component.getPackageName() + ".serializer";
                // Keep the legacy sender when native Adventure cannot read the modern event JSON.
                Class.forName(serializerPackage + ".json.JSONOptions", false, loader).getField("EMIT_CLICK_EVENT_TYPE");
                Method sendMessage = CommandSender.class.getMethod("sendMessage", component);
                Class<?> serializer = Class.forName(serializerPackage + ".gson.GsonComponentSerializer", true, loader);
                return new PaperRichMessages(sendMessage, serializer.getMethod("gson").invoke(null),
                        serializer.getMethod("deserialize", Object.class));
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private boolean send(CommandSender sender, Component message) {
            try {
                Object nativeMessage = deserialize.invoke(serializer, GsonComponentSerializer.gson().serialize(message));
                sendMessage.invoke(sender, nativeMessage);
                return true;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LogUtil.warn("Unable to send interactive Paper command output through the native API", failure);
                return false;
            }
        }
    }

    @Override
    protected boolean hasPermission(CommandSender sender, String node) {
        return sender.hasPermission(node);
    }

    @Override
    protected boolean hasPermission(CommandSender sender, String node, boolean defaultIfUnset) {
        return sender.hasPermission(new Permission(node, defaultIfUnset ? PermissionDefault.TRUE : PermissionDefault.FALSE));
    }

    @Override
    protected void performCommand(CommandSender sender, String command) {
        Bukkit.dispatchCommand(sender, command);
    }

    @Override
    protected boolean isConsole(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
    }

    @Override
    protected boolean isPlayer(CommandSender sender) {
        return sender instanceof Player;
    }

    @Override
    public @NotNull Sender map(@NotNull CommandSender base) {
        return this.wrap(base);
    }

    @Override
    public @NotNull CommandSender reverse(@NotNull Sender mapped) {
        return this.unwrap(mapped);
    }
}
