package areahint.titleeditor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

/** 对同一个 SVG 在不同游戏 Java 上做真实的解析、项目序列化和重导出，所有结果进入独立测试目录。 */
public final class TitleVectorProbe {
    private TitleVectorProbe() {}

    public static void main(String[] args) throws Exception {
        Path file = Paths.get(args[0]);
        Path output = Files.createTempDirectory(Paths.get(args[1]), "svg-");
        TitleMedia media = new TitleMedia(output, null);
        TitleArtwork source = TitleSvg.read(file, 0, 0);
        Path result = TitleSvg.write(media, "vector", TitleSvgWriter.visible(source, 0, -1, -1));
        if (!TitleArtwork.same(source, TitleSvg.read(result, 0, 0))) throw new AssertionError("SVG 往返丢失数据");
        if (args.length > 2) {
            TitleDocument doc = TitleArchive.read(Paths.get(args[2]), media);
            if (!TitleArtwork.same(source, doc.project.styles.get(0).layers.get(2).art))
                throw new AssertionError("与游戏生成的画稿不同");
            Path packageFile = output.resolve("roundtrip.areahints");
            TitleArchive.write(packageFile, doc, media, Collections.emptySet());
            if (!doc.project.sameAs(TitleArchive.read(packageFile, media).project))
                throw new AssertionError("工程往返丢失数据");
        }
        System.out.println(result.toAbsolutePath());
    }
}
