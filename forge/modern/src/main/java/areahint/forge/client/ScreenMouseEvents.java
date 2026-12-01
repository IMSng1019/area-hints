package areahint.forge.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;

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

    private static final ScreenCallback<ScreenEvent.MouseButtonPressed.Pre> PRESS = new ScreenCallback<>();
    private static final ScreenCallback<ScreenEvent.MouseButtonReleased.Pre> RELEASE = new ScreenCallback<>();
    private static final ScreenCallback<ScreenEvent.MouseButtonReleased.Post> AFTER_RELEASE = new ScreenCallback<>();
    private static final ScreenCallback<ScreenEvent.MouseScrolled.Pre> SCROLL = new ScreenCallback<>();

    static {
        ScreenEvent.MouseButtonPressed.Pre.BUS.addListener((java.util.function.Predicate<ScreenEvent.MouseButtonPressed.Pre>) PRESS::fire);
        ScreenEvent.MouseButtonReleased.Pre.BUS.addListener((java.util.function.Predicate<ScreenEvent.MouseButtonReleased.Pre>) RELEASE::fire);
        ScreenEvent.MouseButtonReleased.Post.BUS.addListener(event -> { AFTER_RELEASE.fire(event); });
        ScreenEvent.MouseScrolled.Pre.BUS.addListener((java.util.function.Predicate<ScreenEvent.MouseScrolled.Pre>) SCROLL::fire);
    }

    public static Registration<Button> allowMouseClick(Screen screen) {
        return callback -> PRESS.add(screen, event -> !callback.allow(screen, event.getInfo()));
    }

    public static Registration<Button> allowMouseRelease(Screen screen) {
        return callback -> RELEASE.add(screen, event -> !callback.allow(screen,
                new net.minecraft.client.input.MouseButtonEvent(event.getMouseX(), event.getMouseY(), new net.minecraft.client.input.MouseButtonInfo(event.getButton(), 0))));
    }

    public static Registration<Release> afterMouseRelease(Screen screen) {
        return callback -> AFTER_RELEASE.add(screen, event ->
            callback.release(screen, new net.minecraft.client.input.MouseButtonEvent(event.getMouseX(), event.getMouseY(), new net.minecraft.client.input.MouseButtonInfo(event.getButton(), 0)), event.wasHandled()));
    }

    public static Registration<Scroll> allowMouseScroll(Screen screen) {
        return callback -> SCROLL.add(screen, event -> !callback.allow(screen,
                event.getMouseX(), event.getMouseY(), event.getDeltaX(), event.getDeltaY()));
    }
}
