package areahint.forge.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;

public final class ScreenKeyboardEvents {
    public interface Key {
        boolean allow(Screen screen, net.minecraft.client.input.KeyEvent key);
    }

    private static final ScreenCallback<ScreenEvent.KeyPressed.Pre> PRESS = new ScreenCallback<>();
    private static final ScreenCallback<ScreenEvent.KeyReleased.Pre> RELEASE = new ScreenCallback<>();

    static {
        ScreenEvent.KeyPressed.Pre.BUS.addListener((java.util.function.Predicate<ScreenEvent.KeyPressed.Pre>) PRESS::fire);
        ScreenEvent.KeyReleased.Pre.BUS.addListener((java.util.function.Predicate<ScreenEvent.KeyReleased.Pre>) RELEASE::fire);
    }

    public static Registration<Key> allowKeyPress(Screen screen) {
        return callback -> PRESS.add(screen, event -> !callback.allow(screen, event.getInfo()));
    }

    public static Registration<Key> allowKeyRelease(Screen screen) {
        return callback -> RELEASE.add(screen, event -> !callback.allow(screen, event.getInfo()));
    }
}
