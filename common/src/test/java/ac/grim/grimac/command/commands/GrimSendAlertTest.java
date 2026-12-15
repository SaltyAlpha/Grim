package ac.grim.grimac.command.commands;

import ac.grim.grimac.platform.api.sender.Sender;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.help.HelpQuery;
import org.incendo.cloud.help.result.VerboseCommandResult;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimSendAlertTest {
    @Test
    void unwrapsOneCompletePairAndPreservesFormatting() {
        assertEquals("\"quoted text\"", GrimSendAlert.unwrapMessage("'\"quoted text\"'"));
        assertEquals("<hover:show_text:'&eDetails'>&bHover</hover>",
                GrimSendAlert.unwrapMessage("  \"<hover:show_text:'&eDetails'>&bHover</hover>\"  "));
        assertEquals("  &cAlert  ", GrimSendAlert.unwrapMessage("'  &cAlert  '"));
        assertEquals("a \\\"quote\\\" b", GrimSendAlert.unwrapMessage("\"a \\\"quote\\\" b\""));
    }

    @Test
    void leavesOrdinaryAndIncompleteQuotesUnchanged() {
        for (String message : new String[]{"  &aKeep spacing  ", "\"first\" then \"second\"", "\"not closed'",
                "\"escaped end\\\"", "''", "", "don't strip this"}) {
            assertEquals(message, GrimSendAlert.unwrapMessage(message));
        }
    }

    @Test
    void exposesDescriptionInCloudHelp() {
        var manager = newManager(true);
        var topic = assertInstanceOf(VerboseCommandResult.class,
                manager.createHelpHandler().query(HelpQuery.of(sender(), "grim sendalert")));
        var command = topic.entry().command();
        assertTrue(command.commandDescription().description().textDescription().contains("MiniMessage"));
        assertEquals("grim.sendalert", command.commandPermission().permissionString());
    }

    @Test
    void bothCommandNamesStillRequireSendAlertPermission() {
        var manager = newManager(false);
        var sender = sender();
        for (String alias : new String[]{"grim", "grimac"}) {
            var failure = assertThrows(CompletionException.class,
                    () -> manager.commandExecutor().executeCommand(sender, alias + " sendalert &cAlert").join());
            var denial = assertInstanceOf(NoPermissionException.class, failure.getCause());
            assertTrue(denial.missingPermission().permissions().stream()
                    .anyMatch(permission -> permission.permissionString().equals("grim.sendalert")));
        }
    }

    private static CommandManager<Sender> newManager(boolean allowed) {
        var manager = new CommandManager<Sender>(ExecutionCoordinator.simpleCoordinator(),
                CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(Sender sender, String permission) {
                return allowed;
            }
        };
        new GrimSendAlert().register(manager, null);
        return manager;
    }

    private static Sender sender() {
        return (Sender) Proxy.newProxyInstance(Sender.class.getClassLoader(), new Class<?>[]{Sender.class},
                (proxy, method, args) -> { throw new UnsupportedOperationException(method.getName()); });
    }
}
