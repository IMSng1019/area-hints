package areahint.neoforge.client;

import areahint.neoforge.mixin.FrustumAccessor;
import net.minecraft.client.util.math.MatrixStack;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

public final class WorldRenderEvents {
    public record Context(MatrixStack matrixStack, Matrix4f positionMatrix, Matrix4f projectionMatrix) {}

    public static final Registration<java.util.function.Consumer<Context>> LAST = callback ->
            NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent.AfterLevel event) -> {
                var frustum = (FrustumAccessor) event.getFrustum();
                // 投影参数传入完整剔除矩阵，单位视图矩阵使共享绘制器保留这个乘积。
                callback.accept(new Context(event.getPoseStack(), new Matrix4f(), frustum.areashint$getViewProjection()));
            });

    private WorldRenderEvents() {}
}
