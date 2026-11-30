package areahint.neoforge.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientSendMessageEvents {
    private static final List<Predicate<String>> commandChecks = new CopyOnWriteArrayList<>();
    public static final Registration<Predicate<String>> ALLOW_COMMAND = commandChecks::add;
    public static final Registration<Predicate<String>> ALLOW_CHAT = callback ->
        NeoForge.EVENT_BUS.addListener((ClientChatEvent event) -> {
            if (!callback.test(event.getMessage())) event.setCanceled(true);
        });

    public static boolean allowCommand(String command) {
        for (var check : commandChecks) {
            if (!check.test(command)) return false;
        }
        return true;
    }
}
