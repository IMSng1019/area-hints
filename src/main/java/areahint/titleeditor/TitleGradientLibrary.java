package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 收藏的是当前色带快照，不带域名、文字、路径或动画绑定。载入时再适配目标的颜色通道。 */
final class TitleGradientLibrary {
    static final int LIMIT = 64;
    private static final int MAX_BYTES = 192 * 1024;
    private final Path file;
    private boolean readOnly;
    private List<Entry> saved = new ArrayList<>();

    static final class Entry {
        final int start, end;
        final TitleGradient ramp;

        Entry(int start, int end, TitleGradient ramp) {
            this.start = start;
            this.end = end;
            this.ramp = ramp.copy();
        }

        boolean same(Entry that) {
            return start == that.start && end == that.end && ramp.sameAs(that.ramp);
        }

        private JsonObject write() {
            JsonObject out = new JsonObject();
            out.addProperty("start", TitleColor.hex(start, true));
            out.addProperty("end", TitleColor.hex(end, true));
            if (ramp.used()) out.add("ramp", TitleGradientCodec.write(ramp, true));
            return out;
        }

        private static Entry read(JsonObject item) {
            int start = TitleColor.parse(TitleProjectCodec.string(item, "start"), true);
            int end = TitleColor.parse(TitleProjectCodec.string(item, "end"), true);
            TitleGradient ramp = item.has("ramp") ? TitleGradientCodec.read(item.getAsJsonObject("ramp"), true)
                    : new TitleGradient();
            return new Entry(start, end, ramp);
        }
    }

    private static Entry palette(int... colors) {
        TitleGradient gradient = new TitleGradient();
        for (int i = 1; i < colors.length - 1; i++)
            gradient.add(i * TitleGradient.SCALE / (colors.length - 1), 0xff000000 | colors[i]);
        return new Entry(0xff000000 | colors[0], 0xff000000 | colors[colors.length - 1], gradient);
    }

    // 亮暗对照和相邻色搭配均保留中间色标，方便直接从模板继续改。
    static final List<Entry> BUILTINS = Arrays.asList(
            palette(0xff9955, 0xfff3ac, 0x62daff), palette(0x4994ff, 0xb3fcff, 0xffffff),
            palette(0xc47638, 0xffec96, 0xfff9d9, 0xe2ad50, 0xffe188), palette(0xff6655, 0xffaf4a, 0xffefad),
            palette(0xb6ff8d, 0x74efc7, 0x3dbbc2), palette(0x9088ff, 0xf8a7ff, 0xffd4bb),
            palette(0x99b4cc, 0xfaffff, 0x849ab5, 0xedf7ff), palette(0xff7292, 0xffd6bc, 0xffa189),
            palette(0x4b577d, 0x7486ad, 0xb6c7dd, 0xf4f6ff), palette(0x1e2736, 0x6e7885, 0xe7e9ee),
            palette(0xff6969, 0xffc26b, 0xffed89, 0x8df0a0, 0x72cfff, 0x9c8cff, 0xe496ff),
            palette(0xffdd82, 0xffd599, 0xff9f72, 0xe87170, 0x8c609a));

    TitleGradientLibrary(Path directory) {
        file = directory == null ? null : directory.resolve("title-gradients.json");
        if (file == null || Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES)
                throw new IOException();
            JsonObject data = TitleArchive.parse(Files.readAllBytes(file));
            int version = TitleProjectCodec.integer(data, "version", 1, 2);
            for (JsonElement element : TitleProjectCodec.array(data, "gradients", LIMIT)) {
                Entry entry = Entry.read(element.getAsJsonObject());
                if (index(entry) >= 0 || version == 1 && entry.ramp.advanced()) throw new IOException();
                saved.add(entry);
            }
        } catch (IOException | RuntimeException invalid) {
            saved.clear();
            readOnly = true;
        }
    }

    List<Entry> saved() { return saved; }

    int index(Entry entry) {
        for (int i = 0; i < saved.size(); i++) if (saved.get(i).same(entry)) return i;
        return -1;
    }

    void toggle(Entry entry) throws IOException {
        if (readOnly) throw new IOException("无法读取原渐变库");
        List<Entry> next = new ArrayList<>(saved);
        int i = index(entry);
        if (i >= 0) next.remove(i);
        else {
            if (next.size() >= LIMIT) throw new IOException("渐变收藏已满");
            next.add(0, entry);
        }
        if (file != null) {
            JsonObject data = new JsonObject();
            data.addProperty("version", next.stream().anyMatch(item -> item.ramp.advanced()) ? 2 : 1);
            JsonArray list = new JsonArray();
            for (Entry item : next) list.add(item.write());
            data.add("gradients", list);
            TitleSwatches.write(file, data);
        }
        saved = next;
    }
}
