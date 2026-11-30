package areahint.xaero.minimap;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import xaero.common.AXaeroMinimap;
import xaero.common.minimap.element.render.MinimapElementRendererHandler;

/** 23.x 通过旧接口管理器装配覆盖层，地图处理器每帧传入当前变换。 */
public final class XaeroMinimapBridge {
    private static MinimapElementRendererHandler registered;
    private static MinimapTransformState transform = MinimapTransformState.EMPTY;

    private XaeroMinimapBridge() {}

    public static boolean initialize() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            var mod = AXaeroMinimap.INSTANCE;
            if (mod == null || mod.getInterfaces() == null) return;
            var minimap = mod.getInterfaces().getMinimapInterface();
            if (minimap == null) return;
            var handler = minimap.getOverMapRendererHandler();
            if (handler != null && registered != handler) {
                handler.add(new AreaMinimapRenderer());
                registered = handler;
            }
        });
        return true;
    }

    public static void setTransform(double ps, double pc, double zoom, int halfW, int halfH, boolean circle) {
        transform = new MinimapTransformState(ps, pc, zoom, halfW, halfH, circle);
    }

    public static MinimapTransformState captureTransform() { return transform; }
}
