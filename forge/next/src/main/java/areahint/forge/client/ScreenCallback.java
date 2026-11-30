package areahint.forge.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.listener.Priority;

/** 在界面重新初始化和关闭后清理它的回调。 */
final class ScreenCallback<E extends ScreenEvent> {
    private final Map<Screen, List<Predicate<E>>> callbacks = new IdentityHashMap<>();

    ScreenCallback() {
        ScreenEvent.Init.Pre.BUS.addListener(event -> { callbacks.remove(event.getScreen()); });
        ScreenEvent.Closing.BUS.addListener(Priority.LOWEST, event -> { callbacks.remove(event.getScreen()); });
    }

    void add(Screen screen, Predicate<E> callback) {
        callbacks.computeIfAbsent(screen, ignored -> new ArrayList<>()).add(callback);
    }

    boolean fire(E event) {
        var listeners = callbacks.get(event.getScreen());
        if (listeners == null) return false;
        for (var listener : listeners) {
            if (listener.test(event)) return true;
        }
        return false;
    }
}
