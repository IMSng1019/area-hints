package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static areahint.titleeditor.TitleAnimation.Property.*;

/** 离线生成随模组分发的普通工程。没有专用渲染器，全部图形均可双击回到原稿修改。 */
public final class GamePresets {
    private static final String SANS = "system:sans", BOLD = "system:sans_bold";
    private static final String SERIF = "system:serif", BOOK = "system:serif_bold";
    private static final Path ART = Path.of("tools/title-editor/ornaments");
    private final TitleDocument doc;
    private final Style style;
    private final Layer title, sub;

    private GamePresets(String name, int enter, int hold, int exit) {
        ConfigData config = new ConfigData();
        config.setTitleFontId("minecraft");
        config.setTitleStyle("simple");
        config.setTitleSize("medium_large");
        config.setSubtitleSize("small");
        doc = new TitleDocument(name, new TitleDraft(config));
        style = doc.project.styles.get(0);
        style.scaleToScreen = true;
        style.timing = new TitleTiming(enter, hold, exit);
        // 主行沿用「公共标题」绑定，在简洁模式下显示联合域名或真实名，进入维度也有文字。
        title = style.layers.get(0);
        sub = style.layers.get(1);
        text(title, BOLD, 1, 0, "#FFFFFF");
        text(sub, SANS, 1, 0, "#FFFFFF");
        sub.format.maxWidth = 278;
        screen(title, 50, 20, 8);
        link(sub, title, 50, 100, 0, 1);
    }

    private static void text(Layer layer, String font, float size, int spacing, String color) {
        layer.motion = TitleProject.Motion.FADE;
        layer.scale = size;
        layer.color = color;
        layer.format.font = font;
        layer.format.fit = TitleFormat.Fit.SHRINK;
        layer.format.spacing = spacing;
        layer.format.leading = 1;
        layer.format.cpuBackground = false;
        layer.format.shadow = false;
        layer.format.ink = "#111622";
    }

    private static void screen(Layer layer, int x, int y, int pad) {
        layer.format.anchor = TitleFormat.Anchor.SCREEN;
        layer.format.relative = null;
        layer.format.pivotX = x;
        layer.format.pivotY = y;
        layer.format.padding = pad;
    }

    private static void link(Layer layer, Layer reference, int x, int y, int dx, int dy) {
        layer.format.anchor = TitleFormat.Anchor.LAYER;
        layer.format.relative = reference;
        layer.format.pivotX = x;
        layer.format.pivotY = y;
        layer.x = dx;
        layer.y = dy;
    }

    private Layer image(String file, float scale) throws IOException {
        Layer layer = new Layer(Source.IMAGE);
        layer.art = TitleSvg.read(ART.resolve(file + ".svg"), 0, 0);
        layer.scale = scale;
        layer.motion = TitleProject.Motion.FADE;
        layer.format.padding = 0;
        style.layers.add(0, layer);
        return layer;
    }

    private Layer behind(String file, float scale, Layer target, int padX, int padY, int min, int ends) throws IOException {
        Layer layer = image(file, scale);
        TitleBackdrop box = layer.format.backdrop;
        box.union = true;
        box.targets.add(target);
        box.padding[0] = box.padding[2] = padX;
        box.padding[1] = box.padding[3] = padY;
        layer.format.minWidth = min;
        if (ends > 0) {
            box.nineSlice = true;
            box.slice[0] = box.slice[2] = ends;
        }
        return layer;
    }

    private static void point(Layer layer, Property channel, Key key, Curve curve) {
        key.curve = curve;
        layer.clips.get(0).animation.put(channel, key);
    }

    private static void stroke(Layer layer, float width) {
        point(layer, OUTLINE, new Key(0, width), Curve.LINEAR);
    }

    private void at(Layer layer, Property channel, long ms, float value, Anchor anchor, Curve curve) {
        Key key = new Key(ms, value);
        key.bind(style.timing, anchor);
        point(layer, channel, key, curve);
    }

    // 所有退场点跟随停留时长，手动拉长停留不会提前收线、裁字或淡出。
    private void phases(Layer layer, Property channel, float start, float hold, float end) {
        at(layer, channel, 0, start, Anchor.START, Curve.BEZIER);
        at(layer, channel, style.timing.enterMs(), hold, Anchor.ENTER, Curve.EASE);
        at(layer, channel, style.timing.exitStartMs(), hold, Anchor.EXIT, Curve.EASE);
        at(layer, channel, style.timing.totalMs(), end, Anchor.END, Curve.LINEAR);
    }

