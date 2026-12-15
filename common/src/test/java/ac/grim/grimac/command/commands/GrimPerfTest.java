package ac.grim.grimac.command.commands;

import ac.grim.grimac.platform.api.sender.Sender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimPerfTest {
    private static final List<String> SPELLINGS = List.of("grim perf", "grim performance",
            "grimac perf", "grimac performance");

    private final List<Component> replies = new ArrayList<>();
    private boolean allowPerf = true;
    private final Sender sender = (Sender) Proxy.newProxyInstance(Sender.class.getClassLoader(),
            new Class<?>[]{Sender.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendMessage") && args[0] instanceof Component message) {
                    replies.add(message);
                    return null;
                }
                throw new AssertionError("Unexpected sender callback: " + method.getName());
            });
    private final CommandManager<Sender> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(), command -> true) {
        @Override
        public boolean hasPermission(Sender sender, String permission) {
            return allowPerf || !permission.equals("grim.performance");
        }
    };

    GrimPerfTest() {
        new GrimPerf().register(manager, null);
    }

    @Test
    void bothSpellingsHaveIndependentNativeLiteralBranches() {
        for (String literal : List.of("perf", "performance")) {
            assertTrue(manager.commands().stream().anyMatch(command -> command.components().size() == 2
                    && command.components().get(0).name().equals("grim")
                    && command.components().get(1).name().equals(literal)
                    && command.commandPermission().permissionString().equals("grim.performance")), literal);
        }
    }

    @Test
    void shortAndLongNamesReturnTheSameTwoReports() {
        manager.commandExecutor().executeCommand(sender, "grim perf").join();
        List<Component> expected = List.copyOf(replies);
        assertEquals(2, expected.size());
        assertTrue(expected.get(0).children().get(0) instanceof TextComponent line
                && line.content().contains("(avg. 500)"));
        assertTrue(expected.get(1).children().get(0) instanceof TextComponent line
                && line.content().contains("(avg. 20k)"));

        for (String spelling : SPELLINGS) {
            replies.clear();
            manager.commandExecutor().executeCommand(sender, spelling).join();
            assertEquals(expected, replies, spelling);
        }
    }

    @Test
    void everySpellingStillRequiresGrimPerformance() {
        allowPerf = false;
        for (String spelling : SPELLINGS) {
            CompletionException denial = assertThrows(CompletionException.class,
                    () -> manager.commandExecutor().executeCommand(sender, spelling).join(), spelling);
            assertInstanceOf(NoPermissionException.class, denial.getCause(), spelling);
        }
        assertTrue(replies.isEmpty());
    }
}
