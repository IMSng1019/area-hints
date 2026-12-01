package areahint.forge;

import areahint.Areashint;
import areahint.AreashintClient;
import areahint.forge.client.KeyMappingHelper;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import areahint.gui.AreasHintConfigScreen;
import areahint.permission.LuckPermsCompat;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(AreasHintForge.MOD_ID)
public final class AreasHintForge {
    // Forge 登记 ID 使用下划线，网络频道、资源和存档仍沿用原命名空间。
    public static final String MOD_ID = "areas_hint";

    public AreasHintForge(FMLJavaModLoadingContext context) {
        NetworkPayloads.install();
        PermissionGatherEvent.Nodes.BUS.addListener(LuckPermsCompat::gatherNodes);
        new Areashint().onInitialize();
        if (FMLEnvironment.dist.isClient()) {
            Client.register(context);
        }
    }

    // 将引用游戏界面和按键的代码留在客户端加载，专用服务端仅执行公共初始化。
    private static final class Client {
        static void register(FMLJavaModLoadingContext context) {
            areahint.render.HudRegistration.install();
            // Forge 构建世界渲染器后才发布按键事件，帧通道必须在此提前挂载。
            areahint.render.WorldRenderBridge.register();
            RegisterKeyMappingsEvent.BUS.addListener(event -> {
                new AreashintClient().onInitializeClient();
                KeyMappingHelper.registerAll(event);
            });
            context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory(AreasHintConfigScreen::new));
        }
    }
}
