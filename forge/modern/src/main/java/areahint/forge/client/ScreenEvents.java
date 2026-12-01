package areahint.forge.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;

public final class ScreenEvents {
    public interface Init {
        void init(Minecraft client, Screen screen, int width, int height);
    }

    public interface Render {
        void render(Screen screen, GuiGraphicsExtractor context, int mouseX, int mouseY, float delta);
    }

    public static final Registration<Init> AFTER_INIT = callback ->
        ScreenEvent.Init.Post.BUS.addListener((ScreenEvent.Init.Post event) -> {
            Screen screen = event.getScreen();
            callback.init(Minecraft.getInstance(), screen, screen.width, screen.height);
        });

    private static final ScreenCallback<ScreenEvent.Closing> REMOVE = new ScreenCallback<>();
    private static final ScreenCallback<ScreenEvent.Render.Post> RENDER = new ScreenCallback<>();

    static {
        ScreenEvent.Closing.BUS.addListener(REMOVE::fire);
        ScreenEvent.Render.Post.BUS.addListener(RENDER::fire);
    }

    public static Registration<Consumer<Screen>> remove(Screen screen) {
        return callback -> REMOVE.add(screen, event -> { callback.accept(screen); return false; });
    }

    public static Registration<Render> afterExtract(Screen screen) {
        return callback -> RENDER.add(screen, event -> {
            callback.render(screen, event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), event.getPartialTick());
            return false;
        });
    }
}
