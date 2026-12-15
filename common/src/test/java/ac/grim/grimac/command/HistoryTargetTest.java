package ac.grim.grimac.command;

import ac.grim.grimac.command.commands.GrimHistory;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryTargetTest {
    private boolean allowRepair = true;
    private final List<Component> messages = new ArrayList<>();
    private final Sender sender = (Sender) Proxy.newProxyInstance(Sender.class.getClassLoader(),
            new Class<?>[]{Sender.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendMessage") && args[0] instanceof Component message) {
                    messages.add(message);
                    return null;
                }
                throw new AssertionError("Unexpected sender callback: " + method.getName());
            });
    private final CommandManager<Sender> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(), command -> true) {
        @Override
        public boolean hasPermission(Sender sender, String permission) {
            return allowRepair || !permission.equals("grim.history.repair");
        }
    };

    HistoryTargetTest() {
        new GrimHistory().register(manager, new CloudPlatformCommandArguments() {
            @Override
            public ParserDescriptor<Sender, PlayerSelector> singlePlayerSelectorParser() {
                throw new AssertionError("History uses names or UUIDs, not player selectors");
            }

            @Override
            public SuggestionProvider<Sender> onlinePlayerSuggestions() {
                return SuggestionProvider.blocking((ctx, in) -> List.of(
                        Suggestion.suggestion("*_Easy"), Suggestion.suggestion("Steve")));
            }
        });
    }

    private CommandContext<Sender> parse(String input, String expectedPermission) {
        CommandContext<Sender> context = new CommandContext<>(sender, manager);
        Command<Sender> command = manager.commandTree().parse(context, CommandInput.of(input), Runnable::run).join();
        assertEquals(expectedPermission, command.commandPermission().permissionString());
        return context;
    }

    @Test
    void quotedNamesWorkWithBothHistoryBranchesAndFollowingArguments() {
        assertEquals("*_Easy", parse("grim history \"*_Easy\"", "grim.history").get("target"));
        CommandContext<Sender> detail = parse("grim hist player '*_Easy' session latest page 3", "grim.history");
        assertEquals("*_Easy", detail.get("target"));
        assertEquals("latest", detail.get("session"));
        assertEquals(3, (int) detail.get("page_number"));
    }

    @Test
    void plainNamesUuidsAndRepairPermissionStayUnchanged() {
        assertEquals("Steve", parse("grim history Steve page 2", "grim.history").get("target"));
        String uuid = "00000000-0000-0000-0000-000000000001";
        assertEquals(uuid, parse("grim history " + uuid, "grim.history").get("target"));
        assertEquals("repair", parse("grim history player repair", "grim.history").get("target"));
        parse("grim history repair check-ids", "grim.history.repair");
    }

    @Test
    void bothSpellingsHaveIndependentLiteralBranchesForNativeBrigadier() {
        // Cloud's own parser accepts a subcommand alias even when Paper does not expose
        // its argument children. Each spelling needs a complete, native command path.
        for (String literal : List.of("history", "hist")) {
            var commands = manager.commands().stream()
                    .filter(command -> command.components().get(1).name().equals(literal)).toList();
            assertTrue(commands.stream().anyMatch(command -> command.commandPermission()
                    .permissionString().equals("grim.history") && command.components().get(2).name().equals("player")));
            assertTrue(commands.stream().anyMatch(command -> command.commandPermission()
                    .permissionString().equals("grim.history.repair") && command.components().get(2).name().equals("repair")));
        }
    }

    @Test
    void historyPermissionDoesNotGrantRepair() {
        allowRepair = false;
        assertEquals("repair", parse("grim history player repair", "grim.history").get("target"));
        for (String literal : List.of("history", "hist")) {
            CompletionException denial = assertThrows(CompletionException.class,
                    () -> parse("grim " + literal + " repair check-ids", "grim.history.repair"));
            assertInstanceOf(NoPermissionException.class, denial.getCause());
        }
    }

    @Test
    void sessionHelpPrintsAReusableQuotedArgument() {
        manager.commandExecutor().executeCommand(sender, "grim history player '*_Easy' session").join();
        assertTrue(messages.get(0).children().stream()
                .anyMatch(part -> part instanceof TextComponent text && text.content().equals("\"*_Easy\"")));
    }

    @Test
    void onlineSuggestionsAreUsableAsSingleArguments() {
        List<String> options = manager.suggestionFactory().suggestImmediately(sender, "grim history player ")
                .list().stream().map(Suggestion::suggestion).toList();
        assertTrue(options.contains("Steve"), options.toString());
        assertTrue(options.contains("\"*_Easy\""), options.toString());
    }
}
