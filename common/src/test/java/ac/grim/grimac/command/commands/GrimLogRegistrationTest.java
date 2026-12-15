package ac.grim.grimac.command.commands;

import ac.grim.grimac.platform.api.sender.Sender;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimLogRegistrationTest {
    private static final List<String> SPELLINGS = List.of("grim log", "grim logs", "grimac log", "grimac logs", "gl");
    private static final int NONEXISTENT_LOG = Integer.MAX_VALUE;

    private boolean allowLogs = true;
    private final Sender sender = (Sender) Proxy.newProxyInstance(Sender.class.getClassLoader(),
            new Class<?>[]{Sender.class}, (proxy, method, args) -> {
                throw new AssertionError("Unexpected sender callback: " + method.getName());
            });
    private final CommandManager<Sender> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(), command -> true) {
        @Override
        public boolean hasPermission(Sender sender, String permission) {
            return allowLogs || !permission.equals("grim.log");
        }
    };

    GrimLogRegistrationTest() {
        new GrimLog().register(manager, null);
    }

    @Test
    void bothLogNamesHaveNativeLiteralBranchesContainingTheFlagId() {
        for (String literal : List.of("log", "logs")) {
            assertTrue(manager.commands().stream().anyMatch(command -> command.components().size() == 3
                    && command.components().get(0).name().equals("grim")
                    && command.components().get(1).name().equals(literal)
                    && command.components().get(2).name().equals("flagId")), literal);
        }
    }

    @Test
    void everySpellingAcceptsOneIntegerAndRequiresTheSamePermission() {
        for (String spelling : SPELLINGS) {
            CommandContext<Sender> context = new CommandContext<>(sender, manager);
            Command<Sender> command = manager.commandTree().parse(context, input(spelling), Runnable::run).join();
            assertEquals("grim.log", command.commandPermission().permissionString(), spelling);
            assertEquals(NONEXISTENT_LOG, (int) context.get("flagId"), spelling);
        }
    }

    @Test
    void sendersWithoutGrimLogCannotUseAnySpelling() {
        allowLogs = false;
        for (String spelling : SPELLINGS) {
            CommandContext<Sender> context = new CommandContext<>(sender, manager);
            CompletionException denial = assertThrows(CompletionException.class,
                    () -> manager.commandTree().parse(context, input(spelling), Runnable::run).join(), spelling);
            assertInstanceOf(NoPermissionException.class, denial.getCause(), spelling);
        }
    }

    private static CommandInput input(String spelling) {
        return CommandInput.of(spelling + " " + NONEXISTENT_LOG);
    }
}
