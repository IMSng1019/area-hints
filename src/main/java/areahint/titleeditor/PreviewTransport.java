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
    // 试播区间属于编辑会话。只设入点时，出点随当前样式的实际尾端移动。
    private long inMs, outMs = -1;
    private boolean ranged, priorLoop;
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
    boolean ranged() { return ranged; }
    long start() { return inMs; }
    long end(long total) { return outMs < 0 ? total : Math.min(outMs, total); }

    private void range(long first, long last) {
        if (!ranged) priorLoop = loop;
        ranged = true;
        inMs = first;
        outMs = last;
    }

    // 反向跨过另一端时解除旧端点，允许先定出点再定入点。零长度区间不接管播放。
    boolean mark(boolean in, long at, Style style) {
        long total = style.totalMs();
        if (in ? at < 0 || at >= total : at <= 0 || at > total) return false;
        if (in) range(at, at < end(total) ? outMs : -1);
        else range(at > inMs ? inMs : 0, at);
        seek(at, total);
        return true;
    }

    boolean loopRange(long first, long last, long now, Style style) {
        long total = style.totalMs();
        if (first < 0 || first >= last || last > total) return false;
        range(first, last);
        loop = true;
        seek(first, total);
        toggle(now, total);
        return true;
    }

    void clearRange() {
        if (ranged) loop = priorLoop;
        inMs = 0;
        outMs = -1;
        ranged = false;
    }

    private void checkRange(long total) {
        if (ranged && inMs >= end(total)) clearRange();
    }

    void advance(long now, TitleTiming timing) { advance(now, timing.totalMs()); }
    void advance(long now, Style style) { advance(now, style.totalMs()); }

    private void advance(long now, long total) {
        checkRange(total);
        if (!playing) {
            positionMs = Math.min(total, positionMs);
            return;
        }
        // 慢放时保留不足一毫秒的余数，避免高帧率下累计舍入误差。
        double elapsed = Math.max(0, now - lastMs) * (double) speed + fraction;
        lastMs = now;
        positionMs += (long) elapsed;
        fraction = elapsed - (long) elapsed;
        long stop = end(total), span = stop - inMs;
        if (loop && span > 0 && positionMs >= stop) {
            // 即使慢帧跨过多个循环，也保留超出的毫秒和小数余量。声音端据轮次重新定位。
            pass += (positionMs - inMs) / span;
            positionMs = inMs + (positionMs - inMs) % span;
        } else if (positionMs >= stop) {
            positionMs = stop;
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
            checkRange(total);
            if (still || positionMs < inMs || positionMs >= end(total)) seek(inMs, total);
            if (positionMs == inMs) pass++;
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
