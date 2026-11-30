package areahint.neoforge.client;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;

public final class ScreenKeyboardEvents {
    public interface Key {
        boolean allow(Screen screen, net.minecraft.client.input.KeyEvent key);
    }

    private static final ScreenCallback<ScreenEvent.KeyPressed.Pre> PRESS = new ScreenCallback<>(ScreenEvent.KeyPressed.Pre.class);
    private static final ScreenCallback<ScreenEvent.KeyReleased.Pre> RELEASE = new ScreenCallback<>(ScreenEvent.KeyReleased.Pre.class);

    public static Registration<Key> allowKeyPress(Screen screen) {
        return callback -> PRESS.add(screen, event -> {
            if (!callback.allow(screen, event.getKeyEvent())) event.setCanceled(true);
        });
    }

    public static Registration<Key> allowKeyRelease(Screen screen) {
        return callback -> RELEASE.add(screen, event -> {
            if (!callback.allow(screen, event.getKeyEvent())) event.setCanceled(true);
        });
    }
}
