package areahint.forge.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.minecraftforge.client.event.ClientChatEvent;

public final class ClientSendMessageEvents {
    private static final List<Predicate<String>> commandChecks = new CopyOnWriteArrayList<>();
    public static final Registration<Predicate<String>> ALLOW_COMMAND = commandChecks::add;
    public static final Registration<Predicate<String>> ALLOW_CHAT = callback ->
        ClientChatEvent.BUS.addListener((Predicate<ClientChatEvent>) event -> !callback.test(event.getMessage()));

    public static boolean allowCommand(String command) {
        for (var check : commandChecks) {
            if (!check.test(command)) return false;
        }
        return true;
    }
}
