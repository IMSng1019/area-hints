package areahint.neoforge.client;

import net.minecraft.client.util.math.MatrixStack;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

public final class WorldRenderEvents {
    public record Context(MatrixStack matrixStack, Matrix4f positionMatrix) {}

    public static final Registration<java.util.function.Consumer<Context>> LAST = callback ->
            NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                    callback.accept(new Context(event.getPoseStack(), event.getModelViewMatrix()));
                }
            });

    private WorldRenderEvents() {}
}
