package example;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** 仅在客户端初始化一次。先检测能力，再加载含有新接口类型的联动类。 */
public final class ExampleClient implements ClientModInitializer {
    private AutoCloseable registration;

    @Override public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isModLoaded("areas-hint") && AreaApiSupport.supports("ADVANCED_QUICK_ACTIONS")) {
            registration = QuickActionExample.install(loader.getModContainer("area_hints_example").get());
        }
    }
}
