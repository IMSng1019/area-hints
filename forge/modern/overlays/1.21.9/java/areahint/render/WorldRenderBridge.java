package areahint.render;

import areahint.boundviz.BoundVizRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.state.WorldRenderState;
import org.joml.Matrix4f;
import java.util.List;

public final class WorldRenderBridge {
    private WorldRenderBridge() {}

    public static void register() {
        // ForgeWorldMixin 在原版状态提取与绘制阶段交接当前帧快照。
    }

    public static Runnable extract(WorldRenderState state, Matrix4f view, Matrix4f projection) {
        List<BufferCompat.WorldBatch> batches = BufferCompat.extractWorld(() -> BoundVizRenderer.render(
                new MatrixStack(), view, projection, state.cameraRenderState.pos));
        return () -> batches.forEach(GeometryRenderer1215::draw);
    }
}
