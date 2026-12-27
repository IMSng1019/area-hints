package areahint.titleeditor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 内置项目与本机工程使用同一格式。只读包内清单，浏览和载入都不向本机素材库写文件。 */
final class TitlePresets {
    static final List<String> IDS = Collections.unmodifiableList(Arrays.asList(
            "genshin", "star_rail", "zenless", "hollow_knight", "endfield",
            "elden_ring", "breath_of_the_wild", "nier", "sekiro", "tsushima", "genshin_danger"));

    private TitlePresets() {}

    static TitleDocument read(String id) throws IOException {
        if (!IDS.contains(id)) throw new IOException("未知预设");
        String path = "/assets/areas-hint/title-presets/" + id + ".json";
        try (InputStream in = TitlePresets.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException("缺少预设 " + id);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1;) {
                if (bytes.size() + n > 8 * 1024 * 1024) throw new IOException("预设过大");
                bytes.write(buf, 0, n);
            }
            TitleDocument doc = TitleDocument.read(TitleArchive.parse(bytes.toByteArray()));
            if (!TitleResources.files(doc).isEmpty()) throw new IOException("内置预设不能依赖本机文件");
            return doc;
        }
    }
}
