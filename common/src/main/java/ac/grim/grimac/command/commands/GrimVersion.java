package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import ac.grim.grimac.utils.common.arguments.CommonGrimArguments;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.AllArgsConstructor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public class GrimVersion implements BuildableCommand {

    private static final AtomicReference<Component> updateMessage = new AtomicReference<>();
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.of(CommonGrimArguments.URL_TIMEOUT.value(), ChronoUnit.MILLIS))
            .build();
    private static long lastCheck;

    public static void checkForUpdatesAsync(Sender sender) {
        String current = GrimAPI.INSTANCE.getExternalAPI().getGrimVersion();
        sender.sendMessage(Component.text()
                .append(Component.text("Grim Version: ").color(NamedTextColor.GRAY))
                .append(Component.text(current).color(NamedTextColor.AQUA))
                .build());
        // use cached message if last check was less than 1 minute ago
        final long now = System.currentTimeMillis();
        if (now - lastCheck < 60000) {
            Component message = updateMessage.get();
            if (message != null) sender.sendMessage(message);
            return;
        }
        lastCheck = now;
        GrimAPI.INSTANCE.getScheduler().getAsyncScheduler().runNow(GrimAPI.INSTANCE.getGrimPlugin(), () -> checkForUpdates(sender));
    }

    // Using UserAgent format recommended by https://docs.modrinth.com/api/
    @SuppressWarnings("deprecation")
    private static void checkForUpdates(Sender sender) {
        try {
            //
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(CommonGrimArguments.API_URL.value() + "updates"))
                    .GET()
                    .header("User-Agent", "GrimAC/" + GrimAPI.INSTANCE.getExternalAPI().getGrimVersion())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.of(CommonGrimArguments.URL_TIMEOUT.value(), ChronoUnit.MILLIS))
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            final int statusCode = response.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                Component msg = updateMessage.get();
                sender.sendMessage(Objects.requireNonNullElseGet(msg, () -> Component.text()
                        .append(MessageUtil.miniMessage("%prefix%"))
                        .append(Component.text(" Failed to check latest GrimAC version. Update server responded with status code: ")
                                .color(NamedTextColor.YELLOW))
                        .append(Component.text(statusCode)
                                .color(getColorForStatusCode(statusCode))
                                .decorate(TextDecoration.BOLD))
                        .build()));
                return;
            }
            // Using old JsonParser method, as old versions of Gson don't include the static one
            JsonObject object = new JsonParser().parse(response.body()).getAsJsonObject();
            Component msg = formatUpdateMessage(GrimAPI.INSTANCE.getExternalAPI().getGrimVersion(), object);
            updateMessage.set(msg);
            sender.sendMessage(msg);
        } catch (Exception e) {
            sender.sendMessage(Component.text("Failed to check latest version.").color(NamedTextColor.RED));
            LogUtil.error("Failed to check latest GrimAC version.", e);
        }
    }

    static Component formatUpdateMessage(String current, JsonObject object) {
        String latest = getJsonString(object, "latest_version", "");
        String downloadPage = getJsonString(object, "download_page", "");
        String warning = getJsonString(object, "warning", "");
        // An explicit server status takes precedence over local comparison.
        Status status = object.has("status") && !object.get("status").isJsonNull()
                ? Status.getStatus(getJsonString(object, "status", "unknown"))
                : Status.getVersionStatus(current, latest);
        Component msg = switch (status) {
            case AHEAD ->
                    Component.text("You are using a development version of GrimAC").color(NamedTextColor.LIGHT_PURPLE);
            case UPDATED ->
                    Component.text("You are using the latest version of GrimAC").color(NamedTextColor.GREEN);
            case OUTDATED -> {
                var message = Component.text()
                        .append(Component.text("New GrimAC version found!").color(NamedTextColor.AQUA));
                if (!latest.isBlank()) {
                    message.append(Component.text(" Version ").color(NamedTextColor.GRAY))
                            .append(Component.text(latest).color(NamedTextColor.GRAY).decorate(TextDecoration.ITALIC));
                }
                if (!downloadPage.isBlank()) {
                    message.append(Component.text(" Download: ").color(NamedTextColor.GRAY))
                            .append(Component.text(downloadPage).color(NamedTextColor.GRAY).decorate(TextDecoration.UNDERLINED)
                                    .clickEvent(ClickEvent.openUrl(downloadPage)));
                }
                yield message.build();
            }
            case UNKNOWN ->
                    Component.text("Unable to determine whether GrimAC is up to date.").color(NamedTextColor.RED);
        };
        if (!warning.isBlank()) {
            msg = msg.append(Component.text(" " + warning).color(NamedTextColor.RED));
        }
        return msg;
    }

    private static String getJsonString(JsonObject object, String key, String defaultValue) {
        var value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : defaultValue;
    }

    private static NamedTextColor getColorForStatusCode(int code) {
        if (code >= 500) { // Server Errors (e.g., 500, 503)
            return NamedTextColor.RED;
        } else if (code >= 400) { // Client Errors (e.g., 403, 404)
            return NamedTextColor.RED;
        } else if (code >= 300) { // Redirection (e.g., 301, 302)
            return NamedTextColor.YELLOW;
        } else if (code >= 200) { // Success (e.g., 200, 201)
            return NamedTextColor.GREEN;
        }
        return NamedTextColor.GRAY; // Default for 1xx codes or others
    }

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("version")
                        .permission("grim.version")
                        .handler(this::handleVersion)
        );
    }

    private void handleVersion(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        checkForUpdatesAsync(sender);
    }

    @AllArgsConstructor
    private enum Status {
        AHEAD("ahead"),
        UPDATED("updated"),
        OUTDATED("outdated"),
        UNKNOWN("unknown");

        private final String id;

        public static Status getStatus(String id) {
            for (Status status : Status.values()) {
                if (status.id.equals(id)) return status;
            }
            return UNKNOWN;
        }

        private static Status getVersionStatus(String current, String latest) {
            int[] local = parseVersion(current);
            int[] remote = parseVersion(latest);
            if (local == null || remote == null) return UNKNOWN;

            for (int i = 0; i < local.length; i++) {
                if (local[i] < remote[i]) return OUTDATED;
                if (local[i] > remote[i]) return AHEAD;
            }
            return UPDATED;
        }

        private static int @Nullable [] parseVersion(String version) {
            // Grim development builds append a branch/hash and optional build flags.
            String core = version.trim().split("[+-]", 2)[0];
            String[] parts = core.split("\\.", -1);
            if (parts.length > 3) return null;

            int[] numbers = new int[3];
            try {
                for (int i = 0; i < parts.length; i++) {
                    numbers[i] = Integer.parseInt(parts[i]);
                }
                return numbers;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
