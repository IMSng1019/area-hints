package areahint.neoforge.client;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;

public final class ScreenMouseEvents {
    public interface Button {
        boolean allow(Screen screen, net.minecraft.client.input.MouseButtonEvent click);
    }

    public interface Release {
        boolean release(Screen screen, net.minecraft.client.input.MouseButtonEvent click, boolean consumed);
    }

    public interface Scroll {
        boolean allow(Screen screen, double x, double y, double horizontal, double vertical);
    }

    private static final ScreenCallback<ScreenEvent.MouseButtonPressed.Pre> PRESS = new ScreenCallback<>(ScreenEvent.MouseButtonPressed.Pre.class);
    private static final ScreenCallback<ScreenEvent.MouseButtonReleased.Pre> RELEASE = new ScreenCallback<>(ScreenEvent.MouseButtonReleased.Pre.class);
    private static final ScreenCallback<ScreenEvent.MouseButtonReleased.Post> AFTER_RELEASE = new ScreenCallback<>(ScreenEvent.MouseButtonReleased.Post.class);
    private static final ScreenCallback<ScreenEvent.MouseScrolled.Pre> SCROLL = new ScreenCallback<>(ScreenEvent.MouseScrolled.Pre.class);

    public static Registration<Button> allowMouseClick(Screen screen) {
        return callback -> PRESS.add(screen, event -> {
            if (!callback.allow(screen, event.getMouseButtonEvent())) event.setCanceled(true);
        });
    }

    public static Registration<Button> allowMouseRelease(Screen screen) {
        return callback -> RELEASE.add(screen, event -> {
            if (!callback.allow(screen, event.getMouseButtonEvent())) event.setCanceled(true);
        });
    }

    public static Registration<Release> afterMouseRelease(Screen screen) {
        return callback -> AFTER_RELEASE.add(screen, event ->
            callback.release(screen, event.getMouseButtonEvent(), event.getReleaseResult()));
    }

    public static Registration<Scroll> allowMouseScroll(Screen screen) {
        return callback -> SCROLL.add(screen, event -> {
            if (!callback.allow(screen, event.getMouseX(), event.getMouseY(), event.getScrollDeltaX(), event.getScrollDeltaY())) {
                event.setCanceled(true);
            }
        });
    }
}
