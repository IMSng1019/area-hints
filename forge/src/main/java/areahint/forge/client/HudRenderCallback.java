package areahint.forge.client;

import net.minecraft.client.gui.DrawContext;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Forge 50 起不再派发 RenderGuiEvent，使用原版 HUD 绘制完成回调。 */
public interface HudRenderCallback {
    List<HudRenderCallback> CALLBACKS = new CopyOnWriteArrayList<>();
    Registration<HudRenderCallback> EVENT = CALLBACKS::add;

    void render(DrawContext graphics, HUD_TICK_TYPE tick);
}
