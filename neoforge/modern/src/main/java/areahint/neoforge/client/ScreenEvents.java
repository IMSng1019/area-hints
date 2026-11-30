package areahint.neoforge.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ScreenEvents {
    public interface Init {
        void init(Minecraft client, Screen screen, int width, int height);
    }

    public interface Render {
        void render(Screen screen, GuiGraphicsExtractor context, int mouseX, int mouseY, float delta);
    }

    public static final Registration<Init> AFTER_INIT = callback ->
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> {
            Screen screen = event.getScreen();
            callback.init(Minecraft.getInstance(), screen, screen.width, screen.height);
        });

    private static final ScreenCallback<ScreenEvent.Closing> REMOVE = new ScreenCallback<>(ScreenEvent.Closing.class);
    private static final ScreenCallback<ScreenEvent.Render.Post> RENDER = new ScreenCallback<>(ScreenEvent.Render.Post.class);

    public static Registration<Consumer<Screen>> remove(Screen screen) {
        return callback -> REMOVE.add(screen, event -> callback.accept(screen));
    }

    public static Registration<Render> afterExtract(Screen screen) {
        return callback -> RENDER.add(screen, event ->
            callback.render(screen, event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), event.getPartialTick()));
    }
}
