package areahint.neoforge;

/** 物理客户端就绪后调用共享初始化流程。 */
public interface ClientModInitializer {
    void onInitializeClient();
}
