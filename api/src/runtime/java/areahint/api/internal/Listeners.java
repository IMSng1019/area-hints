package areahint.api.internal;

import java.util.Objects;
import java.util.function.Consumer;

import areahint.api.v1.Subscription;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

final class Listeners<T> {
    private final CopyOnWriteArrayList<Consumer<T>> callbacks = new CopyOnWriteArrayList<>();

    Subscription add(Consumer<T> callback) {
        Consumer<T> registration = Objects.requireNonNull(callback)::accept;
        callbacks.add(registration);
        return () -> callbacks.remove(registration);
    }

    int size() { return callbacks.size(); }
    void clear() { callbacks.clear(); }
    boolean empty() { return callbacks.isEmpty(); }

    void emit(T event) {
        for (Consumer<T> callback : callbacks) {
            try {
                callback.accept(event);
            } catch (RuntimeException | LinkageError failure) {
                Logger.getLogger("areas-hint").log(Level.WARNING, "域名 API 监听器异常", failure);
            }
        }
    }
}
