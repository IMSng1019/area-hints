package areahint.neoforge;

import areahint.Areashint;
import areahint.AreashintClient;
import areahint.gui.AreasHintConfigScreen;
import areahint.handshake.ServerModHandshake;
import areahint.network.AreahintPayloadTypes;
import areahint.neoforge.client.KeyMappingHelper;
import areahint.permission.LuckPermsCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(AreasHintNeoForge.MOD_ID)
public final class AreasHintNeoForge {
    public static final String MOD_ID = "areas_hint";

    public AreasHintNeoForge(IEventBus bus, Dist dist, ModContainer mod) {
        bus.addListener(AreahintPayloadTypes::register);
        ServerModHandshake.install(bus);
        NeoForge.EVENT_BUS.addListener(LuckPermsCompat::gatherNodes);
        new Areashint().onInitialize();
        if (dist.isClient()) Client.install(bus, mod);
    }

    // 独立的内部类将专用服务端与客户端配置界面、渲染及按键类型隔离。
    private static final class Client {
        static void install(IEventBus bus, ModContainer mod) {
            mod.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> new AreasHintConfigScreen(parent));
            bus.addListener(RegisterKeyMappingsEvent.class, event -> {
                new AreashintClient().onInitializeClient();
                KeyMappingHelper.registerAll(event);
            });
        }
    }
}
