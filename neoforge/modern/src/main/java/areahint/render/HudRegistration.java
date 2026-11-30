package areahint.render;

import java.util.LinkedHashMap;
import java.util.Map;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.gui.GuiLayer;
import net.neoforged.neoforge.common.NeoForge;

/** 提示按首次注册顺序绘制；重建渲染器时原位更新对应提示。 */
public final class HudRegistration {
    private static final Map<String, GuiLayer> LAYERS = new LinkedHashMap<>();
    static {
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            for (var layer : LAYERS.values()) layer.render(event.getGuiGraphics(), event.getPartialTick());
        });
    }
    public static void register(String path, GuiLayer element) { LAYERS.put(path, element); }
}
