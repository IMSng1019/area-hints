package areahint.neoforge.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;

public final class ClientTickEvents {
    public static final Registration<Consumer<Minecraft>> END_CLIENT_TICK = callback ->
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            callback.accept(Minecraft.getInstance());
        });
}
