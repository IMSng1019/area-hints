package areahint.titleeditor;

import areahint.data.ConfigData;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

/** 五个构建节点分别用游戏自带的 Gson 实际读写一个包含曲线和素材引用的分享包。 */
public final class ClassicTitleArchiveTest {
    private ClassicTitleArchiveTest() {}

    // 传入其他版本实机导出的完整包，在独立临时目录验证旧 Java 与旧 Gson 的跨版本读写。
    public static void main(String[] args) throws IOException {
        for (String input : args) {
            Path root = Files.createTempDirectory("classic-title-");
            TitleMedia media = new TitleMedia(root.resolve("first"), null);
            TitleDocument imported = TitleArchive.read(Paths.get(input), media);
            Path target = root.resolve("roundtrip.areahints");
            TitleArchive.write(target, imported, media, Collections.emptySet());
            TitleMedia clean = new TitleMedia(root.resolve("second"), null);
            TitleDocument copy = TitleArchive.read(target, clean);
            if (!imported.json().equals(copy.json())) throw new AssertionError("跨版本往返损失工程字段");
            for (String id : TitleResources.files(imported)) {
                byte[] original = media.export(id);
                if (original == null || !Arrays.equals(original, clean.export(id)))
                    throw new AssertionError("跨版本往返损失原件 " + id);
            }
            System.out.println(imported.name + " " + TitleResources.files(imported) + " " + target);
        }
    }

    public static void run(Path game) throws IOException {
        // 经典加载器单独挑选资源。用游戏实际依赖的 Gson 回读全部内置预设并导出，防止只编进类。
        TitleMedia standalone = new TitleMedia(game.resolve("built-ins"), null);
        for (String id : TitlePresets.IDS) {
            TitleDocument preset = TitlePresets.read(id);
            Path archive = game.resolve(id + ".areahints");
            TitleArchive.write(archive, preset, standalone, Collections.emptySet());
            TitleDocument copy = TitleArchive.read(archive, standalone);
            if (!preset.project.sameAs(copy.project) || !TitleResources.files(copy).isEmpty())
                throw new AssertionError("预设回读损失图层或依赖本机文件 " + id);
        }
        ConfigData active = new ConfigData();
        active.setSoundLevel(.35f);
        active.setTitleFontId("旧版.ttf");
        active.setTitleImages(Collections.singletonList("水墨.png"));
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        TitleAudio.Track track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("minecraft:note.harp", 500));
        project.styles.get(0).audio.add(track);
        TitleProject.Layer main = project.styles.get(0).layers.get(0);
        main.scale = 1.15f;
        TitleAnimation animation = main.clips.get(0).animation;
        TitleAnimation.Key start = new TitleAnimation.Key(0, -12.5f);
        start.curve = TitleAnimation.Curve.BEZIER;
        animation.keys(TitleAnimation.Property.X).add(start);
        animation.keys(TitleAnimation.Property.X).add(new TitleAnimation.Key(300, 0));
        active.setTitleProject(project);
        TitleDocument doc = new TitleDocument("山河", new TitleDraft(active));
        Path file = game.resolve("山河.areahints");
        TitleArchive.write(file, doc, new TitleMedia(game.resolve("sender"), null), Collections.emptySet());
        TitleDocument imported = TitleArchive.read(file, new TitleMedia(game.resolve("receiver"), null));
        if (!doc.project.sameAs(imported.project) || !doc.font.equals(imported.font)
                || doc.volume != imported.volume || !doc.images.equals(imported.images))
            throw new AssertionError("分享包往返损失工程内容");
        artwork(game, active, project);
        interchange(game);
    }

    // 由各旧版实际使用的 XML 和 Gson 读写器检查独立透明度、曲线路径及 SVG 往返。
    private static void interchange(Path game) throws IOException {
        Path file = game.resolve("晨岬.svg");
        String source = "<svg viewBox='0 0 32 32'><defs><linearGradient id='sea'>"
                + "<stop offset='0' stop-color='#0ca' stop-opacity='.15'/><stop offset='1' stop-color='#dee'/>"
                + "</linearGradient></defs><path d='M2.25 3.5H28V28H2Z' fill='url(#sea)'/></svg>";
        Files.write(file, source.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        TitleArtwork art = TitleSvg.read(file, 0, 0);
        TitleMedia media = new TitleMedia(game.resolve("vectors"), null);
        Path exported = TitleSvg.write(media, "夕岬", art);
        if (!TitleArtwork.same(art, TitleSvg.read(exported, 0, 0))) throw new AssertionError("旧版 SVG 往返损失");
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        TitleProject.Layer image = new TitleProject.Layer(TitleProject.Source.IMAGE);
        image.art = art;
        project.styles.get(0).layers.add(image);
        if (project.toJson().get("version").getAsInt() != 17 || !project.sameAs(TitleProject.read(project.toJson())))
            throw new AssertionError("旧版工程损失透明度或矢量节点");
    }

    // 旧 Gson 也必须能在同一次往返中保留图片、动态剪贴的共享关系及蒙版修改前的像素。
    private static void artwork(Path game, ConfigData active, TitleProject project) throws IOException {
        TitleMedia source = new TitleMedia(game.resolve("paint-sender"), null);
        TitleMedia clean = new TitleMedia(game.resolve("paint-receiver"), null);
        BufferedImage pixels = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        pixels.setRGB(0, 0, 0xffffce57);
        pixels.setRGB(1, 0, 0xff8b4819);
        TitleArtwork art = new TitleArtwork(2, 1);
        TitleArtwork.Plane plane = new TitleArtwork.Plane();
        plane.source = source.store(pixels);
        art.layers.add(plane);
        art.history.add(art.copy());
        pixels.setRGB(0, 0, 0xffffffff);
        pixels.setRGB(1, 0, 0xff000000);
        plane.mask = source.store(pixels);
        TitleProject.Layer main = project.styles.get(0).layers.get(0);
        main.art = art;
        main.textureSpeed = -6.5f;
        TitleProject.Layer ornament = new TitleProject.Layer(TitleProject.Source.IMAGE);
        ornament.art = art;
        project.styles.get(0).layers.add(ornament);
        active.setTitleProject(project);
        TitleDocument doc = new TitleDocument("原稿", new TitleDraft(active));
        Path file = game.resolve("原稿.areahints");
        TitleArchive.write(file, doc, source, Collections.emptySet());
        TitleDocument copy = TitleArchive.read(file, clean);
        TitleProject.Style style = copy.project.styles.get(0);
        TitleArtwork image = style.layers.get(2).art;
        if (!project.sameAs(copy.project) || image == null || image != style.layers.get(0).art || image.missing(0, clean)
                || image.frame(0, clean).getRGB(0, 0) != 0xffffce57 || image.frame(0, clean).getRGB(1, 0) != 0
                || image.history.get(0).frame(0, clean).getRGB(1, 0) != 0xff8b4819)
            throw new AssertionError("旧版丢失共享原稿、蒙版或历史像素");
    }
}
