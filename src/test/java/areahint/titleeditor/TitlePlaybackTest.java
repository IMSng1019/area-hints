package areahint.titleeditor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TitlePlaybackTest {
    private static final long START = 21_350;
    private final TitlePlayback hud = new TitlePlayback();

    @Test void subtitleUsesOnlyItsOwnVisibleContent() {
        assertNull(TitlePlayback.normalizeSubtitle(null));
        assertNull(TitlePlayback.normalizeSubtitle(" \t\u3000/n\\n\u00a0"));
        assertEquals("南岸\n客渡\n停航", TitlePlayback.normalizeSubtitle(" 南岸/n客渡\\n停航 "));
    }

    @Test void appliedProjectMatchesSeekingDespiteSkippedTicksAndRepeatedFrames() {
        TitleTiming timing = new TitleTiming(500, 5000, 300);
        assertTrue(hud.start("桥", "流水", timing, START));
        assertFalse(hud.sample(START));
        hud.tick(START + 711);
        for (int tick : new int[]{70, 110, 113, 113, 115}) {
            long elapsed = 50L * tick;
            assertTrue(hud.sample(START + elapsed));
            TitleTiming.Frame preview = timing.at(elapsed);
            assertEquals(preview.alpha, hud.lastAlpha);
            assertEquals(preview.offsetY, hud.lastYOffset);
            assertEquals(elapsed, hud.colorTimeMs);
        }
        assertFalse(hud.sample(START + 116 * 50));
        assertNull(hud.currentText);
        assertNull(hud.currentSubtitle);
    }

    @Test void duplicateDetectionKeepsPreviousTimingAndNewContentReplacesIt() {
        assertTrue(hud.start("甲", "原文/n换行", TitleTiming.DEFAULT, START));
        TitleTiming next = new TitleTiming(0, 125, 0);
        assertFalse(hud.start("甲", "原文\\n换行", next, START + 1));
        assertTrue(hud.sample(START + 250));
        assertEquals(0.875f, hud.lastAlpha);
        assertEquals(250, hud.colorTimeMs);

        assertTrue(hud.start("甲", null, next, START + 300));
        assertTrue(hud.sample(START + 300));
        assertEquals(1f, hud.lastAlpha);
        assertNull(hud.currentSubtitle);
        // 玩家隐藏 HUD 时，客户端刻也必须按时清理。
        hud.tick(START + 425);
        assertNull(hud.currentText);
        assertFalse(hud.sample(START + 426));
    }

    @Test void invisibleFramesAndBackendSwitchDoNotLeaveText() {
        assertTrue(hud.start("甲", null, new TitleTiming(0, 0, 0), START));
        assertFalse(hud.sample(START));
        assertNull(hud.currentText);
        assertTrue(hud.start("乙", "副字幕", TitleTiming.DEFAULT, START + 1));
        assertFalse(hud.sample(START + 2));
        assertTrue(hud.sample(START + 251));
        hud.clearTitle();
        assertFalse(hud.sample(START + 300));
        assertNull(hud.currentText);
        assertNull(hud.currentSubtitle);
    }

    @Test void noProjectRetainsLegacyTickBoundariesAndSmoothing() {
        assertTrue(hud.start("甲", null, null, START));
        assertTrue(hud.sample(START + 50));
        float first = 1 - 0.9f * 0.9f * 0.9f;
        assertEquals(first, hud.lastAlpha, 1e-6f);
        assertTrue(hud.sample(START + 250));
        assertEquals(first * 0.85f + 0.875f * 0.15f, hud.lastAlpha, 1e-6f);
        assertEquals(START + 250, hud.colorTimeMs);
        // 两次客户端刻均比预定时刻晚 30 ms，退场起点随之推迟。
        hud.tick(START + 530);
        hud.tick(START + 3560);
        assertTrue(hud.sample(START + 3710));
        assertEquals(0.85f + 0.875f * 0.15f, hud.lastAlpha, 1e-6f);
        assertEquals(-15f * 0.125f * 0.15f, hud.lastYOffset, 1e-6f);
        hud.tick(START + 3800);
        assertTrue(hud.sample(START + 3800));
        hud.tick(START + 3860);
        assertFalse(hud.sample(START + 3860));
    }
}
