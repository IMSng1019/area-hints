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
        draws.clear();
        boxes.clear();
        TitleLayout.draw(frames, width, height, 2, 1, 9, this, boxes::add);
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
