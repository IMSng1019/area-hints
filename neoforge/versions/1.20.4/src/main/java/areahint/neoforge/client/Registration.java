package areahint.neoforge.client;

/** 将共享客户端逻辑的回调注册到对应的 NeoForge 事件。 */
@FunctionalInterface
public interface Registration<T> {
    void register(T callback);
}
