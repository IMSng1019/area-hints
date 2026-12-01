package areahint.render;

import areahint.boundviz.BoundVizRenderer;
import areahint.neoforge.mixin.FrustumAccessor;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.context.ContextParameter;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

import java.util.List;

public final class WorldRenderBridge {
    private static final ContextParameter<List<BufferCompat.WorldBatch>> GEOMETRY =
            new ContextParameter<>(Identifier.of("areas-hint", "world_geometry"));

    private WorldRenderBridge() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ExtractLevelRenderStateEvent event) -> {
            var state = event.getRenderState();
            var frustum = (FrustumAccessor) event.getFrustum();
            // 将几何快照存入当前帧，主绘制阶段只读取这份快照。
            state.setRenderData(GEOMETRY, BufferCompat.extractWorld(() -> BoundVizRenderer.render(
                    new MatrixStack(), new Matrix4f(), frustum.areashint$getViewProjection(), state.cameraRenderState.pos)));
        });
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent.AfterTranslucentBlocks event) -> {
            var batches = event.getLevelRenderState().getRenderData(GEOMETRY);
            if (batches != null) batches.forEach(GeometryRenderer1215::draw);
        });
    }
}
