package areahint.neoforge;

import areahint.Areashint;
import areahint.gui.AreasHintConfigScreen;
import areahint.neoforge.client.ClientBootstrap;
import areahint.permission.LuckPermsCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(AreasHintNeoForge.MOD_ID)
public final class AreasHintNeoForge {
    public static final String MOD_ID = "areas_hint";

    public AreasHintNeoForge(IEventBus modBus, Dist dist, ModContainer container) {
        NetworkPayloads.install(modBus);
        NeoForge.EVENT_BUS.addListener(LuckPermsCompat::gatherNodes);
        new Areashint().onInitialize();
        if (dist.isClient()) {
            Client.register(modBus, container);
        }
    }

    // 独立类隔离客户端事件和界面类型，专用服务器只解析公共入口。
    private static final class Client {
        static void register(IEventBus modBus, ModContainer container) {
            modBus.addListener(ClientBootstrap::registerKeys);
            java.util.function.Supplier<IConfigScreenFactory> settings = () -> (ignored, parent) -> new AreasHintConfigScreen(parent);
            container.registerExtensionPoint(IConfigScreenFactory.class, settings);
        }
    }
}
