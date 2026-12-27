package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Visit;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** 读取实际分发包，在接收端按本地化样本重新绑定。度量使用宽窄两类字，真实像素由游戏用例另验。 */
class TitleGalleryTest implements TitleLayout.Painter {
    private static final String[] IDS = "upper pin crest line block band discover corner side foot hud chapter".split(" ");
    @TempDir Path temp;
    private final TitleSprites atlas = new TitleSprites(path -> null);
    private TitleMedia media;
    private final List<String> draws = new ArrayList<>();
    private final List<TitleLayout.Bounds> boxes = new ArrayList<>();
    private boolean cpu;
    private int backgrounds;

    @Override public boolean cpu() { return cpu; }
    @Override public void box(float x, float y, float w, float h, int argb) { backgrounds++; }

    private static Path root() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent())
            if (Files.isDirectory(dir.resolve("docs/area-title-examples"))) return dir;
        throw new AssertionError("缺少示例包");
    }

    private TitleDocument open(int i) throws IOException {
        media = new TitleMedia(temp.resolve(IDS[i]), null);
        String file = String.format(java.util.Locale.ROOT, "%02d-%s.areahints", i + 1, IDS[i]);
        TitleDocument doc = TitleArchive.read(root().resolve("docs/area-title-examples").resolve(file), media);
        assertTrue(doc.project.hasCustomLayout());
        assertFalse(doc.project.hasCustomSound());
        assertFalse(doc.project.hasCustomFonts());
        assertEquals("none", doc.soundEvent);
        for (String id : TitleResources.files(doc)) assertNotNull(media.image(id));
        return doc;
    }

    @Override public float width(String text) { return text.codePointAt(0) < 128 ? 6 : 9; }
    @Override public TitleMedia media() { return media; }
    @Override public TitleSprites sprites() { return atlas; }
    @Override public List<String> wrap(String text, int width, float size) { throw new AssertionError(); }
    @Override public void decoration(float x, float y, float w, float alpha) { draws.add("line" + x + "/" + w); }
    @Override public void sprite(TitleFont.Glyph glyph, float x, float y, float scale, float alpha, boolean shadow) {
        draws.add("image" + x + "/" + y + "/" + glyph.width + "/" + scale + "/" + alpha);
    }
    @Override public void line(List<Part> parts, float x, float y, float size, float alpha, long ms) {
        draws.add(parts.get(0).text + "/" + x + "/" + y + "/" + size + "/" + alpha);
    }

    private void draw(List<TitleSequence.Frame> frames, int width, int height) {
        backgrounds = 0;
        draws.clear();
        boxes.clear();
        TitleLayout.draw(frames, width, height, 2, 1, 9, this, boxes::add);
    }

    @Test void anExplicitlyTransparentLayerSuppressesOnlyTheCpuDefaultBox() {
        var context = TitleSamples.create(k -> "阁", 1, TitleSamples.Kind.EMPTY, "simple");
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        var layer = project.styles.get(0).layers.get(0);
        layer.format.padding = 10;
        cpu = true;
        draw(TitleSequence.preview(project.styles.get(0), context, 600), 427, 240);
        assertEquals(1, backgrounds);
        layer.format.cpuBackground = false;
        var result = TitleProject.read(project.toJson());
        assertNotNull(result);
        var style = result.styles.get(0);
        draw(TitleSequence.preview(style, context, 600), 427, 240);
        assertEquals(0, backgrounds);
        style.layers.get(0).format.background = 36;
        draw(TitleSequence.preview(style, context, 600), 427, 240);
        assertEquals(1, backgrounds);
    }

    @Test void builtInPresetsAreEditableSelfContainedAndMatchTheHud() throws IOException {
        assertTrue(TitlePresets.IDS.containsAll(List.of("genshin", "star_rail", "zenless", "hollow_knight", "endfield")));
        media = new TitleMedia(temp, null);
        cpu = true;
        for (String id : TitlePresets.IDS) {
            TitleDocument doc = TitlePresets.read(id);
            assertTrue(TitleResources.files(doc).isEmpty(), id);
            assertEquals("medium_large", doc.titleSize, id);
            assertEquals("small", doc.subtitleSize, id);
            assertEquals("simple", doc.titleStyle, id);
            assertEquals("none", doc.soundEvent, id);
            assertFalse(doc.project.hasCustomSound());
            assertTrue(doc.project.hasCustomLayout());
            TitleProject project = doc.project;
            for (var style : project.styles) {
                assertTrue(style.scaleToScreen);
                assertTrue(style.layers.stream().noneMatch(layer -> layer.source == Source.TEXT), id);
                var t = style.timing;
                style.timing = new TitleTiming(t.enterMs(), 5000, t.exitMs());
                assertEquals(style.timing.totalMs(), style.totalMs(), id);
            }
            Path out = temp.resolve(id + ".areahints");
            TitleArchive.write(out, doc, media, Set.of());
            assertTrue(project.sameAs(TitleArchive.read(out, media).project), id);
            assertFalse(project.sameAs(TitlePresets.read(id).project), id);
            for (int level : new int[]{0, 1, 4}) for (Visit visit : List.of(Visit.FIRST, Visit.RETURN)) {
                TitleContext entry = TitleSamples.create(k -> k.substring(k.lastIndexOf('_') + 1), level,
                        TitleSamples.Kind.SURFACE, doc.titleStyle);
                int rule = project.match(entry, visit);
                var style = project.styles.get(rule < 0 ? 0 : project.rules.get(rule).style);
                TitleSequence hud = new TitleSequence();
                hud.trigger(project, entry, visit, 100);
                long end = style.totalMs();
                for (long t : new long[]{0, style.timing.enterMs() / 2, style.timing.enterMs(), end - 500, end - 100, end}) {
                    draw(hud.frames(100 + t), 427, 240);
                    String label = id + " " + visit + " " + t;
                    assertEquals(0, backgrounds, label);
                    List<String> actual = List.copyOf(draws);
                    draw(TitleSequence.preview(style, entry, t), 427, 240);
                    assertEquals(actual, draws, label);
                    if (t == 0 || t == end) assertTrue(draws.isEmpty(), label);
                    if (t != style.timing.enterMs()) continue;
                    assertFalse(draws.isEmpty(), label);
                    assertEquals(level == 0 ? "dimension" : "union", entry.value(bounds(Source.TITLE).layer), label);
                    assertEquals(entry.hasSubtitle(), boxes.stream().anyMatch(b -> b.layer.source == Source.SUBTITLE), label);
                    if (id.equals("hollow_knight")) {
                        assertEquals(visit == Visit.FIRST ? 2 : 0, boxes.stream().filter(b -> b.layer.source == Source.IMAGE).count());
                        assertEquals(visit == Visit.RETURN, bounds(Source.TITLE).top > 120);
                    }
                }
            }
        }
    }

    @Test void shorteningAPresetEntranceNeverHidesLayersOrMovesThemDuringTheHold() throws IOException {
        media = new TitleMedia(temp, null);
        TitleContext entry = TitleSamples.create(k -> "望川郡", 2, TitleSamples.Kind.NORMAL, "simple");
        for (String id : TitlePresets.IDS) {
            for (var style : TitlePresets.read(id).project.styles) {
                draw(TitleSequence.preview(style, entry, style.timing.enterMs()), 480, 270);
                List<String> settled = List.copyOf(draws);
                for (int enter : new int[]{0, 50, 100, 800, 4000}) {
                    style.timing = new TitleTiming(enter, 5000, 250);
                    for (int ms : new int[]{0, 120, 1600, 4999}) {
                        draw(TitleSequence.preview(style, entry, enter + ms), 480, 270);
                        assertEquals(settled, draws, id + " 入场 " + enter + " 停留 " + ms);
                    }
                }
            }
        }
    }

    @Test void gamePresetsKeepTheirDistinctPositionsAndFollowTheActualTitleWidth() throws IOException {
        media = new TitleMedia(temp, null);
        var sample = TitleSamples.create(k -> "山", 3, TitleSamples.Kind.NORMAL, "simple", "云帆渡口", "山海之间");
        var longer = TitleSamples.create(k -> "山", 3, TitleSamples.Kind.NORMAL, "simple", "望川郡白鹭渡旧码头北门", null);
        for (String id : TitlePresets.IDS) {
            var style = TitlePresets.read(id).project.styles.get(0);
            draw(TitleSequence.preview(style, sample, style.timing.enterMs()), 480, 270);
            var main = bounds(Source.TITLE);
            var note = bounds(Source.SUBTITLE);
            float cx = (main.left + main.right) / 2, cy = (main.top + main.bottom) / 2;
            assertTrue(note.top >= main.bottom, id);
            switch (id) {
                case "genshin", "genshin_danger" -> {
                    assertEquals(240, cx, 1);
                    assertEquals(58, cy, 3);
                    assertEquals(.5, (note.bottom - note.top) / (main.bottom - main.top), .05);
                    assertEquals(main.layer.color, note.layer.color);
                    assertEquals(id.endsWith("danger") ? "#FF613D" : "#FFFEF9", main.layer.color);
                }
                case "star_rail" -> {
                    assertEquals(31, cy, 2);
                    assertEquals(2, main.left - bounds(Source.IMAGE).right, .01);
                    draw(TitleSequence.preview(style, longer, style.timing.enterMs()), 480, 270);
                    assertEquals(2, bounds(Source.TITLE).left - bounds(Source.IMAGE).right, .01);
                }
                case "zenless" -> {
                    assertTrue(main.layer.rotation < 0);
                    assertEquals(2, boxes.stream().filter(b -> b.layer.source == Source.IMAGE).count());
                    var board = bounds(Source.IMAGE);
                    draw(TitleSequence.preview(style, longer, style.timing.enterMs()), 480, 270);
                    var wide = bounds(Source.IMAGE);
                    assertTrue(wide.right - wide.left > board.right - board.left);
                    assertEquals(1, boxes.stream().filter(b -> b.layer.source == Source.IMAGE).count());
                }
                case "hollow_knight" -> {
                    var entry = TitleSequence.preview(style, sample, 600);
                    assertEquals(0, pose(entry, Source.IMAGE).alpha);
                    entry = TitleSequence.preview(style, sample, 1600);
                    assertTrue(pose(entry, Source.IMAGE).alpha > pose(entry, Source.TITLE).alpha);
                    assertTrue(boxes.stream().anyMatch(b -> b.bottom < main.top));
                    assertTrue(boxes.stream().anyMatch(b -> b.top > note.bottom));
                }
                case "endfield" -> {
                    assertEquals(240, cx, 1);
                    assertEquals(120, cy, 3);
                    assertTrue(main.bottom - main.top > 64);
                }
                case "elden_ring" -> {
                    assertEquals(135, cy, 2);
                    assertTrue(bounds(Source.IMAGE).top >= main.bottom);
                }
                case "breath_of_the_wild" -> assertTrue(main.left < 25 && main.top > 210);
                case "nier" -> assertTrue(main.right > 440 && main.top > 175);
                case "sekiro" -> assertTrue(bounds(Source.IMAGE).left < main.left);
                case "tsushima" -> {
                    assertTrue(boxes.stream().anyMatch(b -> b.right < main.left));
                    assertTrue(boxes.stream().anyMatch(b -> b.left > main.right));
                }
                default -> fail("补充预设构图检查 " + id);
            }
        }
    }

    @Test void builtInPresetsFitTranslatedNamesFromOneGlyphToManyLines() throws IOException {
        media = new TitleMedia(temp, null);
        try (var paths = Files.list(root().resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject lang = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                Function<String, String> t = key -> lang.get(key).getAsString();
                for (String id : TitlePresets.IDS) {
                    String name = t.apply("areahint.title_editor.preset_" + id);
                    assertTrue(TitleDocument.validName(name.replace(':', '：')), name);
                    TitleProject project = TitlePresets.read(id).project;
                    for (var style : project.styles) for (var kind : TitleSamples.Kind.values()) {
                        TitleContext entry = TitleSamples.create(t, 7, kind, "simple");
                        for (int[] size : new int[][]{{320, 180}, {427, 240}, {720, 450}, {360, 270}, {960, 540}}) {
                            int w = size[0], h = size[1];
                            draw(TitleSequence.preview(style, entry, style.timing.enterMs()), w, h);
                            String label = name + " " + path.getFileName() + " " + kind + " " + w;
                            assertTrue(boxes.stream().anyMatch(b -> b.layer.source == Source.TITLE), label);
                            assertEquals(entry.hasSubtitle(), boxes.stream().anyMatch(b -> b.layer.source == Source.SUBTITLE), label);
                            if (entry.hasSubtitle() && (id.equals("nier") || id.equals("breath_of_the_wild"))) {
                                var main = bounds(Source.TITLE);
                                var second = bounds(Source.SUBTITLE);
                                assertTrue(main.bottom < second.top, label + " 角落标题和副字幕重叠");
                                if (id.equals("nier")) assertEquals(main.right, second.right, .01, label);
                                else assertEquals(main.left, second.left, .01, label);
                            }
                            for (var b : boxes) assertTrue(b.left >= -.01f && b.right <= w + .01f
                                    && b.top >= -.01f && b.bottom <= h + .01f, () -> label + " " + b.layer.source
                                    + " " + b.left + "," + b.top + " - " + b.right + "," + b.bottom);
                        }
                    }
                }
            }
        }
    }

    // 从快捷页实际绘出的停留数值进入编辑，避免测试绕过面板的时间单位和撤销路径。
    private static final class Quick implements TitleEditorPanel.Canvas {
        final TitleEditorPanel panel = new TitleEditorPanel(new ConfigData(), "Minecraft", true,
                key -> key.substring(key.lastIndexOf('.') + 1));
        int holdY, valueX;
        public void box(int l, int t, int r, int b, int color) {}
        public int width(String text) { return text.length() * 4; }
        public void preview(int x, int y, int w, int h, String a, String b, TitleTiming.Frame frame, long ms) {}
        public void text(String text, int x, int y, int color) {
            if (text.equals("hold")) holdY = y;
            if (y == holdY && text.matches("[0-9.]+")) valueX = x;
        }
        void hold(int ticks) {
            holdY = valueX = -1;
            panel.draw(this, 720, 450, 0, 0, 100);
            assertTrue(valueX > 0);
            panel.press(valueX, holdY, 0, 100);
            panel.release();
            Integer.toString(ticks).chars().forEach(c -> assertTrue(panel.type(c)));
            assertTrue(panel.key(257, 100));
            assertEquals(ticks * 50L, panel.draft().timing().holdMs());
        }
    }

    private TitleLayout.Bounds bounds(Source source) {
        return boxes.stream().filter(b -> b.layer.source == source).findFirst().orElseThrow();
    }

    private static TitleAnimation.Pose pose(List<TitleSequence.Frame> frames, Source source) {
        return frames.get(0).rows.stream().filter(r -> r.layer.source == source)
                .findFirst().orElseThrow().poses.get(0);
    }

    @Test void changingHoldProtectsAllTwelveExitsAndRestoringItPreservesTheOriginal() throws IOException {
        var entry = TitleSamples.create(k -> "海", 4, TitleSamples.Kind.NORMAL, "simple", "渡口", "候船");
        for (int i = 0; i < IDS.length; i++) {
            TitleDocument doc = open(i);
            Quick quick = new Quick();
            quick.panel.load(new TitleDraft(doc, ""));
            var draft = quick.panel.draft();
            assertEquals(0, draft.styleIndex(), IDS[i]);
            var timing = draft.timing();
            int original = (int) (timing.holdMs() / 50);
            for (int ticks : new int[]{100, 2, 0, 100, original}) {
                quick.hold(ticks);
                long exit = timing.enterMs() + ticks * 50L;
                long end = exit + timing.exitMs();
                assertEquals(end, draft.style().totalMs());
                var hud = new TitleSequence();
                hud.trigger(draft.project(), entry, Visit.RETURN, 0);
                for (long ms : new long[]{ticks == 100 ? 3500 : exit, Math.max(timing.enterMs(), exit - 50),
                        exit, exit + timing.exitMs() / 2, end}) {
                    String label = IDS[i] + " " + ticks + "t " + ms + "ms";
                    var frames = hud.frames(ms);
                    draw(frames, 427, 240);
                    if (ms == end) {
                        assertTrue(draws.isEmpty(), label);
                    } else {
                        assertTrue(boxes.stream().anyMatch(b -> b.layer.source == Source.CURRENT), label);
                        assertTrue(draws.stream().anyMatch(s -> s.startsWith("渡/")), label);
                        boolean mid = ms > exit;
                        var main = pose(frames, Source.CURRENT);
                        assertEquals(mid ? .875 : 1, main.alpha, .001, label);
                        if (i == 0) assertEquals(mid ? -1.875 : 0, main.y, .001, label);
                        if (i == 5 || i == 8 || i == 10) {
                            assertTrue(draws.stream().anyMatch(s -> s.startsWith("image")), label);
                            if (i == 8) {
                                assertEquals(mid ? -9 : 0, main.x, .01, label);
                                assertEquals(12, bounds(Source.CURRENT).left - bounds(Source.IMAGE).left, .01, label);
                            } else {
                                for (Source source : List.of(Source.CURRENT, Source.IMAGE, Source.SUBTITLE)) {
                                    if (i == 10 && source == Source.SUBTITLE) continue;
                                    var p = pose(frames, source);
                                    assertEquals(mid ? .5 : 1, p.right() - p.inset, .001, label);
                                    assertEquals(mid && i == 5 ? .25 : 0, p.inset, .001, label);
                                }
                                if (i == 5) assertTrue(draws.stream().anyMatch(s -> s.startsWith("候/")), label);
                            }
                        }
                    }
                    var actual = List.copyOf(draws);
                    draw(TitleSequence.preview(draft.style(), entry, ms), 427, 240);
                    assertEquals(actual, draws, label);
                }
                Path file = Files.createTempDirectory(temp, IDS[i]).resolve("copy.areahints");
                TitleArchive.write(file, new TitleDocument(doc.name, draft), media, Set.of());
                var receiver = new TitleMedia(file.getParent(), null);
                var reopened = TitleArchive.read(file, receiver);
                assertTrue(draft.project().sameAs(reopened.project));
                media = receiver;
            }
            assertTrue(doc.project.sameAs(draft.project()), IDS[i]);
        }
    }

    @Test void oldBandKeepsItsFixedClosingKeysRatherThanGuessingBindings() throws IOException {
        Path old = root().resolve("src/test/resources/areahint/titleeditor/06-band-v7.areahints");
        var doc = TitleArchive.read(old, new TitleMedia(temp, null));
        var style = doc.project.styles.get(0);
        style.timing = new TitleTiming(360, 5000, 260);
        assertEquals(7, doc.project.toJson().get("version").getAsInt());
        for (var layer : style.layers) {
            var animation = layer.clips.get(0).animation;
            assertFalse(animation.bound());
            assertEquals(100, animation.value(TitleAnimation.Property.APERTURE, 2360, style.timing));
            assertEquals(0, animation.value(TitleAnimation.Property.APERTURE, 2620, style.timing));
        }
    }

    @Test void collectionContainsEachStandalonePackageUnchanged() throws IOException {
        Path examples = root().resolve("docs/area-title-examples");
        try (var zip = new java.util.zip.ZipFile(examples.resolve("Coastal-Notes.zip").toFile())) {
            assertEquals(IDS.length, zip.size());
            for (int i = 0; i < IDS.length; i++) {
                String file = String.format(java.util.Locale.ROOT, "%02d-%s.areahints", i + 1, IDS[i]);
                try (var in = zip.getInputStream(zip.getEntry(file))) {
                    assertArrayEquals(Files.readAllBytes(examples.resolve(file)), in.readAllBytes(), file);
                }
            }
        }
    }

    @Test void dawnCapeRoundTripsItsSvgAndKeepsTheTitleAndArtworkAlignedInEveryLanguage() throws IOException {
        Path source = root().resolve("docs/area-title-interchange");
        media = new TitleMedia(temp.resolve("dawn"), null);
        var doc = TitleArchive.read(source.resolve("晨岬.areahints"), media);
        assertTrue(TitleResources.files(doc).isEmpty());
        var style = doc.project.styles.get(0);
        var art = style.layers.get(2).art;
        var editable = TitleSvg.read(source.resolve("晨岬.svg"), 0, 0);
        assertEquals(art.json(), editable.json());
        assertTrue(TitleArtwork.same(art, editable));
        assertTrue(TitleArtwork.same(art, TitleSvg.read(source.resolve("晨岬-导出.svg"), 0, 0)));
        assertEquals(17, doc.project.toJson().get("version").getAsInt());
        var original = doc.project.toJson();
        try (var languages = Files.list(root().resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (var file : languages.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                var lang = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                for (TitleSamples.Kind kind : TitleSamples.Kind.values()) {
                    var context = TitleSamples.create(k -> lang.get(k).getAsString(), 7, kind, "simple");
                    TitleSequence hud = new TitleSequence();
                    hud.trigger(doc.project, context, Visit.FIRST, 0);
                    for (int[] size : new int[][]{{320, 180}, {427, 240}, {720, 450}}) {
                        for (long ms : new long[]{500, 1700, 3600}) {
                            String label = file.getFileName() + " " + kind + " " + size[0] + " " + ms;
                            draw(hud.frames(ms), size[0], size[1]);
                            var before = List.copyOf(draws);
                            var banner = bounds(Source.IMAGE);
                            var title = bounds(Source.TITLE);
                            assertEquals(5, title.top - banner.bottom, .01f, label);
                            assertEquals(title.left + title.right, banner.left + banner.right, .01f, label);
                            assertEquals(context.hasSubtitle(), boxes.stream().anyMatch(b -> b.layer.source == Source.SUBTITLE), label);
                            for (var b : boxes) assertTrue(b.left >= -.01f && b.top >= -.01f && b.right <= size[0] + .01f
                                    && b.bottom <= size[1] + .01f, () -> label + " " + b.layer.source + " " + b.left
                                    + "," + b.top + " - " + b.right + "," + b.bottom);
                            draw(TitleSequence.preview(style, context, ms), size[0], size[1]);
                            assertEquals(before, draws, label);
                        }
                    }
                }
            }
        }
        assertEquals(original, doc.project.toJson());
    }

    @Test void starHarborKeepsBothLinkedOrnamentsInsideTheScreenAndFollowsLocalNames() throws IOException {
        media = new TitleMedia(temp.resolve("star"), null);
        var doc = TitleArchive.read(root().resolve("docs/area-title-advanced/星港.areahints"), media);
        var project = doc.project;
        assertEquals("星港", doc.name);
        assertEquals("none", doc.soundEvent);
        assertTrue(TitleResources.files(doc).isEmpty());
        assertEquals(2, project.components.size());
        assertEquals(3, project.components.get(0).get(0).art.layers.get(0).count());
        assertEquals(Source.COMPONENT, project.components.get(1).get(0).source);
        assertEquals(196, project.styles.get(0).layers.get(0).format.maxWidth);
        assertEquals(14, project.styles.get(0).layers.get(0).format.padding);
        var original = project.toJson();
        assertEquals(15, original.get("version").getAsInt());
        assertFalse(original.toString().contains("云帆星港湾"));
        try (var languages = Files.list(root().resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (Path file : languages.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject lang = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                for (TitleSamples.Kind kind : TitleSamples.Kind.values()) {
                    TitleContext context = TitleSamples.create(k -> lang.get(k).getAsString(), 7, kind, "simple");
                    TitleSequence hud = new TitleSequence();
                    hud.trigger(project, context, Visit.FIRST, 0);
                    for (int[] size : new int[][]{{320, 180}, {427, 240}, {720, 450}}) {
                        for (long ms : new long[]{500, 2000, 3600}) {
                            int w = size[0], h = size[1];
                            String label = file.getFileName() + " " + kind + " " + w + " " + ms;
                            draw(hud.frames(ms), w, h);
                            List<String> expected = List.copyOf(draws);
                            assertEquals(2, boxes.stream().filter(b -> b.layer.source == Source.COMPONENT).count(), label);
                            assertEquals(context.hasSubtitle(), boxes.stream().anyMatch(b -> b.layer.source == Source.SUBTITLE), label);
                            var title = bounds(Source.TITLE);
                            for (var b : boxes) {
                                assertTrue(b.left >= -.01f && b.right <= w + .01f && b.top >= -.01f && b.bottom <= h + .01f,
                                        () -> label + " " + b.layer.source + " " + b.left + "," + b.top + " - " + b.right + "," + b.bottom);
                                if (b.layer.source == Source.COMPONENT) {
                                    assertTrue(b.right < title.left || b.left > title.right, label);
                                    assertTrue(b.contains((b.left + b.right) / 2, (b.top + b.bottom) / 2), label);
                                    assertFalse(b.contains(b.left + 1, b.top + 1), label + " 花饰外接框的空角应允许点穿");
                                }
                            }
                            draw(TitleSequence.preview(project.styles.get(0), context, ms), w, h);
                            assertEquals(expected, draws, label);
                        }
                    }
                }
            }
        }
        assertEquals(original, project.toJson());
    }

    @Test void allTranslationsAndSamplesRebindAtThreeGuiSizes() throws IOException {
        List<Path> languages;
        try (var paths = Files.list(root().resolve("src/main/resources/assets/areas-hint/lang"))) {
            languages = paths.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertTrue(languages.size() >= 11);
        for (int i = 0; i < IDS.length; i++) {
            TitleProject project = open(i).project;
            String original = project.toJson().toString();
            for (Path path : languages) {
                JsonObject lang = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                Function<String, String> t = key -> lang.get(key).getAsString();
                assertFalse(t.apply("areahint.title_editor.aperture").isBlank());
                assertFalse(t.apply("areahint.title_editor.match_width").isBlank());
                for (TitleSamples.Kind kind : TitleSamples.Kind.values()) {
                    TitleContext entry = TitleSamples.create(t, 7, kind, "simple");
                    TitleSequence hud = new TitleSequence();
                    hud.trigger(project, entry, Visit.RETURN, 0);
                    for (int[] size : new int[][]{{320,180}, {427,240}, {720,450}}) {
                        int w = size[0], h = size[1];
                        draw(hud.frames(1000), w, h);
                        String context = IDS[i] + " " + path.getFileName() + " " + kind + " " + w;
                        assertTrue(boxes.stream().anyMatch(b -> b.layer.source == Source.CURRENT), context);
                        boolean sub = entry.hasSubtitle() && project.styles.get(0).layers.stream().anyMatch(l -> l.source == Source.SUBTITLE);
                        assertEquals(sub, boxes.stream().anyMatch(b -> b.layer.source == Source.SUBTITLE), context);
                        for (TitleLayout.Bounds box : boxes) {
                            assertTrue(box.left >= -.01f && box.right <= w + .01f && box.top >= -.01f && box.bottom <= h + .01f,
                                    () -> context + " " + box.layer.source + " " + box.left + "," + box.top + " - " + box.right + "," + box.bottom);
                        }
                    }
                }
            }
            assertEquals(original, project.toJson().toString());
        }
    }

    @Test void archivesRoundTripAndDirectSeekingAgreesWithHud() throws IOException {
        for (int i = 0; i < IDS.length; i++) {
            TitleDocument doc = open(i);
            TitleEditorPanel editor = new TitleEditorPanel(new ConfigData(), "Minecraft", false, key -> key);
            editor.load(new TitleDraft(doc, ""));
            TitleTiming original = editor.draft().timing();
            editor.draft().timing(new TitleTiming(original.enterMs(), original.holdMs() + 50, original.exitMs()));
            Path out = temp.resolve(IDS[i] + ".areahints");
            TitleArchive.write(out, new TitleDocument(doc.name, editor.draft()), media, Set.of());
            media = new TitleMedia(temp.resolve("new-" + i), null);
            TitleProject project = TitleArchive.read(out, media).project;
            assertTrue(project.sameAs(editor.draft().project()));
            for (int level : new int[]{0, 1, 4}) for (Visit visit : List.of(Visit.FIRST, Visit.RETURN)) {
                TitleContext entry = TitleSamples.create(k -> k.substring(k.lastIndexOf('_') + 1), level,
                        TitleSamples.Kind.SURFACE, "full");
                int rule = project.match(entry, visit);
                TitleProject.Style style = project.styles.get(rule < 0 ? 0 : project.rules.get(rule).style);
                TitleSequence hud = new TitleSequence();
                hud.trigger(project, entry, visit, 100);
                long end = style.totalMs();
                for (long t : new long[]{0, style.timing.enterMs() / 2, 1000, end - 100, end}) {
                    draw(hud.frames(100 + t), 427, 240);
                    List<String> actual = List.copyOf(draws);
                    draw(TitleSequence.preview(style, entry, t), 427, 240);
                    assertEquals(actual, draws, IDS[i]);
                    if (t == 0 || t == end) assertTrue(draws.isEmpty());
                    if (t == 1000) {
                        assertFalse(draws.isEmpty());
                        if (level == 0) assertTrue(boxes.stream().anyMatch(b -> b.layer.source == Source.DIMENSION));
                        if (i == 6 && level > 0) assertTrue(draws.stream().anyMatch(s -> s.startsWith(visit == Visit.FIRST ? "初/" : "沿/")));
                    }
                }
            }
        }
    }
}
