package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.*;
import areahint.titleeditor.TitleProject.*;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static areahint.titleeditor.TitleAnimation.Property.*;
import static org.junit.jupiter.api.Assertions.*;

class TitleTimelineTest {
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final Layer main = style.layers.get(0), sub = style.layers.get(1);
    private final Clip title = main.clips.get(0), caption = sub.clips.get(0);
    private final TitleContext context = TitleContext.create("A", "主世界", "#FFCC22", "simple",
            new TitleContext.Node("北门", 4, "旧码头", null, "#CCCCCC", "往来皆是客", null), name -> null);

    private static List<Float> values(List<Frame> frames) {
        List<Float> values = new ArrayList<>();
        for (Frame frame : frames) {
            for (TitleSequence.Row row : frame.rows) {
                for (Pose pose : row.poses) {
                    values.addAll(List.of((float) row.index, pose.x, pose.y, pose.scale, pose.rotation, pose.alpha));
                }
            }
        }
        return values;
    }

    private Key point(Property channel, long ms, float value, Anchor anchor) {
        Key key = new Key(ms, value);
        key.bind(style.timing, anchor);
        title.animation.put(channel, key);
        return key;
    }

    @Test void phaseKeysFollowHoldAndKeepBothSidesOfACollapsedInterval() {
        point(APERTURE, 0, 0, Anchor.START);
        point(APERTURE, 500, 100, Anchor.ENTER);
        point(APERTURE, 3500, 80, Anchor.EXIT);
        point(APERTURE, 3800, 0, Anchor.END);
        Key offset = point(X, 3450, 0, Anchor.EXIT);
        point(X, 3800, 70, Anchor.END);
        Key middle = point(Y, 1900, 10, Anchor.RATIO);
        TitleAnimation animation = title.animation;
        for (long hold : new long[]{5000, 50, 0, 3000}) {
            style.timing = new TitleTiming(500, hold, 300);
            long exit = 500 + hold;
            assertEquals(exit - 50, offset.source(style.timing));
            assertEquals((exit + 300) / 2, middle.source(style.timing));
            assertEquals(50, animation.value(APERTURE, 250, style.timing));
            assertEquals(hold == 0 ? 80 : 100, animation.value(APERTURE, 500, style.timing));
            assertEquals(80, animation.value(APERTURE, exit, style.timing));
            assertEquals(40, animation.value(APERTURE, exit + 150, style.timing));
            assertEquals(0, animation.value(APERTURE, exit + 300, style.timing));
            Pose pose = TitleSequence.preview(style, context, exit + 150).get(0).rows.get(0).poses.get(0);
            assertEquals(.3f, pose.inset, 1e-6f);
            assertEquals(40, pose.x, 1e-5f);
            assertEquals(4, animation.keys(APERTURE).size());
            assertTrue(project.sameAs(TitleProject.read(project.toJson())));
        }
    }

    @Test void legacyPointsStayFixedWhenBoundKeysCrossThemAndShareTheirOriginalTime() {
        Key fixed = new Key(3500, 100);
        title.animation.put(X, fixed);
        assertEquals(3, project.toJson().get("version").getAsInt());
        TitleProject legacy = TitleProject.read(project.toJson());
        assertEquals(Anchor.FIXED, legacy.styles.get(0).layers.get(0).clips.get(0).animation.keys(X).get(0).anchor);
        Key exit = point(X, 3500, 0, Anchor.EXIT);
        assertEquals(2, title.animation.keys(X).size());
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(5500, exit.source(style.timing));
        assertEquals(3500, fixed.source(style.timing));
        assertEquals(50, title.animation.value(X, 4500, style.timing));
        style.timing = new TitleTiming(500, 1000, 300);
        assertEquals(1500, exit.source(style.timing));
        assertEquals(25, title.animation.value(X, 2000, style.timing));
        TitleProject reopened = TitleProject.read(project.toJson());
        assertNotNull(reopened);
        assertTrue(project.sameAs(reopened));
    }

    @Test void trimmedAndStretchedBindingsFollowTheirOwnSourceAndPreserveBothSplitSides() {
        style.startMs = 200;
        point(X, 500, 0, Anchor.ENTER);
        point(X, 3500, 100, Anchor.EXIT);
        title.stretch(style, 200, 7800);
        title.trim(style, 700, 7500);
        Clip right = TitleTimeline.split(style, main, title, 4200);
        assertNotNull(right);
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(7200, right.absolute(style, right.animation.keys(X).get(1).source(right.playTiming(style))));
        assertEquals(50, right.animation.value(X, right.source(style, 4200), right.playTiming(style)));
        assertEquals(50, title.animation.value(X, title.source(style, 4200), title.playTiming(style)));
        title.inherit();
        assertEquals(5500, title.animation.keys(X).get(1).source(title.playTiming(style)));
        assertTrue(project.sameAs(TitleProject.read(project.toJson())));
    }

