package areahint.render;

import areahint.AreashintClient;
import areahint.config.ClientConfig;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleTiming;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** 三种后端各自保留播放状态，复用同一套取时、排版和绘制逻辑。 */
abstract class TitleHudRenderer extends TitlePlayback implements RenderManager.IRender {
    private final MinecraftClient client;
    private final boolean cpu;
    private String currentColor;
    private String currentSubtitleColor;

    TitleHudRenderer(MinecraftClient client, boolean cpu) {
        this.client = client;
        this.cpu = cpu;
        ClientTickEvents.END_CLIENT_TICK.register(ignored -> {
            if (currentText != null) tick(clockMs());
        });
        HudRenderCallback.EVENT.register((context, delta) -> draw(context));
    }

    @Override
    public final void renderTitle(String title, String color, String subtitle, String subtitleColor) {
        // 只在触发时读取工程，打开草稿或应用新时长不会重置正在播放的时间轴。
        TitleProject project = ClientConfig.getTitleProject();
        TitleTiming timing = project == null ? null : project.timing();
        if (!start(title, subtitle, timing, clockMs(timing))) return;
        currentColor = color == null ? "#FFFFFF" : color;
        currentSubtitleColor = subtitleColor == null ? "#FFFFFF" : subtitleColor;
        AreashintClient.LOGGER.info("{}: 开始显示区域标题: {}", getClass().getSimpleName(), title);
    }

    protected boolean available() {
        return true;
    }

    private void draw(DrawContext context) {
        if (currentText == null || client.player == null || !available() || !sample(clockMs())) return;
        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        TitlePreviewRenderer.drawFrame(context, width, height, currentText, currentColor, currentSubtitle,
                currentSubtitleColor, ClientConfig.getTitleSize(), ClientConfig.getSubtitleSize(),
                cpu, lastAlpha, lastYOffset, colorTimeMs, ClientConfig.titleFonts().current(), false);
    }
}
