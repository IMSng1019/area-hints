package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleProject.Visit;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TitleFollowTest {
    @TempDir Path root;
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final Layer sub = style.layers.get(1), line = new Layer(Source.TEXT);
    private final Clip caption = sub.clips.get(0), decoration = line.clips.get(0);
    private final TitleAudio.Clip bell = new TitleAudio.Clip("test:bell", 240);
    private final TitleAudio.Clip other = new TitleAudio.Clip("test:other", 200);
    private final List<String> calls = new ArrayList<>();
    private final TitleContext full = sample("天涯海角"), empty = sample(null);

    TitleFollowTest() {
        line.text = "——";
        style.layers.add(line);
        decoration.follow(style, sub);
        TitleAudio.Track track = new TitleAudio.Track();
        track.clips.add(bell);
        track.clips.add(other);
        style.audio.add(track);
        bell.time.follow(style, sub);
    }

    private static TitleContext sample(String sub) {
        return TitleContext.create("world", "主世界", null, "simple",
                new TitleContext.Node("港口", 1, null, null, null, sub, null), name -> null);
    }

    private TitleSound sound() {
        return new TitleSound(root, (ns, path) -> null, (id, gain, pitch) -> {
            calls.add(id);
            return () -> calls.add("stop " + id);
        });
    }

    private void check(TitleContext context, boolean visible) {
        TitleSequence sequence = new TitleSequence();
        TitleSound sound = sound();
        calls.clear();
        sequence.trigger(project, context, Visit.FIRST, 0);
        for (long ms : new long[]{0, 1, 20, 80, 120}) {
            var hud = sequence.frames(ms).get(0);
            var preview = TitleSequence.preview(style, context, ms).get(0);
            for (var frame : List.of(hud, preview)) {
                assertTrue(frame.rows.stream().anyMatch(row -> row.layer.source == Source.TITLE));
                assertEquals(visible, frame.rows.stream().anyMatch(row -> row.layer.source == Source.TEXT && !row.poses.isEmpty()));
            }
            sound.update(sequence, ms, 1);
        }
        assertEquals(visible ? List.of("test:bell", "test:other") : List.of("test:other"), calls);
        sound.stopHud();
        assertEquals(visible ? 4 : 2, calls.size());
    }

    @Test void rippleMovesTheCaptionItsLinkedDecorationAndSoundByExactlyOneDeltaInEitherTrackOrder() {
        caption.move(style, 1500);
        decoration.move(style, 1700);
        bell.time.move(style, 1800);
        TitleTimeline.ripple(style, null, 1200, -250);
        assertEquals(1250, caption.start(style));
        assertEquals(1450, decoration.start(style));
        assertEquals(1550, bell.time.start(style));
        Collections.swap(style.layers, 1, 2);
        TitleTimeline.ripple(style, null, 1200, 250);
        assertEquals(1500, caption.start(style));
        assertEquals(1700, decoration.start(style));
        assertEquals(1800, bell.time.start(style));
        assertEquals(200, decoration.offsetMs);
        assertEquals(300, bell.time.offsetMs);
    }

    @Test void contentAndVisibilityGateBothMediaButTheFirstTransparentFrameStillFiresOnce() {
        check(full, true);
        check(empty, false);
        sub.hidden = true;
        check(full, false);
        sub.hidden = false;
        style.layers.get(0).solo = true;
        line.solo = true;
        check(full, false);
        sub.solo = true;
        check(full, true);
        style.layers.remove(sub);
        Layer neighbor = new Layer(Source.SUBTITLE);
        neighbor.solo = true;
        style.layers.add(1, neighbor);
        check(full, false);
        TitleProject restored = TitleProject.read(project.toJson());
        Clip missing = restored.styles.get(0).audio.get(0).clips.get(0).time;
        assertTrue(missing.linked);
        assertNull(missing.target);
        bell.time.follow(style, neighbor);
        decoration.follow(style, neighbor);
        check(full, true);
    }

    @Test void resolvedTimingFollowsMovedTrimmedSplitAndRetimedClips() {
        caption.move(style, 400);
        bell.time.anchor = Anchor.EXIT;
        bell.time.offsetMs = -25;
        decoration.anchor = Anchor.ENTER;
        assertEquals(3875, bell.time.start(style));
        assertEquals(900, decoration.start(style));
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(5875, bell.time.start(style));
        caption.stretch(style, 400, 12000);
        assertEquals(11375, bell.time.start(style));
        assertEquals(1400, decoration.start(style));
        caption.trim(style, 1500, 11000);
        assertEquals(1500, decoration.start(style));
        assertEquals(10975, bell.time.start(style));
        Clip right = TitleTimeline.split(style, sub, caption, 4200);
        assertNotNull(right);
        right.move(style, 4500);
        assertEquals(11275, bell.time.start(style));
        bell.time.anchor = Anchor.END;
        bell.time.offsetMs = 50;
        assertEquals(11350, bell.time.start(style));
        TitleAudio.Clip sample = bell.playback(style);
        assertFalse(sample.time.linked);
        assertEquals(11350, sample.time.start(new Style()));
        assertSame(sample, bell.playback(style));
        right.move(style, 4600);
        assertEquals(11450, bell.playback(style).time.start(new Style()));
    }

    @Test void characterPaceMovesExitCueWithoutRepeatedPlaybackOrExtendingAnEmptyQueueItem() {
        TitleUnits units = caption.animation.units;
        units.target = TitleUnits.Target.CHARACTER;
        units.pace = TitleUnits.Pace.INTERVAL;
        units.durationMs = 200;
        units.intervalMs = 400;
        bell.time.anchor = Anchor.EXIT;
        bell.time.offsetMs = 50;
        decoration.anchor = Anchor.EXIT;
        decoration.timing(new TitleTiming(0, 100, 0));
        TitleSequence sequence = new TitleSequence();
        TitleSound sound = sound();
        project.mode = TitleProject.Mode.QUEUE;
        sequence.trigger(project, empty, Visit.FIRST, 0);
        sequence.trigger(project, full, Visit.RETURN, 100);
        sound.update(sequence, 0, 1);
        sound.update(sequence, 3800, 1);
        assertEquals(0, sequence.frames(3800).get(0).elapsed);
        // 四字逐字入场共 1400 ms，退场从 4400 ms 开始，声音再延后 50 ms。
        assertEquals(3, sequence.frames(8200).get(0).rows.size());
        assertFalse(sequence.frames(8200).get(0).rows.get(2).poses.isEmpty());
        sound.update(sequence, 8249, 1);
        assertFalse(calls.contains("test:bell"));
        sound.update(sequence, 8250, 1);
        sound.update(sequence, 8251, 1);
        assertEquals(1, Collections.frequency(calls, "test:bell"));
        assertEquals(2, Collections.frequency(calls, "test:other"));
        sound.clear();
    }

    @Test void fiveModesRebindMissingContentAndRespectMute() {
        for (TitleProject.Mode mode : TitleProject.Mode.values()) {
            project.mode = mode;
            calls.clear();
            TitleSound sound = sound();
            TitleSequence sequence = new TitleSequence();
            sequence.trigger(project, full, Visit.FIRST, 0);
            sound.update(sequence, 0, 1);
            sequence.trigger(project, empty, Visit.RETURN, 40);
            sound.update(sequence, 40, 1);
            sound.update(sequence, 3800, 1);
            sound.clear();
            assertEquals(1, Collections.frequency(calls, "test:bell"), mode.name());
            assertEquals(1, Collections.frequency(calls, "stop test:bell"), mode.name());
            assertEquals(mode == TitleProject.Mode.TEXT ? 1 : 2, Collections.frequency(calls, "test:other"), mode.name());
        }
        calls.clear();
        style.audio.get(0).muted = true;
        TitleSequence sequence = new TitleSequence();
        sequence.trigger(project, full, Visit.FIRST, 0);
        sound().update(sequence, 0, 1);
        assertTrue(calls.isEmpty());
    }

    @Test void reorderCopyArchiveAndEditingKeepSeparateReferencesAndRejectCycles() throws Exception {
        Collections.swap(style.layers, 0, 1);
        project.components.add(TitleFormat.copies(style.layers));
        Style copy = style.copy();
        assertSame(copy.layers.get(0), copy.audio.get(0).clips.get(0).time.target);
        assertSame(copy.layers.get(0), copy.layers.get(2).clips.get(0).target);
        assertNotSame(sub, copy.layers.get(0));
        copy.layers.get(0).clips.get(0).move(copy, 200);
        assertEquals(200, copy.audio.get(0).clips.get(0).time.start(copy));
        assertEquals(0, bell.time.start(style));
        assertThrows(IllegalArgumentException.class, () -> caption.follow(style, line));
        assertFalse(TitleFormat.accepts(style.layers, sub, line));
        TitleProject snapshot = project.copy();
        assertTrue(project.sameAs(snapshot));
        snapshot.styles.get(0).audio.get(0).clips.get(0).time.target = snapshot.styles.get(0).layers.get(1);
        assertFalse(project.sameAs(snapshot));
        ConfigData data = new ConfigData();
        data.setTitleProject(project);
        Path file = root.resolve("follow.areahints");
        TitleArchive.write(file, new TitleDocument("follow", new TitleDraft(data)), new TitleMedia(root, null), Set.of());
        TitleDocument received = TitleArchive.read(file, new TitleMedia(root.resolve("clean"), null));
        assertTrue(project.sameAs(received.project));
        assertEquals(9, received.project.toJson().get("version").getAsInt());
        Style reopened = received.project.styles.get(0);
        reopened.layers.get(0).clips.get(0).move(reopened, 450);
        assertEquals(450, reopened.audio.get(0).clips.get(0).time.start(reopened));
        assertEquals(450, reopened.layers.get(2).clips.get(0).start(reopened));
        var raw = project.toJson();
        raw.addProperty("version", 8);
        assertNull(TitleProject.read(raw));
        raw.addProperty("version", 9);
        var source = raw.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers").get(0)
                .getAsJsonObject().getAsJsonArray("clips").get(0).getAsJsonObject();
        source.addProperty("follow", 2);
        assertNull(TitleProject.read(raw));
        source.addProperty("follow", 999);
        assertNull(TitleProject.read(raw));
    }
}
