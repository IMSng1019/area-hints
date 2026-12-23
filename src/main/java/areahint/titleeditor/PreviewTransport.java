package areahint.titleeditor;

/** 预览独享的播放头。外部传入单调时钟，定位不会触发域名检测或声音。 */
final class PreviewTransport {
    private long positionMs, originMs;
    private boolean playing;
    private boolean still = true;

    PreviewTransport(TitleTiming timing) {
        showStill(timing);
    }

    // 初始画面停在完全可见的第一帧，第一次按播放仍从零开始。
    void showStill(TitleTiming timing) {
        seek(Math.min(timing.enterMs(), Math.max(0, timing.totalMs() - 1)), timing);
        still = true;
    }

    long position() { return positionMs; }
    boolean playing() { return playing; }

    void advance(long now, TitleTiming timing) {
        if (playing) {
            positionMs = Math.max(0, Math.min(now - originMs, timing.totalMs()));
            if (positionMs == timing.totalMs()) playing = false;
        }
    }

    void toggle(long now, TitleTiming timing) {
        if (playing) {
            advance(now, timing);
            playing = false;
        } else {
            if (still || positionMs >= timing.totalMs()) positionMs = 0;
            still = false;
            originMs = now - positionMs;
            playing = timing.totalMs() > 0;
        }
    }

    void seek(long ms, TitleTiming timing) {
        playing = false;
        still = false;
        positionMs = Math.max(0, Math.min(ms, timing.totalMs()));
    }
}
