package areahint.render;

import areahint.Areashint;
import areahint.boundviz.BoundVizRenderer;
import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.FramePassManager;
import net.minecraftforge.client.event.AddFramePassEvent;

public final class WorldRenderBridge {
    // 绘制线程仅消费当前帧提取的几何数据；废弃而未绘制的状态可被回收。
    private static final Map<LevelRenderState, List<BufferCompat.WorldBatch>> frames =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean registered;

    public static void extract(LevelRenderState state) {
        var camera = state.cameraRenderState;
        frames.put(state, BufferCompat.extractWorld(() ->
                BoundVizRenderer.render(new PoseStack(), camera.cullFrustum, camera.pos)));
    }

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        AddFramePassEvent.BUS.addListener(event -> event.addPass(
                Identifier.fromNamespaceAndPath(Areashint.MOD_ID, "boundaries"), new FramePassManager.PassDefinition() {
                    @Override
                    public void extracts(LevelTargetBundle targets, FramePass pass) {
                        targets.main = pass.readsAndWrites(targets.main);
                    }

                    @Override
                    public void executes(LevelRenderState state) {
                        var batches = frames.remove(state);
                        if (batches != null) batches.forEach(GeometryRenderer1215::draw);
                    }
                }));
    }
}
