package areahint.render;

import areahint.AreashintClient;
import areahint.config.ClientConfig;
import areahint.soundevent.TitleAudioClient;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleContext;
import areahint.titleeditor.TitleSequence;
import areahint.titleeditor.TitleTiming;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** 三种后端各自保留播放状态，复用同一套取时、排版和绘制逻辑。 */
abstract class TitleHudRenderer extends TitlePlayback implements RenderManager.IRender {
    private final MinecraftClient client;
    private final boolean cpu;
    private final TitleSequence sequence = new TitleSequence();
    private boolean audio;
    private long pausedAt = -1, pausedMs;
    private int generation;
    private List<TitleContext.Part> currentParts;
    private String currentSubtitleColor;

    TitleHudRenderer(MinecraftClient client, boolean cpu) {
        this.client = client;
        this.cpu = cpu;
        ClientTickEvents.END_CLIENT_TICK.register(ignored -> {
            if (sequence.active()) sequence.advance(sync());
            if (currentText != null) tick(clockMs());
        });
        HudRenderCallback.EVENT.register((context, delta) -> draw(context));
    }

    private static long nowMs() { return System.nanoTime() / 1_000_000L; }

    final void showProject(TitleProject project, TitleContext context, TitleProject.Visit visit) {
        super.clearTitle();
        // 没有音轨的工程也可能启用排队或并行，重新应用后不能将旧快照混入新到达。
        if (generation != TitleAudioClient.generation()) clearTitle();
        var prompt = TitleAudioClient.prompt(project, context, visit);
        audio = prompt != null || !project.legacySound && project.hasCustomSound() || audio && sequence.active();
        generation = TitleAudioClient.generation();
        sequence.trigger(project, context, visit, clock(), prompt);
        sync();
    }

    // 菜单暂停时冻结音画共用的时钟。旧的纯画面工程继续沿用原有时钟。
    private long clock() {
        long now = nowMs();
        if (audio && client.isPaused()) {
            if (pausedAt < 0) pausedAt = now;
            return pausedAt - pausedMs;
        }
        if (pausedAt >= 0) {
            pausedMs += now - pausedAt;
            pausedAt = -1;
        }
        return now - pausedMs;
    }

    private long sync() {
        long now = clock();
        if (audio) {
            if (generation != TitleAudioClient.generation()) {
                clearTitle();
            } else if (pausedAt >= 0 || client.player == null) {
                TitleAudioClient.stop(sequence);
            } else {
                TitleAudioClient.update(sequence, now);
            }
        }
        return now;
    }

    @Override public final void clearTitle() {
        if (audio) TitleAudioClient.stop(sequence);
        audio = false;
        pausedAt = -1;
        pausedMs = 0;
        sequence.clear();
        super.clearTitle();
    }

    @Override
    public final void renderTitle(String title, String color, String subtitle, String subtitleColor) {
        renderParts(title, List.of(new TitleContext.Part(title, color)), subtitle, subtitleColor);
    }

    final void renderParts(String title, List<TitleContext.Part> parts, String subtitle, String subtitleColor) {
        // 只在触发时读取工程，打开草稿或应用新时长不会重置正在播放的时间轴。
        if (audio) clearTitle();
        sequence.clear();
        TitleProject project = ClientConfig.getTitleProject();
        TitleTiming timing = project == null ? null : project.timing();
        if (!start(title, subtitle, timing, clockMs(timing))) return;
        currentParts = parts;
        currentSubtitleColor = subtitleColor == null ? "#FFFFFF" : subtitleColor;
        AreashintClient.LOGGER.info("{}: 开始显示区域标题: {}", getClass().getSimpleName(), title);
    }

    protected boolean available() {
        return true;
    }

    private void draw(DrawContext context) {
        if ((!sequence.active() && currentText == null) || client.player == null || !available()) return;
        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        if (sequence.active()) {
            TitlePreviewRenderer.drawSequence(context, width, height, sequence.frames(sync()),
                    ClientConfig.getTitleSize(), ClientConfig.getSubtitleSize(), cpu, ClientConfig.titleFont(), false);
            return;
        }
        if (!sample(clockMs())) return;
        TitlePreviewRenderer.drawFrame(context, width, height, currentParts, currentSubtitle,
                currentSubtitleColor, ClientConfig.getTitleSize(), ClientConfig.getSubtitleSize(),
                cpu, lastAlpha, lastYOffset, colorTimeMs, ClientConfig.titleFont(), false);
    }
}
