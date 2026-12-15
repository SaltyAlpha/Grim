package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

public class GrimSendAlert implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("sendalert")
                        .commandDescription(Description.of("Send a MiniMessage or legacy-formatted alert to alert recipients"))
                        .permission("grim.sendalert")
                        .required("message", StringParser.greedyStringParser())
                        .handler(this::handleSendAlert)
        );
    }

    private void handleSendAlert(@NotNull CommandContext<Sender> context) {
        String string = unwrapMessage(context.get("message"));
        string = MessageUtil.replacePlaceholders((Sender) null, string);
        Component message = MessageUtil.miniMessage(string);
        GrimAPI.INSTANCE.getAlertManager().sendAlert(message, null);
    }

    // The greedy parser leaves quotes in place. Remove a single pair only
    // when it encloses the whole message; leave inner MiniMessage syntax alone.
    static String unwrapMessage(String raw) {
        String input = raw.strip();
        if (input.length() < 3) return raw;
        char quote = input.charAt(0);
        if (quote != '"' && quote != '\'') return raw;
        for (int i = 1; i < input.length(); i++) {
            char current = input.charAt(i);
            if (current == '\\') {
                i++; // Skip an escaped quote (or backslash) without changing it.
            } else if (current == quote) {
                return i == input.length() - 1 ? input.substring(1, i) : raw;
            }
        }
        return raw;
    }
}
