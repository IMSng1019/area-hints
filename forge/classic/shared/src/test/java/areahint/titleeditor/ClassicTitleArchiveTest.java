package areahint.titleeditor;

import areahint.data.ConfigData;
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
    }
}