    private void fade(Layer layer, int delay) {
        // 延迟相对入场结束定位，缩短到零时两个点同时落在起点，按顺序保留完全可见的帧。
        at(layer, OPACITY, delay, 0, Anchor.ENTER, Curve.EASE);
        at(layer, OPACITY, style.timing.enterMs(), 1, Anchor.ENTER, Curve.EASE);
    }

    private static void letters(Layer layer, TitleUnits.Order order, int duration, float y, float scale) {
        var u = layer.clips.get(0).animation.units;
        u.target = TitleUnits.Target.CHARACTER;
        u.order = order;
        u.durationMs = duration;
        u.y = y;
        u.scale = scale;
        u.curve.curve = Curve.BEZIER;
    }

    private static GamePresets genshin(boolean danger) {
        var p = new GamePresets(danger ? "原神 · 高危险度" : "原神", 500, 3000, 350);
        String color = danger ? "#FF613D" : "#FFFEF9";
        text(p.title, BOLD, .91f, 0, color);
        text(p.sub, BOLD, .85f, 0, color);
        screen(p.title, 50, 18, 7);
        stroke(p.title, .32f);
        stroke(p.sub, .21f);
        p.fade(p.sub, 100);
        p.phases(p.title, Y, 0, 0, -8);
        return p;
    }

    private static GamePresets starRail() throws IOException {
        var p = new GamePresets("崩坏：星穹铁道", 300, 2200, 300);
        text(p.title, BOLD, .65f, 0, "#FAFCFF");
        text(p.sub, SANS, .86f, 0, "#F8FCFF");
        screen(p.title, 50, 6, 12);
        p.title.x = 4;
        stroke(p.title, .33f);
        stroke(p.sub, .22f);
        Layer pin = p.image("pin", .2f);
        link(pin, p.title, 0, 50, -2, 0);
        p.phases(p.title, Y, -6, 0, -3);
        p.fade(p.sub, 90);
        return p;
    }

    private static GamePresets zenless() throws IOException {
        var p = new GamePresets("绝区零", 430, 2100, 240);
        text(p.title, "system:italic", 1.6f, 0, "#FFFAEC");
        text(p.sub, "system:italic", 1.1f, 0, "#0B1930");
        screen(p.title, 50, 25, 6);
        p.title.format.minWidth = 86;
        p.title.format.maxWidth = 278;
        p.title.rotation = -4;
        p.title.format.ink = "#0B1930";
        stroke(p.title, .68f);
        Layer sign = p.behind("street", .32f, p.title, 23, 13, 143, 136);
        sign.rotation = p.title.rotation;
        p.sub.format.minWidth = 52;
        p.sub.format.maxWidth = 227;
        p.sub.y = 5;
        p.sub.x = 12;
        Layer tape = p.behind("tape", .25f, p.sub, 11, 2, 74, 48);
        p.style.layers.remove(tape);
        p.style.layers.add(p.style.layers.indexOf(p.sub), tape);
        // 街牌与标题一起急停。联合底纹自动跟随标题，因此只给标题添加位移轨。
        p.phases(p.title, X, -72, 0, 48);
        p.at(p.title, X, 200, 4, Anchor.ENTER, Curve.EASE);
        p.phases(p.sub, X, 40, 0, 30);
        p.fade(p.sub, 145);
        p.fade(tape, 120);
        p.phases(sign, REVEAL, 0, 100, 100);
        return p;
    }

