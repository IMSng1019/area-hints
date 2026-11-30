package areahint.neoforge.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 每种界面事件只挂一次总线，回调随具体界面的重建或关闭释放。 */
final class ScreenCallback<E extends ScreenEvent> {
    private final Map<Screen, List<Consumer<E>>> callbacks = new IdentityHashMap<>();

    ScreenCallback(Class<E> eventType) {
        NeoForge.EVENT_BUS.addListener(eventType, event -> {
            var listeners = callbacks.get(event.getScreen());
            if (listeners != null) listeners.forEach(listener -> listener.accept(event));
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Pre.class, event -> callbacks.remove(event.getScreen()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, ScreenEvent.Closing.class, event -> callbacks.remove(event.getScreen()));
    }

    void add(Screen screen, Consumer<E> listener) {
        callbacks.computeIfAbsent(screen, ignored -> new ArrayList<>()).add(listener);
    }
}
