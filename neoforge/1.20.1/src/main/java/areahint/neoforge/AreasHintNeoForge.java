package areahint.neoforge;

import areahint.Areashint;
import areahint.gui.AreasHintConfigScreen;
import areahint.neoforge.client.ClientBootstrap;
import areahint.permission.LuckPermsCompat;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.ConfigScreenHandler;
import net.neoforged.neoforge.common.NeoForge;

@Mod(AreasHintNeoForge.MOD_ID)
public final class AreasHintNeoForge {
    public static final String MOD_ID = "areas_hint";

    public AreasHintNeoForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        NetworkPayloads.install(modBus);
        NeoForge.EVENT_BUS.addListener(LuckPermsCompat::gatherNodes);
        new Areashint().onInitialize();
        if (FMLEnvironment.dist.isClient()) {
            Client.register(modBus);
        }
    }

    // 独立类隔离客户端事件和界面类型，专用服务器只解析公共入口。
    private static final class Client {
        static void register(IEventBus modBus) {
            modBus.addListener(ClientBootstrap::registerKeys);
            ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory((client, parent) -> new AreasHintConfigScreen(parent)));
        }
    }
}