    private static GamePresets hollowKnight() throws IOException {
        var p = new GamePresets("空洞骑士", 2600, 2200, 950);
        text(p.title, BOOK, 1.36f, 2, "#FAFBFF");
        text(p.sub, BOOK, 1.16f, 2, "#ECF0FB");
        screen(p.title, 50, 22, 10);
        p.title.format.maxWidth = 357;
        p.sub.y = 2;
        stroke(p.title, .38f);
        stroke(p.sub, .31f);
        p.fade(p.title, 630);
        p.fade(p.sub, 855);
        Layer upper = p.image("wings", .25f);
        Layer lower = p.image("pendant", .3f);
        link(upper, p.title, 50, 0, 0, -5);
        link(lower, p.sub, 50, 100, 0, 5);
        for (Layer ornament : List.of(upper, lower)) {
            // 花饰先铺开，主副行在其后慢慢提亮。首访片段中标题整体保持原位。
            p.at(ornament, OPACITY, 620, 0, Anchor.ENTER, Curve.EASE);
            p.at(ornament, OPACITY, 1550, 1, Anchor.ENTER, Curve.LINEAR);
            p.at(ornament, APERTURE, 615, 0, Anchor.ENTER, Curve.BEZIER);
            p.at(ornament, APERTURE, 1630, 100, Anchor.ENTER, Curve.LINEAR);
        }

        // 回访用无饰角标。无副字幕的首访则把下花饰直接挂在主行下，维度也使用此规则。
        Style repeat = new Style();
        repeat.scaleToScreen = true;
        repeat.timing = new TitleTiming(750, 2200, 700);
        Layer small = repeat.layers.get(0), note = repeat.layers.get(1);
        text(small, BOOK, 1.02f, 2, "#FAFBFF");
        text(note, BOOK, .95f, 2, "#EDF0FA");
        screen(small, 0, 87, 14);
        small.format.minWidth = 136;
        small.format.maxWidth = 278;
        note.format.maxWidth = 154;
        link(note, small, 50, 100, 0, 2);
        stroke(small, .37f);
        stroke(note, .27f);
        p.variant(repeat, TitleProject.Visit.RETURN, TitleProject.Filter.ANY);
        Style solo = p.style.copy();
        Layer drop = solo.layers.get(p.style.layers.indexOf(lower));
        Layer main = solo.layers.get(p.style.layers.indexOf(p.title));
        link(drop, main, 50, 100, 0, 5);
        p.variant(solo, TitleProject.Visit.ANY, TitleProject.Filter.NO);
        return p;
    }

    private void variant(Style value, TitleProject.Visit visit, TitleProject.Filter subtitle) {
        TitleProject.Rule rule = new TitleProject.Rule();
        rule.visit = visit;
        rule.subtitle = subtitle;
        rule.style = doc.project.styles.size();
        doc.project.styles.add(value);
        doc.project.rules.add(rule);
    }

    private static GamePresets endfield() {
        var p = new GamePresets("明日方舟：终末地", 500, 2350, 480);
        text(p.title, BOLD, 4.32f, 2, "#FFFEFD");
        text(p.sub, BOLD, 1.22f, 1, "#FFFFFF");
        screen(p.title, 50, 41, 12);
        p.title.format.ink = p.title.color;
        p.title.format.maxWidth = 398;
        stroke(p.title, .72f);
        stroke(p.sub, .35f);
        p.sub.y = 6;
        p.phases(p.title, SCALE, 1.09f, 1, 1);
        p.phases(p.title, BLUR, 2.4f, 0, .8f);
        p.fade(p.sub, 230);
        return p;
    }

    private static GamePresets eldenRing() throws IOException {
        var p = new GamePresets("艾尔登法环", 750, 2600, 850);
        text(p.title, BOOK, 1.13f, 0, "#F1EDE6");
        text(p.sub, SERIF, 1.15f, 1, "#E2DECD");
        screen(p.title, 50, 50, 14);
        p.title.format.maxWidth = 320;
        p.sub.y = 4;
        stroke(p.title, .48f);
        stroke(p.sub, .35f);
        Layer line = p.image("horizon", .22f);
        link(line, p.title, 50, 100, 0, 0);
        line.format.fit = TitleFormat.Fit.MATCH_WIDTH;
        line.format.minWidth = 204;
        line.format.padding = 18;
        p.phases(line, APERTURE, 0, 100, 100);
        p.fade(p.sub, 235);
        for (Layer layer : p.style.layers) {
            // 静止退场，不沿用默认的上移。
            p.at(layer, OPACITY, p.style.timing.exitStartMs(), 1, Anchor.EXIT, Curve.EASE);
            p.at(layer, OPACITY, p.style.timing.totalMs(), 0, Anchor.END, Curve.LINEAR);
        }
        return p;
    }

    // 副行固定栏宽并从主行同侧边缘向内排，换行后只向下增长。
    private void corner(boolean right, int gap) {
        int width = 252;
        sub.format.minWidth = sub.format.maxWidth = width;
        link(sub, title, right ? 100 : 0, 100, right ? -width : width, gap);
        title.format.align = sub.format.align = right ? TitleFormat.Align.RIGHT : TitleFormat.Align.LEFT;
    }

