package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import java.awt.geom.AffineTransform;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;

/** SVG 只用于主动导入和导出。工程始终保存数值节点，不随包分发输入 XML。 */
final class TitleSvg {
    static final int MAX_BYTES = 2 * 1024 * 1024;

    private TitleSvg() {}

    static boolean accepts(Path path) {
        return path != null && path.getFileName() != null
                && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".svg");
    }

    static String error(Exception failure) {
        String id = failure.getMessage();
        if ("svg_mixed".equals(id) || "svg_limit".equals(id) || "svg_empty".equals(id)
                || "svg_unsupported".equals(id) || "svg_bounds".equals(id) || "bad_name".equals(id)) return id;
        return "svg_invalid";
    }

    static TitleArtwork read(Path file, int width, int height) throws IOException {
        if (!accepts(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("svg_invalid");
        if (Files.size(file) > MAX_BYTES) throw new IOException("svg_limit");
        byte[] bytes = TitleMedia.readLocal(file, MAX_BYTES);
        TitleSvgXml xml = TitleSvgXml.read(bytes);
        TitleArtwork exact = original(xml.metadata(), bytes);
        if (exact == null) return new TitleSvgReader(xml, width, height).read();
        if (width == 0 || width == exact.width && height == exact.height) return exact;
        return fit(exact, width, height);
    }

    private static TitleArtwork original(String text, byte[] bytes) {
        if (text.isEmpty()) return null;
        try {
            TitleArtwork art = TitleArtwork.read(TitleArchive.parse(text.getBytes(StandardCharsets.UTF_8)), false);
            // 允许 Windows 文本工具转换换行或加 BOM，只有图形及其它内容都未改变时才恢复原参数。
            String xml = new String(bytes, StandardCharsets.UTF_8);
            if (xml.startsWith("\ufeff")) xml = xml.substring(1);
            if (xml.replace("\r\n", "\n").trim().equals(TitleSvgWriter.encode(art).trim())) return art;
        } catch (RuntimeException | IOException ignored) {
            // 无效或过期的扩展数据不能引入任何引用，继续按普通 SVG 校验可见内容。
        }
        return null;
    }

    private static TitleArtwork fit(TitleArtwork original, int width, int height) {
        TitleArtwork art = new TitleArtwork(width, height);
        AffineTransform transform = TitleSvgReader.fit(original.width, original.height, width, height);
        double scale = transform.getScaleX();
        for (Plane layer : original.layers) {
            layer.x = (int) Math.round(layer.x * scale);
            layer.y = (int) Math.round(layer.y * scale);
            if (Math.abs(layer.x) > 4096 || Math.abs(layer.y) > 4096) throw TitleSvgReader.limit();
            for (int i = 0; i < layer.count(); i++) {
                TitlePath path = layer.path(i);
                TitlePath mapped = TitleSvgPath.map(path.geometry(), transform, art);
                path.nodes.clear();
                path.nodes.addAll(mapped.nodes);
                if (path.size > 0) path.strokeWidth(path.strokeWidth() * scale);
                TitleGradientAxis axis = path.axis;
                if (axis != null) {
                    AffineTransform m = new AffineTransform(transform);
                    m.concatenate(new AffineTransform(axis.a, axis.b, axis.c, axis.d, axis.x, axis.y));
                    path.axis = new TitleGradientAxis(m, axis.spread);
                }
            }
            art.layers.add(layer);
        }
        return art;
    }

    static Path write(TitleMedia media, String name, TitleArtwork art) throws IOException {
        if (name.toLowerCase(Locale.ROOT).endsWith(".svg")) name = name.substring(0, name.length() - 4);
        if (!TitleDocument.validName(name)) throw new IllegalArgumentException("bad_name");
        byte[] data = TitleSvgWriter.encode(art).getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES) throw TitleSvgReader.limit();
        TitleSvgXml.read(data);
        Path folder = media.exports();
        Files.createDirectories(folder);
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("project_write_error");
        Path temp = Files.createTempFile(folder, "vector-", ".tmp");
        try {
            Files.write(temp, data);
            for (int i = 1; i <= 10000; i++) {
                Path target = folder.resolve(name + (i == 1 ? "" : "-" + i) + ".svg");
                try { return Files.move(temp, target); }
                catch (FileAlreadyExistsException taken) { /* 同名时换一个编号，不能替换原件。 */ }
            }
            throw new IOException("project_write_error");
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
