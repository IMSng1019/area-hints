package areahint.neoforge.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gl.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RenderPipelines.class)
public interface RenderPipelineInvoker {
    // 在原版管线表内登记域名渲染管线，供着色器重新载入时使用。
    @Invoker("register")
    static RenderPipeline areashint$register(RenderPipeline pipeline) {
        throw new AssertionError();
    }
}
