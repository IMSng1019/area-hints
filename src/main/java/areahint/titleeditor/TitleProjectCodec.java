package areahint.titleeditor;

import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleProject.*;
import areahint.titleeditor.TitleAnimation.*;
import areahint.titleeditor.TitleTimeline.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;

import static areahint.titleeditor.TitleTimeline.MAX_END_MS;
import static areahint.titleeditor.TitleTimeline.MAX_MS;

/** 显式读写工程字段，旧版 Gson 也能解析。不把试播状态或任何世界数据放入配置。 */
final class TitleProjectCodec {
    private TitleProjectCodec() {}

    private static JsonObject timing(TitleTiming value) {
        JsonObject phases = new JsonObject();
        phases.addProperty("enterMs", value.enterMs());
        phases.addProperty("holdMs", value.holdMs());
        phases.addProperty("exitMs", value.exitMs());
        return phases;
    }

    // 仅使用新排版或动画通道的工程要求第七版，包含暂未实例化的动效和组件。
    private static boolean needsVersion7(TitleProject p) {
        for (TitleAnimation animation : p.animations) if (!animation.channel(Property.APERTURE).isEmpty()) return true;
        for (Style style : p.styles) if (needsVersion7(style.layers)) return true;
        for (List<Layer> component : p.components) if (needsVersion7(component)) return true;
        return false;
    }

    private static boolean needsVersion7(List<Layer> layers) {
        for (Layer layer : layers) {
            if (layer.format.fit == TitleFormat.Fit.MATCH_WIDTH) return true;
            for (Clip clip : layer.clips) if (!clip.animation.channel(Property.APERTURE).isEmpty()) return true;
        }
        return false;
    }

