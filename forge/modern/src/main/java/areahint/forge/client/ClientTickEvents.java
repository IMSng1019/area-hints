package areahint.forge.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent.ClientTickEvent;

public final class ClientTickEvents {
    public static final Registration<Consumer<Minecraft>> END_CLIENT_TICK = callback ->
        ClientTickEvent.Post.BUS.addListener((ClientTickEvent.Post event) -> {
            callback.accept(Minecraft.getInstance());
        });
}
