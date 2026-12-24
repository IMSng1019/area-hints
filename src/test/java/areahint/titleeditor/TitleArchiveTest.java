package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TitleArchiveTest {
    @TempDir Path root;

    private TitleDocument project() {
        ConfigData config = new ConfigData();
        config.setTitleStyle("simple");
        config.setTitleSize("custom:1.35");
        config.setSubtitleSize("large");
        config.setSoundLevel(.35f);
        config.setSoundEvent("test:alerts/hit");
        config.setSoundPitch(1.1f);
        config.setLanguage("zh_cn");
        config.setTitleProjectId("do-not-share");
        return new TitleDocument("水墨山河", new TitleDraft(config));
    }

    private static Clip track(Style style, String id) {
        Track track = new Track();
        style.audio.add(track);
        Clip clip = new Clip(id, 1000);
        track.clips.add(clip);
        return clip;
    }

    private static byte[] silence(int frames) {
        ByteBuffer data = ByteBuffer.allocate(44 + frames).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952).putInt(36 + frames).putInt(0x45564157);
        data.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        data.putInt(8000).putInt(8000).putShort((short) 1).putShort((short) 8);
        data.putInt(0x61746164).putInt(frames);
        Arrays.fill(data.array(), 44, data.capacity(), (byte) 128);
        return data.array();
    }

    private String image(TitleMedia media, String name, int size) throws Exception {
        Path path = root.resolve(name);
        ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", path.toFile());
        return media.add(path);
    }

    private static Map<String, byte[]> entries(Path path) throws Exception {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(path))) {
            ZipEntry item;
            while ((item = in.getNextEntry()) != null) map.put(item.getName(), in.readAllBytes());
        }
        return map;
    }

    private Path zip(Map<String, byte[]> map) throws Exception {
        Path path = root.resolve("tampered.areahints");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(path))) {
            for (var item : map.entrySet()) {
                out.putNextEntry(new ZipEntry(item.getKey()));
                out.write(item.getValue());
                out.closeEntry();
            }
        }
        return path;
    }

    private static byte[] json(JsonObject value) {
        return value.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String sha256(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    @Test void cleanImportKeepsNestedContentAndCanBeEditedAppliedAndSharedAgain() throws Exception {
        var doc = project();
        var sender = new TitleMedia(root.resolve("sender"), null);
        var receiver = new TitleMedia(root.resolve("receiver"), null);
        doc.images.add(image(sender, "花饰.png", 3));
        image(sender, "private.png", 2);
        String wav = sender.add(Files.write(root.resolve("提示.WAV"), silence(8000)));
        var p = doc.project;
        p.mode = TitleProject.Mode.CROSSFADE;
        Style style = new Style();
        p.styles.add(style);
        var rule = new TitleProject.Rule();
        rule.level = 7;
        rule.style = 1;
        rule.visit = TitleProject.Visit.RETURN;
        rule.surface = TitleProject.Filter.YES;
        p.rules.add(rule);
        style.markers.add(500L);
        Layer headline = style.layers.get(0);
        headline.source = TitleProject.Source.UP;
        headline.n = 2;
        headline.format.gradient = "#ffeedd";
        Layer sub = style.layers.get(1);
        sub.format.anchor = TitleFormat.Anchor.LAYER;
        sub.format.relative = headline;
        var effect = headline.clips.get(0).animation;
        effect.units.target = TitleUnits.Target.CHARACTER;
        effect.units.order = TitleUnits.Order.OUTWARD;
        effect.effects.add(new TitleAnimation.Effect(TitleAnimation.Kind.ZOOM));
        effect.put(Property.X, new Key(150, -8.7f));
        p.animations.add(effect.copy());
        p.components.add(TitleFormat.copies(style.layers));
        track(style, "minecraft:block.note_block.harp").pitch = .5f;
        var file = track(style, wav);
        file.time.trim(style, 50, 920);
        file.fadeInMs = 80;
        file.fadeOutMs = 110;
        file.fadeFrom = 15;
        file.fadeTo = 970;
        var key = new Key(100, .3f);
        key.curve = TitleAnimation.Curve.BEZIER;
        file.time.animation.put(Property.OPACITY, key);
        file.time.animation.put(Property.OPACITY, new Key(500, .87f));
        style.audio.get(1).volume = .4f;

        Path path = root.resolve("水墨山河.areahints");
        TitleArchive.write(path, doc, sender, Set.of());
        var members = entries(path);
        assertEquals(4, members.size());
        String raw = new String(members.get("project.json"), StandardCharsets.UTF_8);
        for (String local : List.of(root.toString(), "titleProjectId", "do-not-share", "private.png", "language"))
            assertFalse(raw.contains(local));
        assertEquals(List.of("test:alerts/hit", "minecraft:block.note_block.harp"), TitleResources.events(doc));
        var imported = TitleArchive.read(path, receiver);
        assertEquals(doc.json(), imported.json());
        assertTrue(p.sameAs(imported.project));
        var rows = imported.project.components.get(0);
        assertSame(rows.get(0), rows.get(1).format.relative);
        assertEquals(1000, receiver.duration(wav));
        assertTrue(receiver.available("花饰.png"));
        assertFalse(receiver.available("private.png"));
        assertArrayEquals(sender.export("花饰.png"), receiver.export("花饰.png"));

        var draft = new TitleDraft(imported, "local");
        draft.selectStyle(1);
        draft.timing(new TitleTiming(500, 5000, 300));
        assertEquals(3800, imported.project.styles.get(1).timing.totalMs());
        ConfigData active = new ConfigData();
        draft.mergeInto(active);
        assertEquals(5800, active.getTitleProject().styles.get(1).timing.totalMs());
        assertEquals(.35f, active.getSoundLevel());
        assertEquals("local", active.getTitleProjectId());
        var edited = new TitleDocument("修订版", new TitleDraft(active));
        Path again = root.resolve("second.areahints");
        TitleArchive.write(again, edited, receiver, Set.of());
        assertEquals(edited.json(), TitleArchive.read(again, new TitleMedia(root.resolve("third"), null)).json());
    }

    @Test void allSixProjectGenerationsAreReadableInsideTheSameContainer() throws Exception {
        TitleDocument doc = project();
        var media = new TitleMedia(root, null);
        for (int v = 1; v <= 6; v++) {
            Style style = doc.project.styles.get(0);
            if (v == 2) doc.project.rules.add(new TitleProject.Rule());
            if (v == 3) style.markers.add(123L);
            if (v == 4) style.layers.get(0).format.font = "minecraft";
            if (v == 5) track(style, "test:custom");
            if (v == 6) {
                TitleArtwork art = new TitleArtwork(3, 4);
                art.layers.add(new TitleArtwork.Plane());
                art.layers.get(0).source = image(media, "金箔.png", 3);
                style.layers.get(0).art = art;
                style.layers.get(0).textureSpeed = -4.5f;
            }
            Path path = root.resolve("v" + v + ".areahints");
            assertEquals(v, doc.project.toJson().get("version").getAsInt());
            TitleArchive.write(path, doc, media, Set.of());
            assertEquals(doc.json(), TitleArchive.read(path, media).json());
        }
    }

    @Test void artReferencesStaySharedAcrossStylesComponentsRelinksAndHistory() throws Exception {
        var sender = new TitleMedia(root.resolve("art-source"), null);
        var receiver = new TitleMedia(root.resolve("art-receiver"), null);
        var doc = project();
        var art = new TitleArtwork(8, 8);
        var plane = new TitleArtwork.Plane();
        plane.source = image(sender, "a.png", 2);
        plane.ink = image(sender, "b.png", 3);
        plane.mask = image(sender, "c.png", 4);
        art.layers.add(plane);
        art.history.add(art.copy());
        art.history.get(0).layers.get(0).source = image(sender, "old.png", 5);
        Style base = doc.project.styles.get(0);
        base.layers.get(0).art = art;
        doc.project.styles.add(base.copy());
        Layer component = new Layer(TitleProject.Source.IMAGE);
        component.art = art;
        doc.project.components.add(List.of(component));
        assertEquals(List.of("a.png", "b.png", "c.png", "old.png"), TitleResources.files(doc));
        Path file = root.resolve("art.areahints");
        TitleArchive.write(file, doc, sender, Set.of("c.png"));
        image(receiver, "a.png", 7);
        image(receiver, "c.png", 6);
        TitleDocument imported = TitleArchive.read(file, receiver);
        TitleArtwork linked = imported.project.styles.get(1).layers.get(0).art;
        assertNotEquals("a.png", linked.layers.get(0).source);
        assertSame(linked, imported.project.components.get(0).get(0).art);
        assertTrue(linked.missing(0, receiver));
        assertFalse(receiver.available(linked.layers.get(0).mask));
        assertTrue(receiver.available(linked.history.get(0).layers.get(0).source));
        TitleDocument before = imported.copy();
        TitleResources.relink(imported, linked.layers.get(0).mask, "c.png");
        TitleArtwork replaced = imported.project.components.get(0).get(0).art;
        assertSame(replaced, imported.project.styles.get(0).layers.get(0).art);
        assertFalse(replaced.missing(0, receiver));
        assertEquals("c.png", replaced.history.get(0).layers.get(0).mask);
        assertSame(linked, before.project.components.get(0).get(0).art);
        assertTrue(linked.missing(0, receiver));
        assertFalse(before.project.sameAs(imported.project));
        assertTrue(imported.project.sameAs(TitleDocument.read(imported.json()).project));
    }

    @Test void invalidArtworkCannotIntroduceHiddenOrUnboundedResources() {
        var p = project().project;
        var art = new TitleArtwork(8, 8);
        art.layers.add(new TitleArtwork.Plane());
        art.history.add(art.copy());
        p.styles.get(0).layers.get(0).art = art;
        for (String field : List.of("width", "frames", "frameMs", "source", "ink", "mask", "group", "frame",
                "blur", "blend", "scaleX", "layers", "history", "art", "textureSpeed", "orphan", "version")) {
            JsonObject encoded = p.toJson();
            JsonObject original = encoded.getAsJsonArray("artworks").get(0).getAsJsonObject();
            JsonObject layer = encoded.getAsJsonArray("styles").get(0).getAsJsonObject()
                    .getAsJsonArray("layers").get(0).getAsJsonObject();
            JsonObject plane = original.getAsJsonArray("layers").get(0).getAsJsonObject();
            switch (field) {
                case "width", "frames", "frameMs" -> original.addProperty(field, 65535);
                case "source", "ink", "mask" -> plane.addProperty(field, "../hidden.png");
                case "group", "frame", "blur", "blend", "scaleX" -> plane.addProperty(field, 65535);
                case "layers" -> original.add(field, new com.google.gson.JsonArray());
                case "history" -> original.getAsJsonArray("history").get(0).getAsJsonObject().add("history", new com.google.gson.JsonArray());
                case "art", "textureSpeed" -> layer.addProperty(field, 65535);
                case "orphan" -> encoded.getAsJsonArray("artworks").add(original);
                case "version" -> encoded.addProperty(field, 5);
            }
            assertNull(TitleProject.read(encoded), field);
        }
    }

    @Test void publicAndComponentFontsDeduplicateAcrossDifferentNamesWithoutReplacingTheActiveFont() throws Exception {
        Path sample = List.of("C:/Windows/Fonts/arial.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/System/Library/Fonts/Supplemental/Arial.ttf").stream().map(Path::of).filter(Files::isRegularFile)
                .findFirst().orElse(null);
        assumeTrue(sample != null);
        Path folder = Files.createDirectory(root.resolve("sender"));
        var sender = new TitleMedia(folder, null);
        assertEquals("minecraft", sender.snapshotFont());
        String id = sender.add(Files.copy(sample, root.resolve("图层.ttf")));
        Files.copy(sample, folder.resolve("title-font.ttf"));
        assertEquals(id, sender.snapshotFont());
        Files.copy(sample, folder.resolve("title-fonts/组件.ttf"));
        var doc = project();
        doc.font = id;
        doc.project.styles.get(0).layers.get(0).format.font = id;
        Layer independent = new Layer(TitleProject.Source.CURRENT);
        independent.format.font = "组件.ttf";
        doc.project.components.add(List.of(independent));
        assertEquals(List.of(id, "组件.ttf"), TitleResources.files(doc));
        Path path = root.resolve("fonts.areahints");
        TitleArchive.write(path, doc, sender, Set.of());
        assertEquals(3, entries(path).size());
        var receiver = new TitleMedia(root, null);
        Path old = Files.writeString(Files.createDirectory(root.resolve("title-fonts")).resolve(id), "original");
        var imported = TitleArchive.read(path, receiver);
        assertNotEquals(id, imported.font);
        assertEquals(imported.font, imported.project.styles.get(0).layers.get(0).format.font);
        assertEquals(imported.font, imported.project.components.get(0).get(0).format.font);
        assertEquals("original", Files.readString(old));
        assertTrue(receiver.available(imported.font));
        var fonts = new TitleFontStore(root);
        assertNull(fonts.current());
        assertNotNull(fonts.resolve(imported.font, null));
        assertEquals(2, receiver.files().size());
    }

    @Test void explicitOmissionAndMissingMediaNeverSilentlyBindUnrelatedFiles() throws Exception {
        var doc = project();
        var sender = new TitleMedia(root.resolve("sender"), null);
        var receiver = new TitleMedia(root.resolve("receiver"), null);
        doc.images.add(image(sender, "private.png", 2));
        image(receiver, "private.png", 3);
        String id = receiver.add(Files.write(root.resolve("missing.wav"), silence(8000)));
        var clip = track(doc.project.styles.get(0), id);
        clip.time.animation.put(Property.OPACITY, new Key(123, .21f));
        doc.project.styles.add(doc.project.styles.get(0).copy());
        Path path = root.resolve("omitted.areahints");
        TitleArchive.write(path, doc, sender, Set.of("private.png"));
        assertEquals(2, entries(path).size());
        var imported = TitleArchive.read(path, receiver);
        var files = TitleResources.files(imported);
        assertEquals(2, files.size());
        for (String missing : files) assertFalse(receiver.available(missing));
        assertThrows(IOException.class, () -> TitleResources.relink(imported, files.get(0), "private.png"));
        assertThrows(IOException.class, () -> TitleResources.relink(imported, files.get(0), "../bad.wav"));
        TitleResources.relink(imported, files.get(0), id);
        TitleResources.relink(imported, files.get(1), "private.png");
        assertTrue(doc.project.sameAs(imported.project));
        assertEquals(doc.images, imported.images);
    }

    @Test void remappingDoesNotCascadeAndImageAliasesCollapseOnlyAfterRelinking() throws Exception {
        var doc = project();
        doc.images.addAll(List.of("first.png", "second.png"));
        track(doc.project.styles.get(0), "first.wav");
        track(doc.project.styles.get(0), "second.wav");
        TitleResources.remap(doc, Map.of("first.wav", "second.wav", "second.wav", "third.wav"));
        TitleResources.relink(doc, "first.png", "second.png");
        assertEquals(List.of("second.wav", "third.wav", "second.png"), TitleResources.files(doc));
    }

    @Test void importingDoesNotAccidentallyRepairAnotherProjectsMissingReference() throws Exception {
        var doc = project();
        var sender = new TitleMedia(root.resolve("sender"), null);
        var receiver = new TitleMedia(root.resolve("receiver"), null);
        doc.images.add(image(sender, "source.png", 2));
        Path path = root.resolve("reserved.areahints");
        TitleArchive.write(path, doc, sender, Set.of());
        var imported = TitleArchive.read(path, receiver, Set.of("Source.png", "source-2.png"));
        assertEquals(List.of("source-3.png"), imported.images);
        assertFalse(receiver.available("source.png"));
        assertTrue(receiver.available("source-3.png"));
        assertEquals(imported.images, TitleArchive.read(path, receiver).images);
        assertEquals(1, receiver.files().size());
    }

    @Test void invalidContainerPathsExtraMembersAndTamperingNeverTouchTheReceiver() throws Exception {
        var sender = new TitleMedia(root.resolve("sender"), null);
        var receiver = new TitleMedia(root.resolve("receiver"), null);
        var doc = project();
        doc.images.add(image(sender, "flower.png", 2));
        track(doc.project.styles.get(0), sender.add(Files.write(root.resolve("test.wav"), silence(8000))));
        Path path = root.resolve("safe.areahints");
        TitleArchive.write(path, doc, sender, Set.of());
        byte[] original = Files.readAllBytes(path);
        assertThrows(IOException.class, () -> TitleArchive.write(path, doc, sender, Set.of()));
        assertArrayEquals(original, Files.readAllBytes(path));
        var good = entries(path);
        for (String key : List.of("../escape.png", "media/../bad.wav", "media\\bad.wav", "/absolute",
                "C:/absolute.png", "mod.jar", "manifest.JSON", "media/" + "0".repeat(64) + ".png")) {
            var invalid = new LinkedHashMap<>(good);
            invalid.put(key, new byte[]{1});
            assertThrows(IOException.class, () -> TitleArchive.read(zip(invalid), receiver), key);
        }
        for (String key : good.keySet()) {
            var invalid = new LinkedHashMap<>(good);
            invalid.remove(key);
            assertThrows(IOException.class, () -> TitleArchive.read(zip(invalid), receiver));
            invalid.put(key, new byte[]{1});
            assertThrows(IOException.class, () -> TitleArchive.read(zip(invalid), receiver));
        }
        Path truncated = Files.write(root.resolve("short.areahints"), Arrays.copyOf(original, original.length - 4));
        assertThrows(IOException.class, () -> TitleArchive.read(truncated, receiver));
        JsonObject index = TitleArchive.parse(good.get("manifest.json"));
        index.addProperty("version", 2);
        good.put("manifest.json", json(index));
        assertThrows(IOException.class, () -> TitleArchive.read(zip(good), receiver));
        assertFalse(Files.exists(root.resolve("receiver")));
    }

    @Test void matchingDigestsDoNotAuthorizeBadMediaUnknownVersionsOrOutOfBoundsReferences() throws Exception {
        var sender = new TitleMedia(root.resolve("sender"), null);
        var receiver = new TitleMedia(root.resolve("receiver"), null);
        var doc = project();
        doc.images.add(image(sender, "flower.png", 2));
        track(doc.project.styles.get(0), sender.add(Files.write(root.resolve("test.wav"), silence(8000))));
        Path path = root.resolve("safe.areahints");
        TitleArchive.write(path, doc, sender, Set.of());
        for (String id : List.of("flower.png", "test.wav")) {
            var map = entries(path);
            var index = TitleArchive.parse(map.get("manifest.json"));
            var resources = index.getAsJsonObject("resources");
            byte[] data = map.remove(resources.get(id).getAsString());
            data[data.length - 1] ^= 1;
            if (id.endsWith(".wav")) data[0] = 0;
            String key = "media/" + sha256(data) + TitleResources.extension(id);
            resources.addProperty(id, key);
            map.put(key, data);
            map.put("manifest.json", json(index));
            assertThrows(IOException.class, () -> TitleArchive.read(zip(map), receiver));
        }
        for (String field : List.of("version", "schema", "font", "foreign", "image", "event")) {
            var map = entries(path);
            var index = TitleArchive.parse(map.get("manifest.json"));
            var project = TitleArchive.parse(map.get("project.json"));
            switch (field) {
                case "version" -> project.getAsJsonObject("project").addProperty("version", 7);
                case "font" -> project.addProperty("font", "../public.ttf");
                case "image" -> project.getAsJsonArray("images").add(new JsonPrimitive("CON.png"));
                case "event" -> project.addProperty("soundEvent", "minecraft:../event");
                default -> project.addProperty(field, 999);
            }
            map.put("project.json", json(project));
            index.addProperty("projectSha256", sha256(json(project)));
            map.put("manifest.json", json(index));
            assertThrows(IOException.class, () -> TitleArchive.read(zip(map), receiver));
        }
        assertFalse(Files.exists(root.resolve("receiver")));
    }

    @Test void boundedParsingRejectsAmbiguousMetadataTooManyFilesAndInflatedSizes() throws Exception {
        for (String name : List.of("CONIN$.ttf", "COM².test.ttf", "bad\u202eexe.ttf", "bad\u2068exe.ttf")) {
            assertFalse(TitleMedia.validId(name));
            assertFalse(TitleFontStore.validId(name));
        }
        for (String text : List.of("{\"a\":1,\"a\":2}", "{}{}", "{\"x\":true} extra", "{\"x\":\"\\ud800\"}",
                "{\"a\":" + "[".repeat(64) + "]".repeat(64) + "}"))
            assertThrows(IOException.class, () -> TitleArchive.parse(text.getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class, () -> TitleArchive.parse(new byte[]{'{', '"', (byte) 0xff, '"', ':', '1', '}'}));
        var media = new TitleMedia(root, null);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("manifest.json", new byte[1024 * 1024 + 1]);
        files.put("project.json", new byte[]{1});
        assertThrows(IOException.class, () -> TitleArchive.read(zip(files), media));
        files.put("manifest.json", new byte[]{1});
        for (int i = 0; i < 257; i++) files.put("media/" + String.format("%064x", i) + ".png", new byte[]{1});
        assertThrows(IOException.class, () -> TitleArchive.read(zip(files), media));
        assertTrue(media.files().isEmpty());
    }

    @Test void aForgedCentralDirectoryCannotHideLocalTraversalOrAnInflatedStream() throws Exception {
        var media = new TitleMedia(root, null);
        var file = root.resolve("guarded.areahints");
        TitleArchive.write(file, project(), media, Set.of());
        byte[] bytes = Files.readAllBytes(file);
        // 第一个本地文件头中替换同长度的文件名，中央目录保持不变。
        byte[] traversal = "../evil.json".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(traversal, 0, bytes, 30, traversal.length);
        Files.write(file, bytes);
        assertThrows(IOException.class, () -> TitleArchive.read(file, media));
        assertFalse(Files.exists(root.resolve("evil.json")));

        // 伪造中央目录的原始长度，仅允许读取 1 字节并探测超量。
        var bomb = zip(Map.of("project.json", new byte[10 * 1024 * 1024], "manifest.json", new byte[]{1}));
        ByteBuffer archive = ByteBuffer.wrap(Files.readAllBytes(bomb)).order(ByteOrder.LITTLE_ENDIAN);
        int first = archive.getInt(archive.capacity() - 6);
        int second = first + 46 + Short.toUnsignedInt(archive.getShort(first + 28));
        archive.putInt(first + 24, 1).putInt(second + 24, 1);
        Files.write(bomb, archive.array());
        assertThrows(IOException.class, () -> TitleArchive.read(bomb, media));
    }
}
