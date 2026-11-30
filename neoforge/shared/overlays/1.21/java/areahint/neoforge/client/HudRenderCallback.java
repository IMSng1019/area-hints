package areahint.neoforge.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

@FunctionalInterface
public interface HudRenderCallback {
    Registration<HudRenderCallback> EVENT = callback ->
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event) ->
            callback.render(event.getGuiGraphics(), event.getPartialTick()));

    void render(DrawContext context, RenderTickCounter tickDelta);
}