    // 第八版仅用于绑定关键帧，未插入的组件、动效和音量包络同样参与版本判断。
    private static boolean needsVersion8(TitleProject p) {
        for (TitleAnimation animation : p.animations) if (animation.bound()) return true;
        for (Style style : p.styles) {
            if (hasBoundKeys(style.layers)) return true;
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip clip : track.clips) if (clip.time.animation.bound()) return true;
            }
        }
        for (List<Layer> component : p.components) if (hasBoundKeys(component)) return true;
        return false;
    }

    private static boolean hasBoundKeys(List<Layer> layers) {
        for (Layer layer : layers) {
            for (Clip clip : layer.clips) if (clip.animation.bound()) return true;
        }
        return false;
    }

    static JsonObject write(TitleProject p) {
        JsonObject out = new JsonObject();
        // 只改三段时长时继续写入 S1 格式。
        if (!p.advanced()) {
            out.addProperty("version", 1);
            out.add("timing", timing(p.timing()));
            return out;
        }
        // 仅使用等级规则、绑定或基础图层时保留第二版格式。
        // 以首次出现次序编号，保留跨样式与组件的共享关系，同像素的独立副本仍有各自的编号。
        List<TitleArtwork> art = new ArrayList<>();
        p.eachLayer(layer -> {
            if (layer.art != null && !art.contains(layer.art)) art.add(layer.art);
        });
        int extension = extensionVersion(p, art);
        boolean bound = extension > 0 || needsVersion8(p);
        boolean expanded = bound || needsVersion7(p);
        boolean audio = expanded || !art.isEmpty() || p.hasCustomSound();
        boolean typography = audio || p.usesTypography();
        boolean timeline = typography || p.usesTimeline();
        out.addProperty("version", extension > 0 ? extension : bound ? 8 : expanded ? 7
                : !art.isEmpty() ? 6 : audio ? 5 : typography ? 4 : timeline ? 3 : 2);
        if (expanded || !art.isEmpty()) {
            JsonArray originals = new JsonArray();
            for (TitleArtwork artwork : art) originals.add(artwork.json());
            out.add("artworks", originals);
        }
        if (audio) out.addProperty("legacySound", p.legacySound);
        if (typography) out.addProperty("legacyFont", p.legacyFont);
        out.addProperty("legacyLayout", p.legacyLayout);
        out.addProperty("mode", p.mode.name());
        out.addProperty("overlapMs", p.overlapMs);
        out.addProperty("limit", p.limit);
        out.addProperty("gap", p.gap);
        out.addProperty("columns", p.columns);
        JsonArray styles = new JsonArray();
        for (Style style : p.styles) {
            JsonObject item = new JsonObject();
            item.add("timing", timing(style.timing));
            if (style.scaleToScreen) item.addProperty("scaleToScreen", true);
            if (timeline) {
                item.addProperty("startMs", style.startMs);
                JsonArray markers = new JsonArray();
                for (Long marker : style.markers) markers.add(new JsonPrimitive(marker));
                item.add("markers", markers);
            }
            item.add("layers", layers(style.layers, timeline, art));
            if (audio) item.add("audio", tracks(style));
            styles.add(item);
        }
        out.add("styles", styles);
        if (timeline) {
            JsonArray components = new JsonArray();
            for (List<Layer> component : p.components) components.add(layers(component, true, art));
            out.add("components", components);
            JsonArray animations = new JsonArray();
            for (TitleAnimation animation : p.animations) animations.add(animation(animation));
            out.add("animations", animations);
        }
        JsonArray rules = new JsonArray();
        for (Rule rule : p.rules) {
            JsonObject row = new JsonObject();
            row.addProperty("level", rule.level);
            row.addProperty("style", rule.style);
            row.addProperty("visit", rule.visit.name());
            row.addProperty("subtitle", rule.subtitle.name());
            row.addProperty("surface", rule.surface.name());
            rules.add(row);
        }
        out.add("rules", rules);
        return out;
    }

    private static JsonArray layers(List<Layer> items, boolean timeline, List<TitleArtwork> art) {
        JsonArray layers = new JsonArray();
        for (Layer layer : items) {
            JsonObject row = new JsonObject();
            row.addProperty("source", layer.source.name());
            if (!layer.label.isEmpty()) row.addProperty("label", layer.label);
            if (layer.art != null) {
                row.addProperty("art", art.indexOf(layer.art));
                row.addProperty("textureSpeed", layer.textureSpeed);
            }
            row.addProperty("n", layer.n);
            row.addProperty("x", layer.x);
            row.addProperty("y", layer.y);
            row.addProperty("real", layer.real);
            row.addProperty("decoration", layer.decoration);
            row.addProperty("scale", layer.scale);
            if (layer.color != null) row.addProperty("color", layer.color);
            row.addProperty("text", layer.text);
            row.addProperty("motion", layer.motion.name());
            if (!layer.format.standard()) row.add("format", format(layer.format, items));
            if (timeline) {
                row.addProperty("group", layer.group);
                row.addProperty("locked", layer.locked);
                row.addProperty("hidden", layer.hidden);
                row.addProperty("solo", layer.solo);
                row.addProperty("floating", layer.floating);
                row.addProperty("rotation", layer.rotation);
                row.addProperty("stretch", layer.stretch);
                row.addProperty("opacity", layer.opacity);
                JsonArray clips = new JsonArray();
                for (Clip clip : layer.clips) {
                    clips.add(clip(clip, items));
                }
                row.add("clips", clips);
            }
            layers.add(row);
        }
        return layers;
    }

    private static JsonObject clip(Clip clip, List<Layer> layers) {
        JsonObject item = new JsonObject();
        if (clip.linked) item.addProperty("follow", clip.target == null ? -1 : layers.indexOf(clip.target));
        item.addProperty("anchor", clip.anchor.name());
        item.addProperty("offsetMs", clip.offsetMs);
        item.addProperty("ratio", clip.ratio);
        if (clip.timing != null) item.add("timing", timing(clip.timing));
        item.addProperty("durationMs", clip.durationMs);
        item.addProperty("headMs", clip.headMs);
        item.addProperty("tailMs", clip.tailMs);
        item.add("animation", animation(clip.animation));
        return item;
    }

    private static JsonArray tracks(Style style) {
        JsonArray tracks = new JsonArray();
        for (TitleAudio.Track track : style.audio) {
            JsonObject row = new JsonObject();
            if (!track.label.isEmpty()) row.addProperty("label", track.label);
            row.addProperty("locked", track.locked);
            row.addProperty("muted", track.muted);
            row.addProperty("solo", track.solo);
            row.addProperty("volume", track.volume);
            JsonArray clips = new JsonArray();
            for (TitleAudio.Clip segment : track.clips) {
                JsonObject item = clip(segment.time, style.layers);
                item.addProperty("id", segment.id);
                item.addProperty("pitch", segment.pitch);
                item.addProperty("volume", segment.volume);
                item.addProperty("muted", segment.muted);
                item.addProperty("fadeInMs", segment.fadeInMs);
                item.addProperty("fadeOutMs", segment.fadeOutMs);
                if (segment.fadeFrom >= 0) item.addProperty("fadeFrom", segment.fadeFrom);
                if (segment.fadeTo >= 0) item.addProperty("fadeTo", segment.fadeTo);
                clips.add(item);
            }
            row.add("clips", clips);
            tracks.add(row);
        }
        return tracks;
    }

    // 读写共用能力判定。原稿历史、组件和未启用样式中的高级功能同样需要保留。
    private static int extensionVersion(TitleProject project, List<TitleArtwork> art) {
        for (Style style : project.styles) if (style.scaleToScreen || needsVersion18(style.layers)) return 18;
        for (List<Layer> group : project.components) if (needsVersion18(group)) return 18;
        for (TitleArtwork original : art) if (original.hasCustomGeometry()) return 17;
        for (Style style : project.styles) for (Layer layer : style.layers) if (layer.format.ramp.advanced()) return 16;
        for (List<Layer> group : project.components) for (Layer layer : group) if (layer.format.ramp.advanced()) return 16;
        for (TitleArtwork original : art) if (original.hasAdvancedGradients()) return 16;
        if (TitleComponents.used(project)) return 15;
        for (TitleArtwork original : art) if (original.hasPathGroups()) return 14;
        for (Style style : project.styles) for (Layer layer : style.layers) if (layer.format.ramp.used()) return 13;
        for (List<Layer> group : project.components) for (Layer layer : group) if (layer.format.ramp.used()) return 13;
        for (TitleArtwork original : art) if (original.hasGradients()) return 13;
        for (TitleAnimation motion : project.animations) if (motion.colors()) return 12;
        for (Style style : project.styles) if (hasColors(style.layers)) return 12;
        for (List<Layer> component : project.components) if (hasColors(component)) return 12;
        if (TitleBackdrop.used(project)) return 11;
        for (TitleArtwork original : art) if (original.hasPaths()) return 10;
        return TitleFollow.used(project) ? 9 : 0;
    }

    private static boolean needsVersion18(List<Layer> layers) {
        for (Layer layer : layers)
            if (!layer.format.cpuBackground || TitleFontStore.SYSTEM_FACES.contains(layer.format.font)) return true;
        return false;
    }

    private static boolean hasColors(List<Layer> layers) {
        for (Layer layer : layers) for (Clip clip : layer.clips) if (clip.animation.colors()) return true;
        return false;
    }

    private static JsonObject animation(TitleAnimation animation) {
        JsonObject data = new JsonObject();
        if (!animation.units.empty()) data.add("units", units(animation.units));
        for (Property property : Property.values()) {
            JsonArray keys = new JsonArray();
            for (Key key : animation.channel(property)) {
                JsonObject item = new JsonObject();
                item.addProperty("ms", key.ms);
                if (key.anchor != Anchor.FIXED) {
                    item.addProperty("anchor", key.anchor.name());
                    item.addProperty("offsetMs", key.offsetMs);
                    item.addProperty("ratio", key.ratio);
                }
                if (property.color()) item.addProperty("value", TitleColor.hex((int) key.value, false));
                else item.addProperty("value", key.value);
                writeCurve(item, key);
                keys.add(item);
            }
            if (keys.size() != 0) data.add(property.name(), keys);
        }
        JsonArray effects = new JsonArray();
        for (Effect effect : animation.effects) {
            JsonObject item = new JsonObject();
            item.addProperty("kind", effect.kind.name());
            item.addProperty("amount", effect.amount);
            item.addProperty("enabled", effect.enabled);
            effects.add(item);
        }
        data.add("effects", effects);
        return data;
    }

    static TitleProject read(JsonElement raw) {
        if (raw == null || !raw.isJsonObject()) return null;
        JsonObject data = raw.getAsJsonObject();
        try {
            int version = integer(data, "version", 1, 18);
            if (version == 1) return new TitleProject(readTiming(data));
            List<TitleArtwork> art = new ArrayList<>();
            if (version >= 6) {
                for (JsonElement item : array(data, "artworks", TitleDocument.MAX_IMAGES))
                    art.add(TitleArtwork.read(item.getAsJsonObject(), true));
                if (version == 6 && art.isEmpty()) return null;
            }
            TitleProject p = new TitleProject(TitleTiming.DEFAULT);
            if (version >= 5) p.legacySound = flag(data, "legacySound");
            if (version >= 4) p.legacyFont = flag(data, "legacyFont");
            p.legacyLayout = flag(data, "legacyLayout");
            p.mode = Mode.valueOf(string(data, "mode"));
            p.overlapMs = integer(data, "overlapMs", 0, 10000);
            p.limit = integer(data, "limit", 1, 12);
            p.gap = integer(data, "gap", 0, 100);
            p.columns = flag(data, "columns");
            p.styles.clear();
            for (JsonElement value : array(data, "styles", TitleProject.MAX_STYLES)) {
                JsonObject item = value.getAsJsonObject();
                Style style = new Style();
                style.timing = readTiming(item);
                if (item.has("scaleToScreen")) style.scaleToScreen = flag(item, "scaleToScreen");
                if (version >= 3) {
                    style.startMs = integer(item, "startMs", 0, MAX_MS);
                    for (JsonElement marker : array(item, "markers", TitleTimeline.MAX_MARKERS)) {
                        if (!marker.isJsonPrimitive() || !marker.getAsJsonPrimitive().isNumber()) return null;
                        long ms = Long.parseLong(marker.getAsString());
                        if (ms < 0 || ms > MAX_END_MS || style.markers.contains(ms)) return null;
                        style.markers.add(ms);
                    }
                }
                style.layers.clear();
                readLayers(array(item, "layers", TitleProject.MAX_LAYERS), version, style.layers, art);
                if (version >= 5) readTracks(item, style);
                p.styles.add(style);
            }
            if (p.styles.isEmpty()) return null;
            if (version >= 3) {
                for (JsonElement item : array(data, "components", TitleProject.MAX_LIBRARY)) {
                    JsonArray rows = item.getAsJsonArray();
                    if (rows.size() == 0 || rows.size() > TitleProject.MAX_LAYERS) return null;
                    List<Layer> layers = new ArrayList<>();
                    readLayers(rows, version, layers, art);
                    p.components.add(layers);
                }
                for (JsonElement item : array(data, "animations", TitleProject.MAX_LIBRARY)) {
                    p.animations.add(readAnimation(item.getAsJsonObject()));
                }
            }
            for (JsonElement value : array(data, "rules", TitleProject.MAX_RULES)) {
                JsonObject row = value.getAsJsonObject();
                Rule rule = new Rule();
                rule.level = integer(row, "level", -1, Integer.MAX_VALUE);
                rule.style = integer(row, "style", 0, p.styles.size() - 1);
                rule.visit = Visit.valueOf(string(row, "visit"));
                rule.subtitle = Filter.valueOf(string(row, "subtitle"));
                rule.surface = Filter.valueOf(string(row, "surface"));
                p.rules.add(rule);
            }
            if (TitleComponents.used(p)) {
                if (!TitleComponents.valid(p)) return null;
                TitleComponents.wire(p);
            }
            int extension = extensionVersion(p, art);
            if (!art.isEmpty()) {
                p.eachLayer(layer -> art.remove(layer.art));
                if (!art.isEmpty()) return null;
            }
            if (extension > 0) return version == extension ? p : null;
            if (needsVersion8(p)) return version == 8 ? p : null;
            return version < 8 && (version == 7) == needsVersion7(p) ? p : null;
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            // ConfigData 仍持有未识别原文，禁止用半份工程覆盖。
            return null;
        }
    }

    private static void readTracks(JsonObject styleData, Style style) {
        for (JsonElement raw : array(styleData, "audio", TitleAudio.MAX_TRACKS)) {
            JsonObject row = raw.getAsJsonObject();
            TitleAudio.Track track = new TitleAudio.Track();
            track.label = trackLabel(row);
            track.locked = flag(row, "locked");
            track.muted = flag(row, "muted");
            track.solo = flag(row, "solo");
            track.volume = decimal(row, "volume", 0, 1);
            for (JsonElement segment : array(row, "clips", TitleTimeline.MAX_CLIPS)) {
                JsonObject item = segment.getAsJsonObject();
                String id = string(item, "id");
                if (!TitleMedia.validAudio(id) && !TitleSound.validEvent(id)) throw new IllegalArgumentException("id");
                Clip time = readClip(item);
                readTarget(item, time, style.layers);
                if (time.timing == null || time.timing.enterMs() != 0 || time.timing.exitMs() != 0
                        || !time.animation.effects.isEmpty() || !time.animation.units.empty())
                    throw new IllegalArgumentException("audio");
                for (Property property : Property.values()) {
                    if (property != Property.OPACITY && !time.animation.channel(property).isEmpty())
                        throw new IllegalArgumentException("volume");
                }
                TitleAudio.Clip clip = new TitleAudio.Clip(id, time.timing.totalMs());
                clip.time = time;
                clip.volume = decimal(item, "volume", 0, 1);
                clip.pitch = decimal(item, "pitch", .5f, 2);
                clip.muted = flag(item, "muted");
                clip.fadeInMs = integer(item, "fadeInMs", 0, TitleAudio.MAX_SOURCE_MS);
                clip.fadeOutMs = integer(item, "fadeOutMs", 0, TitleAudio.MAX_SOURCE_MS);
                int end = (int) time.timing.totalMs();
                if (item.has("fadeFrom")) clip.fadeFrom = integer(item, "fadeFrom", 0, end);
                if (item.has("fadeTo")) clip.fadeTo = integer(item, "fadeTo", 0, end);
                track.clips.add(clip);
            }
            style.audio.add(track);
        }
    }

    private static String trackLabel(JsonObject row) {
        if (!row.has("label")) return "";
        String label = string(row, "label");
        if (!TitleProject.validTrackLabel(label)) throw new IllegalArgumentException("label");
        return label;
    }

    private static Layer readLayer(JsonObject row, boolean timeline) {
        Layer layer = new Layer(Source.valueOf(string(row, "source")));
        layer.label = trackLabel(row);
        layer.n = integer(row, "n", 1, Integer.MAX_VALUE);
        layer.x = integer(row, "x", -4096, 4096);
        layer.y = integer(row, "y", -4096, 4096);
        layer.real = flag(row, "real");
        layer.decoration = flag(row, "decoration");
        layer.scale = number(row, "scale").getAsFloat();
        if (!(layer.scale >= 0.1f && layer.scale <= 10f)) throw new IllegalArgumentException("scale");
        if (row.has("color")) {
            layer.color = string(row, "color");
            if (!layer.color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("color");
        }
        layer.text = string(row, "text");
        if (layer.text.codePointCount(0, layer.text.length()) > 128) throw new IllegalArgumentException("text");
        layer.motion = Motion.valueOf(string(row, "motion"));
        if (timeline) {
            layer.group = integer(row, "group", 0, Integer.MAX_VALUE);
            layer.locked = flag(row, "locked");
            layer.hidden = flag(row, "hidden");
            layer.solo = flag(row, "solo");
            layer.floating = flag(row, "floating");
            layer.rotation = decimal(row, "rotation", -36000, 36000);
            layer.stretch = decimal(row, "stretch", .1f, 10);
            layer.opacity = decimal(row, "opacity", 0, 1);
            layer.clips.clear();
            for (JsonElement item : array(row, "clips", TitleTimeline.MAX_CLIPS)) {
                layer.clips.add(readClip(item.getAsJsonObject()));
            }
        }
        return layer;
    }

    private static Clip readClip(JsonObject item) {
        Clip clip = new Clip();
        clip.anchor = Anchor.valueOf(string(item, "anchor"));
        clip.offsetMs = integer(item, "offsetMs", -MAX_END_MS, MAX_END_MS);
        clip.ratio = number(item, "ratio").getAsDouble();
        if (!(clip.ratio >= 0 && clip.ratio <= 1)) throw new IllegalArgumentException("ratio");
        if (item.has("timing")) clip.timing = readTiming(item);
        clip.durationMs = integer(item, "durationMs", 0, MAX_MS);
        clip.headMs = number(item, "headMs").getAsDouble();
        clip.tailMs = number(item, "tailMs").getAsDouble();
        // 裁切与变速必须有明确的源时长，且不能越过源素材的头尾。
        if (!(clip.headMs >= 0 && clip.tailMs >= 0 && clip.durationMs + clip.headMs + clip.tailMs <= MAX_MS + 1e-6)) {
            throw new IllegalArgumentException("trim");
        }
        if (clip.durationMs == 0) {
            if (clip.headMs != 0 || clip.tailMs != 0) throw new IllegalArgumentException("durationMs");
        } else if (clip.timing == null || clip.timing.totalMs() == 0) {
            throw new IllegalArgumentException("timing");
        }
        if (!item.has("animation")) throw new IllegalArgumentException("animation");
        clip.animation = readAnimation(item.get("animation").getAsJsonObject());
        return clip;
    }

    private static TitleAnimation readAnimation(JsonObject data) {
        TitleAnimation animation = new TitleAnimation();
        if (data.has("units")) animation.units = readUnits(data.get("units").getAsJsonObject());
        for (Property property : Property.values()) {
            if (!data.has(property.name())) continue;
            List<Key> keys = animation.keys(property);
            for (JsonElement item : array(data, property.name(), TitleAnimation.MAX_KEYS)) {
                JsonObject row = item.getAsJsonObject();
                long ms = integer(row, "ms", 0, MAX_MS);
                Key key = new Key(ms, property.color() ? TitleColor.parse(string(row, "value"), false) & 0xffffff
                        : decimal(row, "value", property.min, property.max));
                if (row.has("anchor") || row.has("offsetMs") || row.has("ratio")) {
                    key.anchor = Anchor.valueOf(string(row, "anchor"));
                    key.offsetMs = integer(row, "offsetMs", -MAX_MS, MAX_MS);
                    key.ratio = number(row, "ratio").getAsDouble();
                    if (key.anchor == Anchor.FIXED || !(key.ratio >= 0 && key.ratio <= 1)
                            || key.anchor != Anchor.RATIO && key.ratio != 0) throw new IllegalArgumentException("anchor");
                }
                // 同一原始毫秒允许不同绑定。拒绝乱序或完全相同的时间定义。
                for (int i = keys.size() - 1; i >= 0 && keys.get(i).ms >= ms; i--) {
                    if (keys.get(i).ms > ms || keys.get(i).sameTime(key)) throw new IllegalArgumentException("ms");
                }
                readCurve(row, key);
                keys.add(key);
            }
        }
        for (JsonElement item : array(data, "effects", TitleAnimation.MAX_EFFECTS)) {
            JsonObject row = item.getAsJsonObject();
            Effect effect = new Effect(Kind.valueOf(string(row, "kind")));
            effect.enabled = flag(row, "enabled");
            effect.amount = decimal(row, "amount", -10, 10);
            animation.effects.add(effect);
        }
        return animation;
    }

    private static void writeCurve(JsonObject row, Key key) {
        row.addProperty("curve", key.curve.name());
        row.addProperty("x1", key.x1);
        row.addProperty("y1", key.y1);
        row.addProperty("x2", key.x2);
        row.addProperty("y2", key.y2);
    }

    private static void readCurve(JsonObject row, Key key) {
        key.curve = Curve.valueOf(string(row, "curve"));
        key.x1 = decimal(row, "x1", 0, 1);
        key.y1 = decimal(row, "y1", -2, 3);
        key.x2 = decimal(row, "x2", 0, 1);
        key.y2 = decimal(row, "y2", -2, 3);
    }

    // 只保存相对选择器和一条单元曲线。字形、行数、批次和实测时长全部留在运行时。
    private static JsonObject units(TitleUnits u) {
        JsonObject row = new JsonObject();
        row.addProperty("target", u.target.name());
        row.addProperty("order", u.order.name());
        row.addProperty("pace", u.pace.name());
        row.addProperty("from", u.from);
        row.addProperty("to", u.to);
        row.addProperty("center", u.center);
        row.addProperty("seed", u.seed);
        row.addProperty("durationMs", u.durationMs);
        row.addProperty("intervalMs", u.intervalMs);
        row.addProperty("spaces", u.spaces);
        row.addProperty("separators", u.separators);
        row.addProperty("x", u.x);
        row.addProperty("y", u.y);
        row.addProperty("scale", u.scale);
        row.addProperty("rotation", u.rotation);
        row.addProperty("opacity", u.opacity);
        writeCurve(row, u.curve);
        return row;
    }

    private static TitleUnits readUnits(JsonObject row) {
        TitleUnits u = new TitleUnits();
        u.target = TitleUnits.Target.valueOf(string(row, "target"));
        u.order = TitleUnits.Order.valueOf(string(row, "order"));
        u.pace = TitleUnits.Pace.valueOf(string(row, "pace"));
        u.from = integer(row, "from", 0, 100);
        u.to = integer(row, "to", u.from, 100);
        u.center = integer(row, "center", 0, 100);
        u.seed = integer(row, "seed", 0, Integer.MAX_VALUE);
        u.durationMs = integer(row, "durationMs", 0, (int) TitleTiming.MAX_PHASE_MS);
        u.intervalMs = integer(row, "intervalMs", 0, (int) TitleTiming.MAX_PHASE_MS);
        u.spaces = flag(row, "spaces");
        u.separators = flag(row, "separators");
        u.x = decimal(row, "x", Property.X.min, Property.X.max);
        u.y = decimal(row, "y", Property.Y.min, Property.Y.max);
        u.scale = decimal(row, "scale", Property.SCALE.min, Property.SCALE.max);
        u.rotation = decimal(row, "rotation", Property.ROTATION.min, Property.ROTATION.max);
        u.opacity = decimal(row, "opacity", 0, 1);
        readCurve(row, u.curve);
        return u;
    }

    private static JsonObject format(TitleFormat f, List<Layer> layers) {
        JsonObject row = new JsonObject();
        row.addProperty("font", f.font);
        row.addProperty("ink", f.ink);
        row.addProperty("gradient", f.gradient);
        if (f.ramp.used()) row.add("ramp", TitleGradientCodec.write(f.ramp, false));
        row.addProperty("align", f.align.name());
        row.addProperty("fit", f.fit.name());
        row.addProperty("anchor", f.anchor.name());
        if (f.anchor == TitleFormat.Anchor.LAYER) row.addProperty("relative", layers.indexOf(f.relative));
        row.addProperty("vertical", f.vertical);
        row.addProperty("shadow", f.shadow);
        row.addProperty("spacing", f.spacing);
        row.addProperty("leading", f.leading);
        row.addProperty("minWidth", f.minWidth);
        row.addProperty("maxWidth", f.maxWidth);
        row.addProperty("padding", f.padding);
        row.addProperty("outline", f.outline);
        row.addProperty("glow", f.glow);
        row.addProperty("background", f.background);
        if (!f.cpuBackground) row.addProperty("cpuBackground", false);
        row.addProperty("pivotX", f.pivotX);
        row.addProperty("pivotY", f.pivotY);
        if (f.backdrop.used()) row.add("backdrop", TitleBackdropCodec.write(f.backdrop, layers));
        return row;
    }

    private static void readLayers(JsonArray rows, int version, List<Layer> layers, List<TitleArtwork> art) {
        for (JsonElement value : rows) {
            JsonObject row = value.getAsJsonObject();
            Layer layer = readLayer(row, version >= 3);
            if (row.has("art")) {
                layer.art = art.get(integer(row, "art", 0, art.size() - 1));
                layer.textureSpeed = decimal(row, "textureSpeed", -4096, 4096);
            } else if (layer.source == Source.IMAGE || row.has("textureSpeed")) throw new IllegalArgumentException("art");
            layers.add(layer);
        }
        if (version < 3) return;
        // 先读全体，再解析向前和向后的引用，最后校验闭环。
        for (int i = 0; i < layers.size(); i++) {
            JsonObject row = rows.get(i).getAsJsonObject();
            Layer layer = layers.get(i);
            if (version >= 4 && row.has("format")) readFormat(row.get("format").getAsJsonObject(), layer.format, layers);
            for (int j = 0; j < layer.clips.size(); j++) {
                readTarget(row.getAsJsonArray("clips").get(j).getAsJsonObject(), layer.clips.get(j), layers);
            }
        }
        for (Layer layer : layers) {
            layer.format.backdrop.validate(layer, layers);
            for (Clip clip : layer.clips) {
                if (clip.linked && clip.target != null && !TitleFollow.accepts(layers, layer, clip.target))
                    throw new IllegalArgumentException("follow");
            }
            if (layer.format.fit == TitleFormat.Fit.MATCH_WIDTH && layer.source != Source.IMAGE)
                throw new IllegalArgumentException("fit");
            if ((layer.format.anchor == TitleFormat.Anchor.LAYER || layer.format.anchor == TitleFormat.Anchor.GROUP)
                    && !TitleFormat.accepts(layers, layer, TitleFormat.parent(layers, layer)))
                throw new IllegalArgumentException("relative");
        }
    }

    private static void readTarget(JsonObject row, Clip clip, List<Layer> layers) {
        if (!row.has("follow")) return;
        int index = integer(row, "follow", -1, layers.size() - 1);
        clip.linked = true;
        clip.target = index < 0 ? null : layers.get(index);
    }

    private static void readFormat(JsonObject row, TitleFormat f, List<Layer> layers) {
        f.font = string(row, "font");
        if (!TitleFontStore.validId(f.font) && !TitleFontStore.SYSTEM_FACES.contains(f.font))
            throw new IllegalArgumentException("font");
        f.ink = string(row, "ink");
        f.gradient = string(row, "gradient");
        if (row.has("ramp")) f.ramp = TitleGradientCodec.read(row.getAsJsonObject("ramp"), false);
        if (!f.ink.matches("#[0-9a-fA-F]{6}") || !f.gradient.isEmpty() && !f.gradient.matches("#[0-9a-fA-F]{6}"))
            throw new IllegalArgumentException("color");
        f.align = TitleFormat.Align.valueOf(string(row, "align"));
        f.fit = TitleFormat.Fit.valueOf(string(row, "fit"));
        f.anchor = TitleFormat.Anchor.valueOf(string(row, "anchor"));
        if (f.anchor == TitleFormat.Anchor.LAYER) f.relative = layers.get(integer(row, "relative", 0, layers.size() - 1));
        f.vertical = flag(row, "vertical");
        f.shadow = flag(row, "shadow");
        f.spacing = integer(row, "spacing", -8, 128);
        f.leading = integer(row, "leading", -8, 128);
        f.minWidth = integer(row, "minWidth", 0, 4096);
        f.maxWidth = integer(row, "maxWidth", 0, 4096);
        if (f.maxWidth > 0 && f.maxWidth < f.minWidth) throw new IllegalArgumentException("maxWidth");
        f.padding = integer(row, "padding", 0, 256);
        f.outline = integer(row, "outline", 0, 8);
        f.glow = integer(row, "glow", 0, 8);
        f.background = integer(row, "background", 0, 100);
        if (row.has("cpuBackground")) f.cpuBackground = flag(row, "cpuBackground");
        f.pivotX = integer(row, "pivotX", 0, 100);
        f.pivotY = integer(row, "pivotY", 0, 100);
        if (row.has("backdrop")) f.backdrop = TitleBackdropCodec.read(row.getAsJsonObject("backdrop"), layers);
    }

    private static float decimal(JsonObject data, String key, float min, float max) {
        float value = number(data, key).getAsFloat();
        if (!(value >= min && value <= max)) throw new IllegalArgumentException(key);
        return value;
    }

    private static TitleTiming readTiming(JsonObject data) {
        JsonElement value = data.get("timing");
        if (value == null) throw new IllegalArgumentException("timing");
        JsonObject t = value.getAsJsonObject();
        int max = (int) TitleTiming.MAX_PHASE_MS;
        return new TitleTiming(integer(t, "enterMs", 0, max), integer(t, "holdMs", 0, max), integer(t, "exitMs", 0, max));
    }

    static JsonArray array(JsonObject data, String key, int max) {
        JsonElement e = data.get(key);
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() > max) throw new IllegalArgumentException(key);
        return e.getAsJsonArray();
    }

    private static JsonPrimitive primitive(JsonObject data, String key) {
        JsonElement e = data.get(key);
        if (e == null || !e.isJsonPrimitive()) throw new IllegalArgumentException(key);
        return e.getAsJsonPrimitive();
    }

    static boolean flag(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isBoolean()) throw new IllegalArgumentException(key);
        return value.getAsBoolean();
    }

    static String string(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isString()) throw new IllegalArgumentException(key);
        return value.getAsString();
    }

    private static JsonPrimitive number(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isNumber()) throw new IllegalArgumentException(key);
        return value;
    }

    static int integer(JsonObject data, String key, int min, int max) {
        int value = Integer.parseInt(number(data, key).getAsString());
        if (value < min || value > max) throw new IllegalArgumentException(key);
        return value;
    }
}