    private static GamePresets wild() {
        var p = new GamePresets("塞尔达传说 旷野之息", 690, 2450, 720);
        text(p.title, BOOK, 1.35f, 0, "#FFFDE4");
        text(p.sub, SERIF, 1, 1, "#FFF9C9");
        screen(p.title, 0, 95, 21);
        p.corner(false, 2);
        p.title.format.maxWidth = 303;
        p.title.y = 1;
        p.title.format.glow = 2;
        stroke(p.title, .4f);
        stroke(p.sub, .25f);
        letters(p.title, TitleUnits.Order.FORWARD, 470, 0, 1);
        p.phases(p.title, BLUR, 2, 0, 1.5f);
        p.fade(p.sub, 190);
        return p;
    }

    private static GamePresets nier() throws IOException {
        var p = new GamePresets("尼尔：机械纪元", 520, 2500, 420);
        text(p.title, SANS, .83f, 2, "#FFFDE5");
        text(p.sub, SANS, .92f, 1, "#F9F5DC");
        screen(p.title, 100, 80, 30);
        p.corner(true, 6);
        p.title.format.maxWidth = 272;
        stroke(p.title, .28f);
        stroke(p.sub, .25f);
        Layer rule = p.image("terminal", .25f);
        link(rule, p.title, 50, 100, -6, 0);
        rule.format.fit = TitleFormat.Fit.MATCH_WIDTH;
        rule.format.padding = 7;
        rule.format.backdrop.nineSlice = true;
        rule.format.backdrop.slice[0] = 27;
        rule.format.backdrop.slice[2] = 14;
        p.phases(rule, REVEAL, 0, 100, 0);
        letters(p.title, TitleUnits.Order.FORWARD, 170, 0, 1);
        p.fade(p.sub, 180);
        return p;
    }

    private static GamePresets sekiro() throws IOException {
        var p = new GamePresets("只狼：影逝二度", 610, 2400, 630);
        text(p.title, BOOK, 1.18f, 1, "#ECE9E2");
        text(p.sub, SERIF, 1.1f, 0, "#E5DDD4");
        screen(p.title, 50, 45, 6);
        p.title.format.maxWidth = 248;
        p.sub.y = 6;
        stroke(p.sub, .38f);
        Layer brush = p.behind("brush", .4f, p.title, 45, 7, 204, 110);
        p.phases(brush, REVEAL, 0, 100, 100);
        p.fade(p.title, 125);
        p.fade(p.sub, 260);
        return p;
    }

    private static GamePresets tsushima() throws IOException {
        var p = new GamePresets("对马岛之魂", 570, 2600, 430);
        text(p.title, SANS, .71f, 1, "#FFFFFF");
        text(p.sub, BOLD, .83f, 0, "#FFFDF3");
        screen(p.title, 50, 23, 5);
        p.title.format.maxWidth = 204;
        p.sub.y = 10;
        p.sub.format.maxWidth = 246;
        stroke(p.title, .31f);
        Layer left = p.image("lozenge", .25f), right = left.copy();
        p.style.layers.add(0, right);
        link(left, p.title, 0, 50, -7, 0);
        link(right, p.title, 100, 50, 7, 0);
        left.rotation = 180;
        p.phases(left, REVEAL, 0, 100, 0);
        p.phases(right, REVEAL, 0, 100, 0);
        Layer bar = p.behind("vermilion", .25f, p.sub, 8, 3, 60, 34);
        p.fade(p.sub, 220);
        p.phases(bar, APERTURE, 0, 100, 0);
        return p;
    }

    // 生成时回读一次，确保资源与玩家从 .areahints 取出的 project.json 等价。
    public static void main(String[] args) throws IOException {
        Path folder = Files.createDirectories(Path.of(args[0]));
        for (String id : TitlePresets.IDS) {
            GamePresets preset = switch (id) {
                case "genshin", "genshin_danger" -> genshin(id.endsWith("_danger"));
                case "star_rail" -> starRail();
                case "zenless" -> zenless();
                case "hollow_knight" -> hollowKnight();
                case "endfield" -> endfield();
                case "elden_ring" -> eldenRing();
                case "breath_of_the_wild" -> wild();
                case "nier" -> nier();
                case "sekiro" -> sekiro();
                case "tsushima" -> tsushima();
                default -> throw new IllegalArgumentException(id);
            };
            String json = preset.doc.json().toString();
            TitleDocument copy = TitleDocument.read(TitleArchive.parse(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            if (!TitleResources.files(copy).isEmpty()) throw new IOException(id);
            Files.writeString(folder.resolve(id + ".json"), json + "\n");
            System.out.println(id + " " + json.length());
        }
    }
}
