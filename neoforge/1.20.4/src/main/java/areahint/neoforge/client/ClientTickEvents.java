package areahint.neoforge.client;

import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TickEvent;

public final class ClientTickEvents {
    public static final Registration<Consumer<MinecraftClient>> END_CLIENT_TICK = callback ->
        NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) callback.accept(MinecraftClient.getInstance());
        });
}
