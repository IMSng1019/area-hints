package areahint.titleeditor;

import java.util.Objects;

/** HUD 播放状态由各后端独立持有，渲染与客户端刻均不负责触发提示音。 */
public class TitlePlayback {
    private enum AnimationState { NONE, IN, STAY, OUT, PROJECT }

    private AnimationState animationState = AnimationState.NONE;
    private long animationStartTime;
    private TitleTiming timing;
    protected String currentText;
    protected String currentSubtitle;
    protected float lastAlpha;
    protected float lastYOffset;
    protected long colorTimeMs;

    // 旧动画沿用系统时间和逐阶段计时，工程动画只计算从触发起经过的单调时间。
    protected static long clockMs(TitleTiming timing) {
        return timing == null ? System.currentTimeMillis() : System.nanoTime() / 1_000_000L;
    }

    protected final long clockMs() {
        return clockMs(timing);
    }

    // 兼容指令与 JSON 中的换行写法，全角或不换行空格也不能单独撑起副字幕背景。
    public static String normalizeSubtitle(String subtitle) {
        if (subtitle == null) return null;
        String text = subtitle.replace("/n", "\n").replace("\\n", "\n").trim();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch)) return text;
        }
        return null;
    }

    // 先规范化副字幕，同一条播放中的标题不因换行写法不同或重复检测重置计时。
    protected final boolean start(String title, String subtitle, TitleTiming next, long nowMs) {
        if (title == null || title.isEmpty()) return false;
        String body = normalizeSubtitle(subtitle);
        if (title.equals(currentText) && Objects.equals(body, currentSubtitle)) return false;
        currentText = title;
        currentSubtitle = body;
        timing = next;
        animationState = timing == null ? AnimationState.IN : AnimationState.PROJECT;
        animationStartTime = nowMs;
        lastAlpha = lastYOffset = 0;
        return true;
    }

    public final void clearTitle() {
        currentText = currentSubtitle = null;
        timing = null;
        animationState = AnimationState.NONE;
        animationStartTime = 0;
        lastAlpha = lastYOffset = 0;
        colorTimeMs = 0;
    }

    // 即使 HUD 被隐藏也能停止播放；旧版仍在客户端刻边界重置每段的起点。
    protected final void tick(long nowMs) {
        if (animationState == AnimationState.NONE) return;
        long elapsed = nowMs - animationStartTime;
        if (timing != null) {
            if (elapsed >= timing.totalMs()) clearTitle();
        } else if (animationState == AnimationState.IN && elapsed >= TitleTiming.DEFAULT.enterMs()) {
            animationState = AnimationState.STAY;
            animationStartTime = nowMs;
        } else if (animationState == AnimationState.STAY && elapsed >= TitleTiming.DEFAULT.holdMs()) {
            animationState = AnimationState.OUT;
            animationStartTime = nowMs;
            lastAlpha = 1;
            lastYOffset = 0;
        } else if (animationState == AnimationState.OUT && elapsed >= TitleTiming.DEFAULT.exitMs()) {
            clearTitle();
        }
    }

    // 部分旧版游戏将低于 4 的透明度字节当作不透明，跳过这些帧以防首尾闪现。
    public static boolean visible(TitleTiming.Frame frame) {
        return !frame.finished && frame.alpha * 255 >= 4;
    }

    // 工程模式与预览使用同一绝对播放位置，不依赖上帧状态、帧率或检测间隔。
    protected final boolean sample(long nowMs) {
        if (animationState == AnimationState.NONE) return false;
        long elapsed = Math.max(0, nowMs - animationStartTime);
        if (timing != null) {
            TitleTiming.Frame frame = timing.at(elapsed);
            if (frame.finished) {
                clearTitle();
                return false;
            }
            lastAlpha = frame.alpha;
            lastYOffset = frame.offsetY;
            colorTimeMs = elapsed;
            return visible(frame);
        }

        // 保留未应用工程时的逐帧平滑和按系统时间循环的闪烁色。
        TitleTiming defaults = TitleTiming.DEFAULT;
        long position = animationState == AnimationState.OUT ? defaults.exitStartMs() + elapsed
                : animationState == AnimationState.STAY ? defaults.enterMs() : Math.min(elapsed, defaults.enterMs());
        TitleTiming.Frame frame = defaults.at(position);
        float factor = animationState == AnimationState.IN && elapsed < 100 ? 1f : 0.15f;
        lastAlpha = lastAlpha * (1 - factor) + frame.alpha * factor;
        lastYOffset = lastYOffset * (1 - factor) + frame.offsetY * factor;
        colorTimeMs = nowMs;
        return true;
    }
}
