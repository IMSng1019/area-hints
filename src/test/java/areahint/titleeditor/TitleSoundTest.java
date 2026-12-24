package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleProject.Visit;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TitleSoundTest {
    @TempDir Path folder;
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final TitleSequence sequence = new TitleSequence();
    private final TitleContext context = TitleContext.create("world", "主世界", null, "simple",
            new TitleContext.Node("区域", 2, null, "北门", null, "", null), n -> null);
    private final List<String> calls = new ArrayList<>();

    private TitleSound session() {
        return new TitleSound(folder, (ns, path) -> null, (id, volume, pitch) -> {
            calls.add(id + " " + volume + " " + pitch);
            return () -> calls.add("stop " + id);
        });
    }

    private Clip add(String id, long durationMs) {
        Clip clip = new Clip(id, durationMs);
        Track track = new Track();
        style.audio.add(track);
        track.clips.add(clip);
        return clip;
    }

    private void play(TitleSound sound, long now) {
        sequence.trigger(project, context, Visit.FIRST, now);
        sound.update(sequence, now, .8f);
    }

    @Test void onlyMatchingAudioTakesOverAndLayoutAndSoundCanRevertSeparately() {
        Clip clip = add("minecraft:block.note_block.harp", 563);
        clip.pitch = .5f;
        style.layers.get(0).x = 15;
        project.styles.add(new Style());
        TitleProject.Rule rule = new TitleProject.Rule();
        rule.style = 1;
        rule.visit = Visit.RETURN;
        project.rules.add(rule);
        assertFalse(project.handlesSound(context, null));
        assertFalse(project.handlesSound(context, Visit.RETURN));
        assertTrue(project.handlesSound(context, Visit.FIRST));
        style.audio.get(0).muted = true;
        assertTrue(project.handlesSound(context, Visit.FIRST));
        project.legacyLayout = true;
        assertEquals(1, project.effectiveStyle(0).audio.size());
        assertEquals(0, project.effectiveStyle(0).layers.get(0).x);

        ConfigData config = new ConfigData();
        config.setTitleProject(project);
        config.setSoundEvent("minecraft:ui.button.click");
        assertTrue(config.customTitleSound());
        config.useLegacySound();
        assertFalse(config.customTitleSound());
        TitleProject loaded = config.getTitleProject();
        assertTrue(loaded.effectiveStyle(0).audio.isEmpty());
        assertFalse(loaded.handlesSound(context, Visit.FIRST));
        assertEquals("minecraft:ui.button.click", config.getSoundEvent());
        loaded.legacySound = false;
        assertTrue(loaded.sameAs(project));
    }

    @Test void audioOnlyTailDelaysQueueAndUsesTheSameClockAsHud() {
        style.layers.clear();
        Clip first = add("sample.wav", 6000);
        first.time.offsetMs = 500;
        project.mode = TitleProject.Mode.QUEUE;
        sequence.trigger(project, context, Visit.FIRST, 1000);
        sequence.trigger(project, context, Visit.RETURN, 1800);
        first.time.offsetMs = 0;
        List<Long> times = new ArrayList<>();
        for (long now : List.of(1000L, 7499L, 7500L, 8000L)) {
            var frames = sequence.frames(now);
            assertEquals(1, frames.size());
            sequence.audio(now, (snapshot, ms, gain) -> {
                assertEquals(frames.get(0).elapsed, ms);
                assertEquals(500, snapshot.audio.get(0).clips.get(0).time.start(snapshot));
                times.add(ms);
            });
        }
        assertEquals(List.of(0L, 6499L, 0L, 500L), times);
        assertTrue(sequence.frames(14000).isEmpty());
    }

    @Test void replacementCrossfadeAndParallelStopExactlyTheInstancesTheyOwn() {
        TitleSound sound = session();
        add("test:one", 1000);
        project.mode = TitleProject.Mode.TEXT;
        play(sound, 0);
        play(sound, 35);
        sound.update(sequence, 35, .8f);
        assertEquals(List.of("test:one 0.8 1.0"), calls);
        project.mode = TitleProject.Mode.CROSSFADE;
        play(sound, 50);
        play(sound, 200);
        assertEquals(4, calls.size());
        sequence.audio(350, (snapshot, ms, gain) -> assertEquals(ms == 300 ? .5f : 1f, gain));
        sound.update(sequence, 500, .8f);
        assertEquals(5, calls.size());
        project.mode = TitleProject.Mode.PARALLEL;
        project.limit = 2;
        play(sound, 600);
        play(sound, 620);
        play(sound, 640);
        sound.clear();
        sound.clear();
        assertEquals(6, calls.stream().filter(s -> s.startsWith("stop ")).count());
        assertEquals(12, calls.size());
    }

    @Test void saturatedCrossfadeAndParallelSessionsGiveTheNewestArrivalAPromptSlot() {
        Track track = new Track();
        style.audio.add(track);
        for (int i = 0; i < 64; i++) track.clips.add(new Clip("test:old" + i, 1000));
        for (TitleProject.Mode mode : List.of(TitleProject.Mode.CROSSFADE, TitleProject.Mode.PARALLEL)) {
            TitleSound sound = session();
            project.mode = mode;
            calls.clear();
            track.clips.get(0).id = "test:old0";
            play(sound, 0);
            assertEquals(64, calls.size());
            track.clips.get(0).id = "test:new";
            play(sound, 200);
            assertTrue(calls.contains("test:new 0.8 1.0"), mode.name());
            sound.update(sequence, 201, .8f);
            sound.clear();
            assertEquals(128, calls.stream().filter(s -> s.startsWith("stop ")).count());
            assertEquals(256, calls.size());
        }
    }

    @Test void closingTheEditorReleasesUnusedMediaWithoutStoppingNativeHudEvents() {
        TitleSound sound = session();
        add("test:playing", 500);
        play(sound, 0);
        sound.attach(new TitleEditorPanel(new ConfigData(), "", false, k -> k));
        TitleArtwork art = new TitleArtwork(16, 16);
        var before = art.frame(0, sound.media());
        sound.closePreview();
        assertNotSame(before, art.frame(0, sound.media()));
        sound.update(sequence, 100, .8f);
        assertEquals(List.of("test:playing 0.8 1.0"), calls);
        sound.reload();
        assertEquals(List.of("test:playing 0.8 1.0", "stop test:playing"), calls);
    }

    @Test void soloMuteAndPauseNeverReplayAnUnseekableEventAtTheSamePosition() {
        TitleSound sound = session();
        add("test:silent", 800);
        Clip note = add("test:note", 1200);
        note.volume = .5f;
        note.pitch = 1.5f;
        style.audio.get(1).solo = true;
        style.audio.get(1).volume = .5f;
        play(sound, 0);
        sound.stopHud();
        sound.update(sequence, 15, .8f);
        sound.update(sequence, 80, .6f);
        sound.stopHud();
        assertEquals(List.of("test:note 0.2 1.5", "stop test:note"), calls);
        style.audio.get(1).muted = true;
        play(sound, 300);
        assertEquals("test:silent 0.8 1.0", calls.get(2));
        sound.reload();
        assertEquals(4, calls.size());
        play(sound, 400);
        sound.clear();
        assertEquals(6, calls.size());
    }

    @Test void pauseSeekAuditionAndPreviewAreIndependentOfGamePlayback() {
        TitleSound sound = session();
        Clip clip = add("test:one", 500);
        play(sound, 0);
        ConfigData config = new ConfigData();
        config.setTitleProject(project);
        TitleEditorPanel panel = new TitleEditorPanel(config, "", false, k -> k);
        sound.attach(panel);
        PreviewTransport transport = new PreviewTransport(style);
        transport.toggle(0, style);
        sound.preview(panel.draft(), transport, null, 0);
        assertEquals(2, calls.size());
        transport.toggle(25, style);
        sound.preview(panel.draft(), transport, null, 25);
        transport.seek(250, style);
        sound.preview(panel.draft(), transport, null, 40);
        assertEquals(3, calls.size());
        assertTrue(sound.audition(style, clip, .5f));
        sound.preview(panel.draft(), transport, null, 50);
        sound.closePreview();
        assertEquals(5, calls.size());
        sound.update(sequence, 100, .8f);
        assertEquals(5, calls.size());
        sound.clear();
        assertEquals(6, calls.size());
    }

    @Test void versionFivePreservesSourceCurvesThroughTrimSplitRateAndMasterVolume() {
        Clip clip = add("海风.wav", 2000);
        clip.volume = .7f;
        style.audio.get(0).volume = .5f;
        clip.fadeInMs = 300;
        clip.fadeOutMs = 500;
        clip.time.animation.put(Property.OPACITY, new Key(0, .25f));
        clip.time.animation.put(Property.OPACITY, new Key(1800, .8f));
        clip.time.animation.keys(Property.OPACITY).get(0).curve = TitleAnimation.Curve.BEZIER;
        clip.time.trim(style, 125, 1730);
        clip.speed(style, .5);
        clip.time.anchor = TitleTimeline.Anchor.EXIT;
        clip.time.offsetMs = 0;
        style.timing = new TitleTiming(500, 5000, 300);
        assertEquals(5500, clip.time.start(style));
        assertEquals(0f, clip.gain(style, 5500));
        assertTrue(clip.gain(style, 6100) > .15f);
        assertTrue(clip.gain(style, clip.time.end(style) - 1) < .01f);
        Clip before = clip.copy();
        Clip right = TitleAudio.split(style, style.audio.get(0), clip, 7011);
        assertNotNull(right);
        for (long ms = 5500; ms < before.time.end(style); ms++) {
            assertEquals(before.gain(style, ms), clip.gain(style, ms) + right.gain(style, ms), 1e-6);
        }
        ConfigData config = new ConfigData();
        config.setTitleProject(project);
        String json = config.titleProjectJson();
        assertEquals(5, project.toJson().get("version").getAsInt());
        TitleDraft draft = new TitleDraft(config);
        draft.volume(.42f);
        draft.mergeInto(config);
        assertEquals(.42f, config.getSoundLevel());
        assertEquals(json, config.titleProjectJson());
        assertTrue(project.sameAs(config.getTitleProject()));
        assertFalse(draft.project().hasCustomLayout());
        assertFalse(draft.project().hasCustomFonts());
        TitleTimeline.ripple(style, null, 7000, 150);
        assertEquals(7161, right.time.start(style));
        assertEquals(7011, draft.style().audio.get(0).clips.get(1).time.start(draft.style()));
    }

    @Test void invalidPathsOrParametersNeverBecomePartOfAnEditableProject() {
        add("file.wav", 900);
        for (String id : List.of("../outside.wav", "C:\\location.wav", "/path/file.wav", "a.exe", "minecraft:../missing")) {
            JsonObject json = project.toJson();
            segment(json).addProperty("id", id);
            assertNull(TitleProject.read(json), id);
        }
        for (String field : List.of("pitch", "volume", "fadeInMs", "fadeOutMs")) {
            JsonObject json = project.toJson();
            segment(json).addProperty(field, -1);
            assertNull(TitleProject.read(json));
        }
        assertNotNull(TitleProject.read(project.toJson()));
        assertEquals(1, new TitleProject(TitleTiming.DEFAULT).toJson().get("version").getAsInt());
    }

    private JsonObject segment(JsonObject json) {
        return json.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("audio").get(0)
                .getAsJsonObject().getAsJsonArray("clips").get(0).getAsJsonObject();
    }

    @Test void resourceAliasesAreBoundedAndResolveTheSameVariantForEveryNote() {
        String index = """
                {"note":{"sounds":[{"type":"event","name":"pack:alias"}]},
                 "alias":{"sounds":["pack:tones/sample","pack:ignored"]},
                 "cycle":{"sounds":[{"type":"event","name":"pack:cycle"}]}}
                """;
        List<String> opened = new ArrayList<>();
        TitleGameAudio game = new TitleGameAudio((ns, path) -> {
            opened.add(ns + ":" + path);
            return new ByteArrayInputStream((path.equals("sounds.json") ? index : "ok").getBytes(StandardCharsets.UTF_8));
        });
        assertNotNull(game.resolve("pack:note"));
        assertNotNull(game.resolve("pack:note"));
        assertNull(game.resolve("pack:cycle"));
        assertNull(game.resolve("pack:../outside"));
        assertEquals(List.of("pack:sounds.json", "pack:sounds/tones/sample.ogg", "pack:sounds/tones/sample.ogg"), opened);
    }
}
