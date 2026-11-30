package areahint.render;

import areahint.Areashint;
import areahint.boundviz.BoundVizRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 把边界几何绑定在当前帧的状态对象，提取和绘制可以由不同线程执行。 */
public final class WorldRenderBridge {
    private static final ContextKey<List<BufferCompat.WorldBatch>> GEOMETRY =
            new ContextKey<>(Identifier.fromNamespaceAndPath(Areashint.MOD_ID, "world_geometry"));

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ExtractLevelRenderStateEvent.class, event -> {
            var camera = event.getRenderState().cameraRenderState;
            event.getRenderState().setRenderData(GEOMETRY, BufferCompat.extractWorld(() ->
                    BoundVizRenderer.render(new PoseStack(), camera.cullFrustum, camera.pos)));
        });
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, event -> {
            var batches = event.getLevelRenderState().getRenderData(GEOMETRY);
            if (batches != null) batches.forEach(GeometryRenderer1215::draw);
        });
    }
}
