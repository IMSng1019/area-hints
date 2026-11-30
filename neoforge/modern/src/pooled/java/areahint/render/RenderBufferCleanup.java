package areahint.render;

import areahint.neoforge.AreasHintNeoForge;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

// 26.2 起边界渲染器复用原生内存，随客户端关闭释放缓冲池。
@EventBusSubscriber(modid = AreasHintNeoForge.MOD_ID, value = Dist.CLIENT)
public final class RenderBufferCleanup {
    @SubscribeEvent
    public static void onClientShutdown(GameShuttingDownEvent event) {
        BufferCompat.closeCpuBuffers();
    }
}