    @Test void onlyProjectsUsingBoundKeysRequireVersionEightIncludingLibrariesAndVolumeCurves() {
        point(X, 3500, 2, Anchor.EXIT);
        project.components.add(List.of(main.copy()));
        project.animations.add(title.animation.copy());
        title.animation.keys(X).clear();
        for (int i = 0; i < 2; i++) {
            assertEquals(8, project.toJson().get("version").getAsInt());
            assertTrue(project.sameAs(TitleProject.read(project.toJson())));
            if (i == 0) project.components.clear();
            else project.animations.clear();
        }
        assertEquals(1, project.toJson().get("version").getAsInt());
        TitleAudio.Track track = new TitleAudio.Track();
        TitleAudio.Clip wind = new TitleAudio.Clip("wind.wav", 1000);
        style.audio.add(track);
        track.clips.add(wind);
        Key gain = new Key(500, 1);
        gain.bind(wind.time.timing, Anchor.RATIO);
        wind.time.animation.put(OPACITY, new Key(0, 0));
        wind.time.animation.put(OPACITY, gain);
        wind.time.timing(new TitleTiming(0, 2000, 0));
        assertEquals(.5f, wind.gain(style, 500));
        JsonObject data = project.toJson();
        assertEquals(8, data.get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(data)));
        data.addProperty("version", 7);
        assertNull(TitleProject.read(data));
        data.addProperty("version", 8);
        JsonObject bound = data.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("audio")
                .get(0).getAsJsonObject().getAsJsonArray("clips").get(0).getAsJsonObject().getAsJsonObject("animation")
                .getAsJsonArray("OPACITY").get(1).getAsJsonObject();
        bound.addProperty("ratio", 2);
        assertNull(TitleProject.read(data));
        bound.addProperty("ratio", .5);
        bound.addProperty("anchor", "FUTURE");
        assertNull(TitleProject.read(data));
        gain.bind(wind.time.timing, Anchor.FIXED);
        assertEquals(5, project.toJson().get("version").getAsInt());
    }

    @Test void changingOnlyHoldPreservesClockAnchorsAndEveryPreviewSampleMatchesForwardHud() {
        // 两个短片段替身验证入场和退场同步点，不实际播放或重复触发声音。
        Clip atZero = new Clip();
        atZero.anchor = Anchor.FIXED;
        atZero.timing(new TitleTiming(0, 100, 0));
        sub.clips.add(atZero);
        caption.anchor = Anchor.EXIT;
        caption.timing(new TitleTiming(0, 0, 300));
        assertEquals(70 * 50, caption.start(style));
        assertEquals(76 * 50, style.totalMs());

        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(0, atZero.start(style));
        assertEquals(110 * 50, caption.start(style));
        assertEquals(116 * 50, style.totalMs());
        assertEquals(116 * 50, title.end(style));
        assertEquals(116 * 50, caption.end(style));
        for (int tick : new int[]{70, 110}) {
            Frame frame = TitleSequence.preview(style, context, tick * 50L).get(0);
            assertEquals(1, frame.rows.get(0).poses.get(0).alpha);
            assertEquals(0, frame.rows.get(0).poses.get(0).y);
            assertEquals(tick == 110 ? 1 : 0, frame.rows.get(1).poses.size());
        }
        Pose exiting = TitleSequence.preview(style, context, 113 * 50).get(0).rows.get(0).poses.get(0);
        assertEquals(.875f, exiting.alpha);
        assertEquals(-1.875f, exiting.y);
        assertTrue(TitleSequence.preview(style, context, 116 * 50).isEmpty());

        title.animation.put(X, new Key(0, -123));
        title.animation.put(X, new Key(5544, 60));
        title.animation.keys(X).get(0).curve = Curve.BEZIER;
        title.animation.put(ROTATION, new Key(250, 20));
        title.animation.put(ROTATION, new Key(5000, -40));
        title.animation.effects.add(new Effect(Kind.PULSE));
        title.animation.effects.add(new Effect(Kind.SHAKE));
        main.opacity = .65f;
        TitleProject saved = TitleProject.read(JsonParser.parseString(project.toJson().toString()));
        assertNotNull(saved);
        TitleSequence hud = new TitleSequence();
        hud.trigger(saved, context, Visit.FIRST, 27003);
        List<List<Float>> forward = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (int ms = 0; ms <= 5800; ms++) {
            times.add(ms);
            forward.add(values(hud.frames(27003 + ms)));
        }
        assertFalse(hud.active());
        Collections.shuffle(times, new Random(116));
        PreviewTransport transport = new PreviewTransport(style);
        for (int ms : times) {
            transport.seek(ms, style);
            List<Frame> preview = TitleSequence.preview(style, context, transport.position());
            assertEquals(forward.get(ms), values(preview), "定位毫秒 " + ms);
        }
    }

    @Test void anchorsUseBaseDurationEvenWhenAnIndependentClipExtendsPlayback() {
        style.startMs = 120;
        title.bind(style, Anchor.RATIO);
        title.move(style, 2020);
        caption.anchor = Anchor.END;
        caption.timing(new TitleTiming(10, 12, 19));
        assertEquals(.5, title.ratio);
        assertEquals(3920, caption.start(style));
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(3020, title.start(style));
        assertEquals(5920, caption.start(style));
        assertEquals(8820, style.totalMs());
        title.bind(style, Anchor.ENTER);
        assertEquals(3020, title.start(style));
        title.offsetMs = 0;
        title.timing(new TitleTiming(15, 22, 0));
        assertEquals(620, title.start(style));
        assertEquals(5961, style.totalMs());
        assertTrue(values(TitleSequence.preview(style, context, 619)).isEmpty());
        assertFalse(values(TitleSequence.preview(style, context, 620)).isEmpty());
        TitleSequence queue = new TitleSequence();
        project.mode = Mode.QUEUE;
        queue.trigger(project, context, Visit.FIRST, 0);
        queue.trigger(project, context, Visit.RETURN, 100);
        assertEquals(5960, queue.frames(5960).get(0).elapsed);
        assertEquals(0, queue.frames(5961).get(0).elapsed);
        sub.hidden = true;
        assertEquals(5920, style.totalMs());
        sub.hidden = false;
        main.solo = true;
        assertEquals(5920, style.totalMs());
        assertEquals(1, TitleSequence.preview(style, context, 622).get(0).rows.size());
    }

    @Test void splitRollTrimAndStretchRetainKeyframesAndDoNotRestartAnimation() {
        title.animation.put(Y, new Key(0, 20));
        title.animation.put(Y, new Key(3100, -20));
        title.animation.keys(Y).get(0).curve = Curve.ELASTIC;
        title.animation.effects.add(new Effect(Kind.SHAKE));
        title.stretch(style, 310, 6742);
        Clip source = title.copy();
        assertEquals(6432, title.length(style));
        long keyTime = title.absolute(style, 3100);
        assertEquals(3100, title.source(style, keyTime));
        Clip right = TitleTimeline.split(style, main, title, 2181);
        assertNotNull(right);
        assertEquals(title.end(style), right.start(style));
        assertEquals(source.end(style), right.end(style));
        TitleTimeline.roll(style, title, right, 4041);
        assertEquals(4041, title.end(style));
        assertEquals(4041, right.start(style));
        assertEquals(keyTime, right.absolute(style, 3100));
        for (long ms = source.start(style); ms < source.end(style); ms++) {
            Clip active = ms < 4041 ? title : right;
            assertEquals(source.source(style, ms), active.source(style, ms));
        }
        title.trim(style, 450, 2301);
        assertEquals(1851, title.length(style));
        assertEquals(source.source(style, 450), title.source(style, 450));
        right.animation.keys(Y).get(1).value = 84;
        assertEquals(-20, title.animation.keys(Y).get(1).value);
        title.trim(style, 10, 9000);
        assertEquals(310, title.start(style));
        assertEquals(6742, title.end(style));
        title.inherit();
        assertEquals(style.timing.totalMs(), title.length(style));
        assertEquals(0, title.source(style, 310));
        assertNull(TitleTimeline.split(style, main, title, 310));
    }

    @Test void rippleProtectsLockedTracksAndOnlyMovesLaterMaterial() {
        Clip late = new Clip();
        late.move(style, 5400);
        main.clips.add(late);
        caption.move(style, 5100);
        sub.locked = true;
        assertNull(TitleTimeline.split(style, sub, caption, 5200));
        title.trim(style, 0, 3000);
        TitleTimeline.ripple(style, title, 3800, -800);
        assertEquals(4600, late.start(style));
        assertEquals(5100, caption.start(style));
        assertEquals(0, title.start(style));
        sub.locked = false;
        TitleTimeline.ripple(style, title, 4500, -6000);
        assertEquals(0, late.start(style));
        assertEquals(500, caption.start(style));
    }

    @Test void replacingDuringASubtitleTailOrCrossingHiddenStylesNeverRevivesAnExpiredFrame() {
        TitleContext noSubtitle = TitleContext.create("A", "主世界", null, "simple",
                new TitleContext.Node("石桥", 1, null, null, null, null, null), name -> null);
        TitleSequence hud = new TitleSequence();
        project.mode = Mode.TEXT;
        caption.move(style, 1000);
        hud.trigger(project, context, Visit.FIRST, 0);
        hud.trigger(project, noSubtitle, Visit.RETURN, 4100);
        Frame replaced = hud.frames(4600).get(0);
        assertEquals(500, replaced.elapsed);
        assertEquals("石桥", replaced.rows.get(0).parts.get(0).text);
        assertEquals(1, replaced.rows.get(0).poses.get(0).alpha);

        project.mode = Mode.CROSSFADE;
        project.overlapMs = 200;
        hud.trigger(project, context, Visit.RETURN, 5000);
        main.hidden = true;
        hud.trigger(project, noSubtitle, Visit.RETURN, 5500);
        hud.trigger(project, noSubtitle, Visit.RETURN, 5600);
        assertEquals(.5f, hud.frames(5600).get(0).rows.get(0).poses.get(0).alpha);
        assertTrue(hud.frames(5700).isEmpty());
    }

    @Test void compressionKeepsBothSourceCutsAndRatioSplitStaysJoinedWhenHoldChanges() {
        title.bind(style, Anchor.RATIO);
        title.move(style, 1900);
        title.trim(style, 2345, 5017);
        title.stretch(style, 2345, 2346);
        assertEquals(445, title.source(style, 2345));
        assertEquals(3117, title.source(style, 2346));
        title.stretch(style, 2345, 5017);
        Clip right = TitleTimeline.split(style, main, title, 3511);
        assertNotNull(right);
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(3345, title.start(style));
        assertEquals(4511, right.start(style));
        assertEquals(title.end(style), right.start(style));
        assertEquals(445, title.source(style, 3345));
        assertEquals(3117, right.source(style, right.end(style)));
    }

    @Test void extremeStartSplitRollAndRepeatedStretchStayWithinWritableProjectRange() {
        long max = TitleTimeline.MAX_MS, end = TitleTimeline.MAX_END_MS;
        style.startMs = max;
        caption.anchor = Anchor.EXIT;
        assertEquals(max + 3500, caption.start(style));
        title.anchor = Anchor.FIXED;
        title.move(style, max);
        title.stretch(style, max, Long.MAX_VALUE);
        assertEquals(end, title.end(style));
        Clip right = TitleTimeline.split(style, main, title, max + 1);
        assertNotNull(right);
        assertEquals(max + 1, right.start(style));
        TitleTimeline.roll(style, title, right, end);
        assertEquals(end - 1, title.end(style));
        assertEquals(1, right.length(style));
        assertEquals(end, right.end(style));
        style.markers.add(end);
        Random random = new Random(2401);
        for (int i = 0; i < 250; i++) {
            long from = random.nextInt((int) end);
            long to = random.nextInt((int) end);
            switch (i % 3) {
                case 0 -> right.trim(style, from, to);
                case 1 -> right.stretch(style, from, to);
                case 2 -> right.move(style, to);
            }
            assertTrue(right.length(style) >= 1 && right.length(style) <= max);
            assertTrue(right.start(style) >= 0 && right.end(style) <= end);
            assertTrue(right.source(style, right.start(style)) >= 0);
            assertTrue(right.source(style, right.end(style) - 1) < right.timing(style).totalMs());
            TitleProject saved = TitleProject.read(JsonParser.parseString(project.toJson().toString()));
            assertNotNull(saved);
            assertTrue(project.sameAs(saved));
        }
    }

    @Test void interpolationUsesOutgoingCurveWithExactEndpointsAndSortedReplacement() {
        TitleAnimation a = title.animation;
        assertEquals(1, a.value(SCALE, 17));
        assertEquals(1, a.value(OPACITY, 17));
        assertEquals(0, a.value(ROTATION, 17));
        Key left = new Key(100, 0);
        a.put(X, new Key(1100, 1));
        a.put(X, left);
        a.put(X, new Key(1100, 100));
        assertEquals(2, a.keys(X).size());
        assertEquals(25, a.value(X, 350));
        left.curve = Curve.EASE;
        assertEquals(15.625f, a.value(X, 350));
        left.curve = Curve.HOLD;
        assertEquals(0, a.value(X, 1099));
        assertEquals(100, a.value(X, 1100));
        left.curve = Curve.BEZIER;
        left.x1 = left.x2 = 0;
        left.y1 = left.y2 = 1;
        assertEquals(87.5f, a.value(X, 225), 1e-4f);
        left.curve = Curve.ELASTIC;
        assertTrue(a.value(X, 250) > 100);
        assertEquals(0, a.value(X, 0));
        assertEquals(100, a.value(X, 1200));
        assertThrows(IllegalArgumentException.class, () -> a.put(X, new Key(-1, 0)));
        assertThrows(IllegalArgumentException.class, () -> a.put(OPACITY, new Key(0, Float.NaN)));
    }

    @Test void reversibleEffectsAndNestedLibrariesSurviveCopyAndVersionedPersistence() {
        assertEquals(1, project.toJson().get("version").getAsInt());
        sub.decoration = true;
        assertEquals(2, project.toJson().get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(project.toJson())));
        main.group = 8;
        main.stretch = 1.5f;
        sub.locked = true;
        sub.floating = true;
        style.markers.add(174L);
        title.animation.effects.add(new Effect(Kind.SLIDE));
        title.animation.effects.add(new Effect(Kind.SPIN));
        List<Float> order = values(TitleSequence.preview(style, context, 125));
        Collections.reverse(title.animation.effects);
        assertNotEquals(order, values(TitleSequence.preview(style, context, 125)));
        title.animation.effects.get(0).enabled = false;
        title.animation.put(X, new Key(456, -1.5f));
        title.bind(style, Anchor.RATIO);
        title.move(style, 159);
        TitleTimeline.split(style, main, title, 2127);
        project.components.add(List.of(main.copy(), sub.copy()));
        project.animations.add(title.animation.copy());
        JsonObject raw = project.toJson();
        assertEquals(3, raw.get("version").getAsInt());
        TitleProject read = TitleProject.read(JsonParser.parseString(raw.toString()));
        assertNotNull(read);
        assertTrue(project.sameAs(read));
        assertEquals(raw, read.toJson());
        TitleProject copy = read.copy();
        assertTrue(read.sameAs(copy));
        copy.components.get(0).get(0).clips.get(0).animation.keys(X).get(0).value = 42;
        assertFalse(read.sameAs(copy));
        copy.animations.get(0).effects.clear();
        assertTrue(project.sameAs(read));
        assertEquals(2, read.animations.get(0).effects.size());
        read.legacyLayout = true;
        assertEquals(1, read.effectiveStyle(0).layers.get(0).clips.size());
        read.legacyLayout = false;
        assertEquals(2, read.effectiveStyle(0).layers.get(0).clips.size());
    }

    @Test void rejectsInvalidTimelineRatherThanSilentlyDiscardingUnrecognizedData() {
        title.animation.put(OPACITY, new Key(10, .6f));
        JsonObject raw = project.toJson();
        JsonObject clip = raw.getAsJsonArray("styles").get(0).getAsJsonObject()
                .getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonArray("clips").get(0).getAsJsonObject();
        clip.addProperty("headMs", 300);
        assertNull(TitleProject.read(raw));
        clip.addProperty("headMs", 0);
        JsonObject key = clip.getAsJsonObject("animation").getAsJsonArray("OPACITY").get(0).getAsJsonObject();
        key.addProperty("x1", -1);
        assertNull(TitleProject.read(raw));
        key.addProperty("x1", 1);
        key.addProperty("curve", "FUTURE");
        assertNull(TitleProject.read(raw));
        key.addProperty("curve", "LINEAR");
        assertNotNull(TitleProject.read(raw));
        raw.addProperty("version", 4);
        assertNull(TitleProject.read(raw));
    }

    @Test void slowLoopAndScrubbingUseStyleTailAndKeepFractionalMilliseconds() {
        caption.move(style, 400);
        PreviewTransport head = new PreviewTransport(style);
        head.speed = .25f;
        head.loop = true;
        head.toggle(1000, style);
        for (int ms = 1001; ms <= 1012; ms++) head.advance(ms, style);
        assertEquals(3, head.position());
        head.advance(1000 + 4200 * 4 + 21, style);
        assertEquals(5, head.position());
        assertTrue(head.playing());
        head.seek(4200, style);
        assertEquals(4200, head.position());
        assertFalse(head.playing());
        head.toggle(30000, style);
        assertEquals(0, head.position());
        style.timing = new TitleTiming(0, 0, 0);
        head.advance(30001, style);
        assertFalse(head.playing());
    }
}
