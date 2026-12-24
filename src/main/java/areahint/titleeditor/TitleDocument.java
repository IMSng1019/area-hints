package areahint.titleeditor;

import areahint.data.ConfigData;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 本地文件和分享包共用白名单，工程身份、试播数据和世界内容均不写入。 */
final class TitleDocument {
    static final int MAX_IMAGES = 256;
    String name, font, soundEvent, titleSize, subtitleSize, titleStyle;
    float volume, pitch;
    boolean legacy;
    TitleProject project;
    final List<String> images = new ArrayList<>();

    private TitleDocument() {}

    TitleDocument(String name, TitleDraft draft) {
        if (!draft.canEditTiming()) throw new IllegalStateException("未知工程版本");
        this.name = name;
        font = draft.fontId().isEmpty() ? "minecraft" : draft.fontId();
        soundEvent = draft.soundEvent();
        titleSize = draft.titleSize();
        subtitleSize = draft.subtitleSize();
        titleStyle = draft.titleStyle();
        volume = draft.volume();
        pitch = draft.pitch();
        legacy = draft.legacy();
        project = draft.project().copy();
        images.addAll(draft.images);
    }

    TitleDocument copy() {
        TitleDocument copy = new TitleDocument();
        copy.name = name;
        copy.font = font;
        copy.soundEvent = soundEvent;
        copy.titleSize = titleSize;
        copy.subtitleSize = subtitleSize;
        copy.titleStyle = titleStyle;
        copy.volume = volume;
        copy.pitch = pitch;
        copy.legacy = legacy;
        copy.project = project.copy();
        copy.images.addAll(images);
        return copy;
    }

    // 工程名也会作为导出文件的主名，沿用素材名称对分隔符、设备名和数据流的约束。
    static boolean validName(String name) {
        return name != null && !name.isEmpty() && name.length() <= 80 && name.equals(name.trim())
                && !name.endsWith(".") && !name.contains("§") && TitleMedia.validId(name + ".png")
                && StandardCharsets.UTF_8.newEncoder().canEncode(name);
    }

    JsonObject json() {
        JsonObject out = new JsonObject();
        out.addProperty("schema", 1);
        out.addProperty("name", name);
        out.addProperty("font", font);
        out.addProperty("titleSize", titleSize);
        out.addProperty("subtitleSize", subtitleSize);
        out.addProperty("titleStyle", titleStyle);
        out.addProperty("soundEvent", soundEvent);
        out.addProperty("volume", volume);
        out.addProperty("pitch", pitch);
        out.addProperty("legacy", legacy);
        JsonArray files = new JsonArray();
        for (String id : images) files.add(new JsonPrimitive(id));
        out.add("images", files);
        out.add("project", project.toJson());
        return out;
    }

    static TitleDocument read(JsonElement raw) throws IOException {
        try {
            JsonObject data = raw.getAsJsonObject();
            if (!"1".equals(data.get("schema").getAsString())) throw new IOException("不支持的工程版本");
            TitleDocument doc = new TitleDocument();
            doc.name = data.get("name").getAsString();
            doc.font = data.get("font").getAsString();
            doc.titleSize = data.get("titleSize").getAsString();
            doc.subtitleSize = data.get("subtitleSize").getAsString();
            doc.titleStyle = data.get("titleStyle").getAsString();
            doc.soundEvent = data.get("soundEvent").getAsString();
            doc.volume = data.get("volume").getAsFloat();
            doc.pitch = data.get("pitch").getAsFloat();
            doc.legacy = data.get("legacy").getAsBoolean();
            doc.project = TitleProject.read(data.get("project"));
            if (doc.project == null || !validName(doc.name)
                    || !("minecraft".equals(doc.font) || file(doc.font, ".ttf"))
                    || !ConfigData.isValidStyleMode(doc.titleStyle) || !ConfigData.isValidSize(doc.titleSize)
                    || !ConfigData.isValidSubtitleSize(doc.subtitleSize)
                    || !(ConfigData.SOUND_EVENT_NONE.equals(doc.soundEvent) || TitleSound.validEvent(doc.soundEvent))
                    || doc.pitch != ConfigData.clampSoundPitch(doc.pitch)
                    || doc.volume != ConfigData.normalizeSoundLevel(doc.volume)) throw new IOException("跳字工程参数无效");
            JsonArray files = data.getAsJsonArray("images");
            if (files.size() > MAX_IMAGES) throw new IOException("图片过多");
            for (JsonElement image : files) {
                String id = image.getAsString();
                if (!file(id, ".png") || doc.images.contains(id)) throw new IOException("图片引用无效");
                doc.images.add(id);
            }
            // 旧的本地工程允许超过分享上限，继续保留其可读性。
            if (data.getAsJsonObject("project").has("artworks") && TitleResources.files(doc).size() > MAX_IMAGES)
                throw new IOException("工程引用过多");
            // 同版本也不能静默丢弃陌生字段。序列化后再比较，避免浮点提升时小数精度不同。
            JsonObject encoded = doc.json();
            if (!encoded.equals(raw) && !TitleArchive.parse(encoded.toString().getBytes(StandardCharsets.UTF_8)).equals(raw))
                throw new IOException("工程含不支持的字段");
            return doc;
        } catch (RuntimeException invalid) {
            throw new IOException("工程数据损坏", invalid);
        }
    }

    private static boolean file(String id, String suffix) {
        return TitleMedia.validId(id) && id.toLowerCase(Locale.ROOT).endsWith(suffix);
    }
}
