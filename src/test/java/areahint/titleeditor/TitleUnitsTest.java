package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleUnits.Glyph;
import areahint.titleeditor.TitleUnits.Order;
import areahint.titleeditor.TitleUnits.Pace;
import areahint.titleeditor.TitleUnits.Plan;
import areahint.titleeditor.TitleUnits.Target;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TitleUnitsTest {
    private final TitleUnits units = new TitleUnits();

    TitleUnitsTest() { units.target = Target.CHARACTER; }

    private static List<Glyph> split(String text) {
        return TitleUnits.split(Collections.singletonList(new Part(text, "RAINBOW_CHAR")));
    }

    private Plan plan(String text) { return units.plan(split(text), null, 500); }

    private int[] batches(String text) {
        List<Glyph> glyphs = split(text);
        Plan plan = units.plan(glyphs, null, 500);
        return IntStream.range(0, glyphs.size()).map(plan::batch).toArray();
    }

    @Test void sameTemplateUsesFractionalStartsRegardlessOfLength() {
        TitleUnits original = units.copy();
        assertEquals(0, plan("").batches);
        assertEquals(0, plan("§a§l \n　").totalMs);
        Plan one = plan("河");
        assertEquals(1, one.batches);
        assertEquals(200, one.totalMs);
        assertEquals(0, one.startMs(0));
        assertEquals(.5f, one.progress(0, 100));
        assertEquals(1, one.progress(0, 200));
        assertEquals(6, plan("车站").startMs(1) / TitleTiming.TICK_MS);
        assertEquals(3, plan("旧街口").startMs(1) / TitleTiming.TICK_MS);
        assertEquals(1, plan("南港码头候船厅").startMs(1) / TitleTiming.TICK_MS);
        String longName = String.join("", Collections.nCopies(8193, "林"));
        Plan longPlan = plan(longName);
        assertEquals(8193, longPlan.batches);
        assertEquals(300.0 / 8192, longPlan.startMs(1));
        assertEquals(300, longPlan.startMs(8192));
        assertEquals(1, longPlan.progress(8192, 500));
        assertTrue(longPlan.progress(8192, 499) < 1);
        assertTrue(units.sameAs(original));
    }

    @Test void clustersKeepAccentsFlagsEmojiAndColorChangesAcrossLineBreaksTogether() {
        String[] values = {"e\u0301", "A\u030A\u0301", "ก้", "한", "漢", "Ж", "𠀀", "👩🏿‍🚀", "👩‍👩‍👧‍👧", "🇨🇳", "🇧🇷", "#️⃣", "☀️", "\u0378"};
        List<Glyph> glyphs = split(String.join("", values));
        assertArrayEquals(values, glyphs.stream().map(g -> g.text).toArray(String[]::new));
        assertEquals(values.length, units.plan(glyphs, null, 500).batches);
        List<Glyph> formatted = split("§Ce§l\u0301B\r\nC§rD§x§1§a§F§2§E§0航§a");
        assertArrayEquals(new String[]{"e\u0301", "§lB", "\n", "§lC", "D", "航"},
                formatted.stream().map(g -> g.text).toArray(String[]::new));
        assertEquals(5, units.plan(formatted, null, 500).batches);
        assertEquals("#FF5555", formatted.get(3).color);
        assertEquals("RAINBOW_CHAR", formatted.get(4).color);
        assertEquals("#1aF2E0", formatted.get(5).color);
        assertTrue(split("§f§r§a").isEmpty());
        assertEquals("森", split("\u200D森").get(0).text);
        assertEquals(2, plan("森\u200D林").batches);
    }

    @Test void spacesSeparatorsLinesWordsAndDomainLevelsAreDistinctSelectionUnits() {
        assertArrayEquals(new int[]{0, 0, 0, 1, -1, 2}, batches("甲 ·乙\n丙"));
        units.spaces = units.separators = true;
        assertArrayEquals(new int[]{0, 1, 2, 3, -1, 4}, batches("甲 ·乙\n丙"));
        units.spaces = units.separators = false;
        units.target = Target.WORD;
        assertArrayEquals(new int[]{0, 0, 0, 0, 1, 1, 1, 1, -1, 2, 2}, batches("N§aew York\n家园"));
        units.target = Target.LINE;
        List<Glyph> glyphs = split("甲乙丙\n一二三");
        assertEquals(2, units.plan(glyphs, null, 500).batches);
        Plan wrapped = units.plan(glyphs, new int[]{0, 0, 1, -1, 2, 3, 3}, 500);
        assertEquals(4, wrapped.batches);
        assertEquals(1, wrapped.batch(2));
        assertEquals(3, wrapped.batch(6));
        assertEquals(-1, wrapped.batch(3));
        assertArrayEquals(new int[]{0, -1, 1, 1}, batches("港\n·南"));
        units.target = Target.ALL;
        assertEquals(1, units.plan(glyphs, null, 500).batches);
        units.target = Target.LEVEL;
        List<Glyph> path = TitleUnits.split(Arrays.asList(new Part("A B", "#123456"), new Part("·", null),
                new Part("森林", "#123456"), new Part("·", null), new Part("溪", "RAINBOW")));
        Plan levels = units.plan(path, null, 500);
        assertArrayEquals(new int[]{0, 0, 0, 0, 1, 1, 1, 2}, IntStream.range(0, path.size()).map(levels::batch).toArray());
        assertEquals("RAINBOW", path.get(7).color);
        units.separators = true;
        assertEquals(5, units.plan(path, null, 500).batches);
        units.target = Target.OFF;
        assertEquals(0, units.plan(path, null, 500).batches);
    }

    @Test void centerTiesAndSeededOrderUseTheSelectedRangeOnly() {
        units.order = Order.OUTWARD;
        assertArrayEquals(new int[]{1, 0, 0, 1}, batches("ABCD"));
        assertNotEquals(plan("ABCD").unit(1), plan("ABCD").unit(2));
        assertArrayEquals(new int[]{2, 1, 0, 1, 2}, batches("ABCDE"));
        units.order = Order.INWARD;
        assertArrayEquals(new int[]{0, 1, 1, 0}, batches("ABCD"));
        units.center = 25;
        assertArrayEquals(new int[]{2, 3, 2, 1, 0}, batches("ABCDE"));
        units.order = Order.REVERSE;
        units.from = 25;
        units.to = 75;
        assertArrayEquals(new int[]{-1, 1, 0, -1}, batches("ABCD"));
        assertEquals(1, plan("ABCD").progress(0, 0));
        assertEquals(1, plan("A").batches);
        units.order = Order.RANDOM;
        units.seed = 777;
        String text = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        int[] shuffled = batches(text);
        assertArrayEquals(shuffled, batches(text.toLowerCase(java.util.Locale.ROOT)));
        units.seed++;
        assertFalse(Arrays.equals(shuffled, batches(text)));
        assertEquals(14, Arrays.stream(shuffled).filter(i -> i >= 0).distinct().count());
        units.from = units.to;
        assertEquals(0, plan(text).batches);
    }

    @Test void intervalCanExtendButAdaptiveOnlyCompressesAndZeroEnterCompletesImmediately() {
        units.intervalMs = 100;
        units.pace = Pace.INTERVAL;
        assertEquals(800, plan("ABCDEFG").totalMs);
        assertEquals(600, plan("ABCDEFG").startMs(6));
        units.intervalMs = (int) TitleTiming.MAX_PHASE_MS;
        assertEquals(TitleTiming.MAX_PHASE_MS, plan("ABCDEFG").totalMs);
        Plan instant = units.plan(split("AB"), null, 0);
        assertEquals(0, instant.totalMs);
        assertEquals(1, instant.progress(1, 0));
        units.pace = Pace.ADAPTIVE;
        units.intervalMs = 100;
        assertEquals(300, plan("AB").totalMs);
        assertEquals(500, plan("ABCDEFG").totalMs);
        assertEquals(50, plan("ABCDEFG").startMs(1));
        units.durationMs = 900;
        assertEquals(0, plan("ABCDE").startMs(4));
        assertEquals(.5f, plan("ABCDE").progress(4, 250));
        units.durationMs = 0;
        assertEquals(1, plan("ABC").progress(0, 0));
        assertEquals(0, plan("ABC").progress(1, 99));
        assertEquals(1, plan("ABC").progress(1, 100));
    }

    @Test void copiedAnimationAndComputedCurveStayIndependentOfTheEditorAndPlaybackOrder() {
        TitleAnimation animation = new TitleAnimation();
        assertTrue(animation.empty());
        units.curve.curve = Curve.BEZIER;
        units.curve.x1 = units.curve.x2 = 0;
        units.curve.y1 = units.curve.y2 = 1;
        animation.units = units;
        TitleAnimation copy = animation.copy();
        Plan bezier = plan("A");
        assertTrue(copy.sameAs(animation));
        units.curve.curve = Curve.HOLD;
        assertFalse(copy.sameAs(animation));
        assertEquals(Curve.BEZIER, copy.units.curve.curve);
        assertEquals(0, plan("A").progress(0, 25));
        assertEquals(.875f, bezier.progress(0, 25), .0001f);
        assertEquals(1, bezier.progress(0, 200));
        assertEquals(.875f, bezier.progress(0, 25), .0001f);
        units.target = Target.OFF;
        assertFalse(animation.empty());
    }
}
