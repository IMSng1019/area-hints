package areahint.titleeditor;

import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleProject.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TitleMediaTest {
    @TempDir Path root;

    // 以零填充的 WAV 容器测试分块与越界，测试点只用于数值断言，不依赖声音设备。
    private static ByteBuffer wave(int frames, int channels, int width) {
        int align = channels * width, size = frames * align;
        ByteBuffer b = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(36 + size).putInt(0x45564157);
        b.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) channels);
        b.putInt(8000).putInt(8000 * align).putShort((short) align).putShort((short) (width * 8));
        b.putInt(0x61746164).putInt(size);
        return b;
    }

    @Test void namesAreRelativeAndExtensionsAreValidatedBeforeOpening() throws Exception {
        for (String invalid : List.of("../a.wav", "folder/x.wav", "..\\a.wav", "L:\\a.wav",
                "x.wav:stream.wav", ".wav", ".hidden.wav", "a\nb.wav", "a.ogg", "NUL.wav",
                "CON.example.wav", "a.wav ", "C:dir.png", "x".repeat(252) + ".ttf")) {
            assertFalse(TitleMedia.validId(invalid), invalid);
        }
        assertTrue(TitleMedia.validAudio("测试.WAV"));
        assertFalse(TitleMedia.validAudio("测试.png"));
        var media = new TitleMedia(root, null);
        assertThrows(IOException.class, () -> media.add(Files.writeString(root.resolve("bad.wav"), "invalid")));
        assertThrows(IOException.class, () -> media.add(Files.writeString(root.resolve("bad.png"), "invalid")));
        assertThrows(IOException.class, () -> media.add(Files.writeString(root.resolve("bad.ttf"), "invalid")));
        assertEquals(0, media.duration("../a.wav"));
        assertTrue(media.files().isEmpty());
    }

    @Test void localFilesDeduplicateSurviveOriginalRemovalAndNeverOverwriteOlderReferences() throws Exception {
        var media = new TitleMedia(root, null);
        Path file = Files.write(root.resolve("短音.WAV"), wave(800, 1, 2).array());
        String original = media.add(file);
        assertEquals("短音.WAV", original);
        assertEquals(original, media.add(Files.copy(file, root.resolve("another.wav"))));
        Files.write(file, wave(1600, 1, 2).array());
        String replacement = media.add(file);
        assertEquals("短音-2.WAV", replacement);
        Files.delete(file);
        media.clear();
        assertEquals(100, media.duration(original));
        assertEquals(200, media.duration(replacement));
        assertEquals(2, media.files().size());
        Files.delete(root.resolve("title-media").resolve(original));
        assertEquals(100, media.duration(original));
        media.clear();
        assertEquals(0, media.duration(original));
        assertEquals(0, media.peak(original, 0, 100));
    }

    @Test void saturatedMixerDoesNotDecodeAnEvictedSampleAgainUntilThereIsRoom() throws Exception {
        TitleMedia media = new TitleMedia(root, null);
        String id = media.add(Files.write(root.resolve("outside.wav"), wave(800, 1, 2).array()));
        assertEquals(100, media.duration(id));
        // 模拟大工程占满并发预算、PCM 缓存已淘汰该文件，但存有波形的情形，不实际分配数百 MiB。
        var entries = TitleMedia.class.getDeclaredField("loaded");
        entries.setAccessible(true);
        var samples = (java.util.Map<?, ?>) entries.get(media);
        samples.remove(id);
        var used = TitlePcm.class.getDeclaredField("bytes");
        used.setAccessible(true);
        TitlePcm mixer = new TitlePcm(media);
        Style style = new Style();
        Clip clip = new Clip(id, 100);
        for (int ms = 0; ms < 64; ms++) {
            mixer.begin();
            used.setInt(mixer, 128 * 1024 * 1024 - 1);
            assertTrue(mixer.play(clip, style, clip, ms, 1, 1));
            assertFalse(samples.containsKey(id), "没有容量仍在读取已淘汰的采样");
        }
        mixer.begin();
        assertTrue(mixer.play(clip, style, clip, 64, 1, 1));
        assertNotNull(samples.get(id));
        assertEquals(1600, used.getInt(mixer));
        assertTrue(mixer.play(new Object(), style, clip, 64, 1, 1));
        assertEquals(1600, used.getInt(mixer));
        mixer.close();
    }

    @Test void imageAndLayerFontShareTheCatalogWithoutChangingThePublicFont() throws Exception {
        var media = new TitleMedia(root, null);
        Path png = root.resolve("图像.png");
        ImageIO.write(new BufferedImage(2, 3, BufferedImage.TYPE_INT_ARGB), "png", png.toFile());
        assertEquals("图像.png", media.add(png));
        assertEquals(List.of("图像.png"), media.files());
        ImageIO.write(new BufferedImage(4097, 1, BufferedImage.TYPE_INT_ARGB), "png", png.toFile());
        assertThrows(IOException.class, () -> media.add(png));
        assertEquals(0, media.duration("图像.png"));
        Path font = List.of("C:/Windows/Fonts/arial.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/System/Library/Fonts/Supplemental/Arial.ttf").stream().map(Path::of).filter(Files::isRegularFile)
                .findFirst().orElse(null);
        assumeTrue(font != null, "No local TrueType sample");
        String id = media.add(font);
        var fonts = new TitleFontStore(root);
        assertNull(fonts.current());
        assertEquals(List.of(id), fonts.names());
        assertNotNull(fonts.resolve(id, null));
        assertTrue(media.files().contains(id));
        assertFalse(Files.exists(root.resolve("title-font.ttf")));
    }

    @Test void waveDecoderChecksWholeFramesRateDurationAndChunkBoundaries() throws Exception {
        for (int width = 1; width <= 4; width++) {
            ByteBuffer bytes = wave(8, 1, width);
            if (width == 1) bytes.put(44, (byte) 192);
            else bytes.putShort(44 + width - 2, (short) 16384);
            var decoded = TitleSamplesPcm.wave(bytes.array());
            assertEquals(16384f, decoded.sample(0, 0));
            assertEquals(decoded.sample(0, 0), decoded.sample(0, 1));
            assertEquals(1, decoded.duration);
        }
        for (ByteBuffer invalid : List.of(wave(0, 1, 2), wave(480001, 1, 1), wave(4, 3, 2),
                wave(1, 1, 2).putInt(24, -1), wave(32, 2, 2).putShort(20, (short) 3),
                wave(2, 1, 2).putInt(40, 3), wave(2, 1, 2).putInt(16, Integer.MAX_VALUE),
                wave(2, 1, 2).putInt(40, -1), wave(2, 1, 2).putInt(4, 12))) {
            assertThrows(IOException.class, () -> TitleSamplesPcm.wave(invalid.array()));
        }
    }

    @Test void peaksRespectBothChannelsExactTrimEdgesAndShortFinalFrames() throws Exception {
        ByteBuffer file = wave(801, 2, 2);
        file.putShort(44 + 8 * 4, (short) -16384);
        file.putShort(44 + 512 * 4 + 2, Short.MIN_VALUE);
        file.putShort(44 + 800 * 4, (short) 8192);
        var data = TitleSamplesPcm.wave(file.array()).waveform;
        assertEquals(101, data.duration());
        assertEquals(0, data.peak(-1, 1));
        assertEquals(.5f, data.peak(1, 2));
        assertEquals(0, data.peak(2, 64));
        assertEquals(1, data.peak(0, 100));
        assertEquals(1, data.peak(64, 65));
        assertEquals(.25f, data.peak(100, Long.MAX_VALUE));
        assertEquals(0, data.peak(101, 102));
    }

    @Test void failedGameResolutionIsCachedUntilReloadAndMalformedNamesAreNotForwarded() {
        var requests = new AtomicInteger();
        var media = new TitleMedia(root, id -> { requests.incrementAndGet(); return null; });
        assertEquals(0, media.duration("minecraft:../invalid"));
        assertEquals(0, media.peak("minecraft:block.note_block.harp", 0, 10));
        assertEquals(0, media.duration("minecraft:block.note_block.harp"));
        assertEquals(1, requests.get());
        media.clear();
        assertEquals(0, media.duration("minecraft:block.note_block.harp"));
        assertEquals(2, requests.get());
    }

    @Test void framesWithOnlySharedPlanesReuseOneCompositeUntilReload() {
        TitleMedia media = new TitleMedia(root, null);
        TitleArtwork art = new TitleArtwork(16, 16);
        art.frames = 24;
        art.layers.add(new TitleArtwork.Plane());
        var second = new TitleArtwork.Plane();
        second.frame = 1;
        second.source = "missing.png";
        art.layers.add(second);
        BufferedImage shared = art.frame(0, media);
        assertNotSame(shared, art.frame(100, media));
        assertTrue(art.missing(100, media));
        for (int i = 2; i < 24; i++) {
            assertSame(shared, art.frame(i * 100L, media));
            assertFalse(art.missing(i * 100L, media));
        }
        media.clear();
        assertNotSame(shared, art.frame(0, media));
    }

    @Test void exceedingTheCompositeBudgetEvictsColdFramesOneAtATime() {
        TitleMedia media = new TitleMedia(root, null);
        // 512² ARGB 一帧占 1 MiB。第 65 帧只能淘汰最冷的一帧，不能清空整份 24 帧的原稿。
        TitleArtwork art = new TitleArtwork(512, 512);
        art.frames = 24;
        for (int i = 0; i < 24; i++) {
            var plane = new TitleArtwork.Plane();
            plane.frame = i;
            art.layers.add(plane);
        }
        BufferedImage oldest = art.frame(0, media);
        BufferedImage recent = art.frame(100, media);
        for (int i = 2; i < 24; i++) art.frame(i * 100L, media);
        for (int i = 0; i < 41; i++) new TitleArtwork(512, 512).frame(0, media);
        assertSame(recent, art.frame(100, media));
        assertNotSame(oldest, art.frame(0, media));
    }

    @Test void mixedPcmSharesOneClockPreservesRelativeGainAndSeeksWithoutOutputDevice() throws Exception {
        ByteBuffer bytes = wave(8000, 2, 2);
        bytes.putShort(44 + 2000 * 4, (short) 16000);
        bytes.putShort(44 + 2000 * 4 + 2, (short) -8000);
        var data = TitleSamplesPcm.wave(bytes.array());
        Style style = new Style();
        Clip first = new Clip("music-free.wav", data.duration);
        first.volume = .5f;
        first.fadeInMs = 500;
        first.time.animation.put(Property.OPACITY, new Key(0, 0));
        first.time.animation.put(Property.OPACITY, new Key(500, 1));
        Clip second = new Clip("minecraft:block.note_block.harp", data.duration);
        second.time.trim(style, 200, 400);
        float[] stereo = new float[2];
        TitlePcm.mix(data, style, first, 250, 1, 1, stereo);
        assertArrayEquals(new float[] {2000, -1000}, stereo);
        TitlePcm.mix(data, style, second, 250, .25f, 1, stereo);
        assertArrayEquals(new float[] {6000, -3000}, stereo);
        float[] quiet = new float[2];
        TitlePcm.mix(data, style, first, 250, .5f, 1, quiet);
        TitlePcm.mix(data, style, second, 250, .125f, 1, quiet);
        assertArrayEquals(new float[] {3000, -1500}, quiet);
        assertEquals(2, first.time.animation.keys(Property.OPACITY).size());
        float[] timeline = new float[2 * 49];
        TitlePcm.mix(data, style, second, 249, .25f, 1, timeline);
        assertEquals(4000, timeline[96]);
        assertEquals(-2000, timeline[97]);
        second.muted = true;
        TitlePcm.mix(data, style, second, 250, 1, 1, stereo);
        assertArrayEquals(new float[] {6000, -3000}, stereo);
    }

    @Test void stretchingAndChangingPitchRemainIndependentAndDoNotExposeTrimmedSamples() throws Exception {
        ByteBuffer bytes = wave(8000, 1, 2);
        bytes.putShort(44 + 800 * 2, (short) 16000);
        var data = TitleSamplesPcm.wave(bytes.array());
        Style style = new Style();
        Clip clip = new Clip("source.wav", data.duration);
        clip.speed(style, 2);
        clip.pitch = 2;
        float[] samples = new float[2];
        TitlePcm.mix(data, style, clip, 50, 1, 1, samples);
        assertArrayEquals(new float[] {16000, 16000}, samples);
        clip.pitch = .5f;
        assertEquals(500, clip.time.length(style));
        clip.time.trim(style, 51, 450);
        samples = new float[2 * 2400];
        TitlePcm.mix(data, style, clip, 51, 1, 1, samples);
        assertArrayEquals(new float[samples.length], samples);
    }

    @Test void interpolationAtRightTrimDoesNotReadTheFollowingFrame() throws Exception {
        ByteBuffer bytes = wave(16, 1, 2);
        bytes.putShort(44 + 8 * 2, Short.MAX_VALUE);
        var data = TitleSamplesPcm.wave(bytes.array());
        Style style = new Style();
        Clip clip = new Clip("source.wav", data.duration);
        clip.time.trim(style, 0, 1);
        float[] result = new float[2 * 96];
        TitlePcm.mix(data, style, clip, 0, 1, 1, result);
        assertArrayEquals(new float[result.length], result);
    }

    @Test void scheduledClipsStartExactlyAtTheFirstSampleAfterFiftyMillisecondsOfPreroll() throws Exception {
        ByteBuffer bytes = wave(16, 1, 2);
        bytes.putShort(44, Short.MAX_VALUE);
        var data = TitleSamplesPcm.wave(bytes.array());
        Style style = new Style();
        Clip clip = new Clip("source.wav", data.duration);
        for (float speed : List.of(.5f, 1f, 2f)) {
            float[] result = new float[2 * 2401];
            TitlePcm.mix(data, style, clip, -50 * speed, 1, speed, result);
            for (int i = 0; i < 4800; i++) assertEquals(0, result[i]);
            assertEquals(Short.MAX_VALUE, result[4800]);
            assertEquals(Short.MAX_VALUE, result[4801]);
        }
    }
}
