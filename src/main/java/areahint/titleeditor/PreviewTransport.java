package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Style;

/** 预览独享的播放头。外部传入单调时钟，定位不会触发域名检测或声音。 */
final class PreviewTransport {
    private long positionMs, lastMs;
    private long pass;
    long pass() { return pass; }
    private double fraction;
    private boolean playing;
    private boolean still = true;
    boolean loop;
    float speed = 1;

    PreviewTransport(TitleTiming timing) {
        showStill(timing);
    }

    PreviewTransport(Style style) { showStill(style); }

    void showStill(Style style) {
        long total = style.totalMs();
        seek(Math.min(style.startMs + style.timing.enterMs(), Math.max(0, total - 1)), total);
        still = true;
    }

    // 初始画面停在完全可见的第一帧，第一次按播放仍从零开始。
    void showStill(TitleTiming timing) {
        seek(Math.min(timing.enterMs(), Math.max(0, timing.totalMs() - 1)), timing);
        still = true;
    }

    long position() { return positionMs; }
    boolean playing() { return playing; }

    void advance(long now, TitleTiming timing) { advance(now, timing.totalMs()); }
    void advance(long now, Style style) { advance(now, style.totalMs()); }

    private void advance(long now, long total) {
        if (!playing) {
            positionMs = Math.min(total, positionMs);
            return;
        }
        // 慢放时保留不足一毫秒的余数，避免高帧率下累计舍入误差。
        double elapsed = Math.max(0, now - lastMs) * (double) speed + fraction;
        lastMs = now;
        positionMs += (long) elapsed;
        fraction = elapsed - (long) elapsed;
        if (loop && total > 0) {
            if (positionMs >= total) pass++;
            positionMs %= total;
        }
        else if (positionMs >= total) {
            positionMs = total;
            playing = false;
        }
    }

    void toggle(long now, TitleTiming timing) { toggle(now, timing.totalMs()); }
    void toggle(long now, Style style) { toggle(now, style.totalMs()); }

    private void toggle(long now, long total) {
        if (playing) {
            advance(now, total);
            playing = false;
        } else {
            if (still || positionMs >= total) seek(0, total);
            if (positionMs == 0) pass++;
            still = false;
            lastMs = now;
            playing = total > 0;
        }
    }

    void seek(long ms, TitleTiming timing) { seek(ms, timing.totalMs()); }
    void seek(long ms, Style style) { seek(ms, style.totalMs()); }

    private void seek(long ms, long total) {
        playing = false;
        still = false;
        fraction = 0;
        positionMs = Math.max(0, Math.min(ms, total));
    }
}
