package areahint.permission;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.server.permission.PermissionAPI;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;
import net.minecraftforge.versions.forge.ForgeVersion;

/** 为同一发行包支持 Forge 38 和 39 的两套权限节点登记接口。 */
public final class LegacyPermissionRegistration {
    private LegacyPermissionRegistration() {}

    public static void install(IEventBus modBus) {
        if (ForgeVersion.getVersion().startsWith("38.")) {
            modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(LegacyPermissionRegistration::register38));
        } else {
            GatherNodes.install();
        }
    }

    private static void register38() {
        // 38 独有的等级枚举在 39 的编译类路径中缺席，按原始公开签名解析一次。
        try {
            Class<?> level = Class.forName("net.minecraftforge.server.permission.DefaultPermissionLevel");
            var register = PermissionAPI.class.getMethod("registerNode", String.class, level, String.class);
            Object none = level.getField("NONE").get(null);
            for (String node : PermissionNodes.all()) {
                register.invoke(null, node, none, "");
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("无法通过 Forge 38 登记域名权限节点", error);
        }
    }

    // 38 不加载这个类，避免解析 39 才引入的事件签名。
    private static final class GatherNodes {
        static void install() {
            MinecraftForge.EVENT_BUS.addListener(GatherNodes::gather);
        }

        static void gather(PermissionGatherEvent.Nodes event) {
            for (String node : PermissionNodes.all()) {
                int separator = node.indexOf('.');
                event.addNodes(new PermissionNode<>(node.substring(0, separator), node.substring(separator + 1),
                        PermissionTypes.BOOLEAN, (player, uuid, context) -> false));
            }
        }
    }
}
