package areahint.forge;

import areahint.Areashint;
import areahint.forge.client.ClientBootstrap;
import areahint.gui.AreasHintConfigScreen;
import areahint.permission.LuckPermsCompat;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(AreasHintForge.MOD_ID)
public final class AreasHintForge {
    // Forge 登记 ID 使用下划线，网络频道、资源和存档仍沿用原命名空间。
    public static final String MOD_ID = "areas_hint";

    public AreasHintForge() {
        NetworkPayloads.install();
        MinecraftForge.EVENT_BUS.addListener(LuckPermsCompat::gatherNodes);
        new Areashint().onInitialize();
        if (FMLEnvironment.dist.isClient()) {
            Client.register();
        }
    }

    // 将引用游戏界面和按键的代码留在客户端加载，专用服务端仅执行公共初始化。
    private static final class Client {
        static void register() {
            // 49.0 的 FML 通过无参构造器初始化，配置界面工厂需要两个参数。
            FMLJavaModLoadingContext.get().getModEventBus().addListener(ClientBootstrap::registerKeys);
            ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory((client, parent) -> new AreasHintConfigScreen(parent)));
        }
    }
}
