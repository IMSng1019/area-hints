package areahint.forge.client;

import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import java.util.function.Consumer;

/** 由 Forge 客户端 Mixin 提供当前世界帧的相机矩阵。 */
public final class WorldRenderEvents {
    public record Context(MatrixStack matrixStack, Matrix4f positionMatrix, Matrix4f projectionMatrix) {}
    private static Consumer<Context> listener = context -> {};
    public static final Registration<Consumer<Context>> LAST = callback -> listener = listener.andThen(callback);

    public static void draw(Matrix4f view, Matrix4f projection) {
        listener.accept(new Context(new MatrixStack(), view, projection));
    }
}
