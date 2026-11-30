package areahint.forge.client;

import net.minecraft.client.gui.screen.Screen;
import net.minecraftforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Forge 事件总线 7 由监听器的布尔返回值决定是否取消输入。 */
final class ScreenCallback<E extends ScreenEvent> {
    private final Map<Screen, List<Predicate<E>>> callbacks = new IdentityHashMap<>();

    ScreenCallback(Consumer<Predicate<E>> subscribe) {
        subscribe.accept(event -> {
            var listeners = callbacks.get(event.getScreen());
            if (listeners != null) {
                for (var listener : listeners) if (listener.test(event)) return true;
            }
            return false;
        });
        ScreenEvent.Init.Pre.BUS.addListener(event -> { callbacks.remove(event.getScreen()); });
        ScreenEvent.Closing.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST,
                event -> callbacks.remove(event.getScreen()));
    }

    void add(Screen screen, Consumer<E> listener) {
        addCancellation(screen, event -> { listener.accept(event); return false; });
    }

    void addCancellation(Screen screen, Predicate<E> listener) {
        callbacks.computeIfAbsent(screen, ignored -> new ArrayList<>()).add(listener);
    }
}
