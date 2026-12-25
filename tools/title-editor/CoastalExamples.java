package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Motion;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleTimeline.Anchor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static areahint.titleeditor.TitleAnimation.Property.*;

/** 离线创作脚本，复用编辑器的画笔、组件插入、关键帧与导出。不会编入模组。 */
public final class CoastalExamples {
    private static final int SAND = 0xffffcc7a, FOAM = 0xfffff4ce, JADE = 0xff67dcca, DEEP = 0xff102335;
    private final TitleEditorPanel panel;
    private final TitleMedia media;
    private final List<Layer> layers = new ArrayList<>();
    private final TitleTiming time;
    private final Layer name;
    private final String title;

    private CoastalExamples(Path root, String title, int enter, int hold, int exit) {
        this.title = title;
        time = new TitleTiming(enter, hold, exit);
        media = new TitleMedia(root, null);
        ConfigData config = new ConfigData();
        config.setTitleStyle("simple");
        config.setTitleSize("medium_large");
        config.setSubtitleSize("small");
        config.setTitleFontId("minecraft");
        panel = new TitleEditorPanel(config, "Minecraft", false, key -> key);
        panel.draft().timing(time);
        name = text(Source.CURRENT, 1, 50, 25);
    }

    private Layer text(Source source, float size, int x, int y) {
        Layer layer = new Layer(source);
        layer.motion = Motion.FADE;
        layer.scale = size;
        layer.format.anchor = TitleFormat.Anchor.SCREEN;
        layer.format.pivotX = x;
        layer.format.pivotY = y;
        layer.format.padding = 10;
        layer.format.fit = TitleFormat.Fit.SHRINK;
        layer.format.ink = "#102335";
        layers.add(layer);
        return layer;
    }

    private static void link(Layer child, Layer parent, int x, int y, int dx, int dy) {
        child.format.anchor = TitleFormat.Anchor.LAYER;
        child.format.relative = parent;
        child.format.pivotX = x;
        child.format.pivotY = y;
        child.x = dx;
        child.y = dy;
    }

    private Layer subtitle(int gap, int delay) {
        Layer sub = text(Source.SUBTITLE, 1, 50, 50);
        sub.format.maxWidth = 266;
        sub.format.padding = 4;
        link(sub, name, 50, 100, 0, gap);
        arrive(sub, delay);
        return sub;
    }

    private static void keys(Layer layer, Property property, long... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            Key key = new Key(pairs[i], pairs[i + 1]);
            key.curve = TitleAnimation.Curve.EASE;
            layer.clips.get(0).animation.put(property, key);
        }
    }

    private void arrive(Layer layer, int delay) {
        keys(layer, OPACITY, delay, 0, time.enterMs(), 1);
    }

    // 展开与合拢共享一段停留平台，两个端点保留各自绑定，即使作者将停留设为零。
    private void phases(Layer layer, Property channel, float outside, float inside) {
        for (Anchor anchor : List.of(Anchor.START, Anchor.ENTER, Anchor.EXIT, Anchor.END)) {
            long ms = switch (anchor) {
                case START -> 0;
                case ENTER -> time.enterMs();
                case EXIT -> time.exitStartMs();
                case END -> time.totalMs();
                default -> throw new IllegalArgumentException();
            };
            Key key = new Key(ms, anchor == Anchor.START || anchor == Anchor.END ? outside : inside);
            key.curve = TitleAnimation.Curve.EASE;
            key.bind(time, anchor);
            layer.clips.get(0).animation.put(channel, key);
        }
    }

    private void open(Layer layer, Property channel) {
        phases(layer, channel, 0, 100);
    }

    private static TitlePaint canvas(TitleMedia media, int w, int h) {
        TitleArtwork art = new TitleArtwork(w, h);
        art.layers.add(new TitleArtwork.Plane());
        return new TitlePaint(art, media);
    }

    private static void stroke(TitlePaint p, int color, int... points) {
        p.color = color;
        p.begin(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) p.move(points[i], points[i + 1]);
        p.release();
    }

    private Layer picture(TitleArtwork art, int x, int y, int dx, int dy) {
        Layer image = new Layer(Source.IMAGE);
        image.art = art;
        image.motion = Motion.FADE;
        image.format.padding = 0;
        link(image, name, x, y, dx, dy);
        layers.add(0, image);
        return image;
    }

    private Layer strip(TitleArtwork art, int y, int dy, int margin, int minimum) {
        Layer layer = picture(art, 50, y, 0, dy);
        layer.format.fit = TitleFormat.Fit.MATCH_WIDTH;
        layer.format.padding = margin;
        layer.format.minWidth = minimum;
        return layer;
    }

    private void upper() {
        name.motion = Motion.INHERIT;
        name.format.pivotY = 17;
        name.format.spacing = 1;
        name.format.outline = 1;
        subtitle(5, 185);
    }

    private void pin() throws IOException {
        // 铜环里的双桅帆，背景和帆分层，跟随主行的左边界。
        TitlePaint p = canvas(media, 21, 21);
        p.tool = TitlePaint.Tool.ELLIPSE;
        stroke(p, SAND, 0, 0, 20, 20);
        p.tool = TitlePaint.Tool.FILL;
        stroke(p, DEEP, 10, 10);
        p.add("");
        p.tool = TitlePaint.Tool.PENCIL;
        stroke(p, JADE, 3, 13, 17, 13, 14, 15, 6, 15, 4, 13);
        stroke(p, FOAM, 10, 3, 10, 11, 5, 11, 10, 4);
        stroke(p, SAND, 12, 6, 16, 11, 12, 11, 12, 6);
        name.format.padding = 39;
        name.format.pivotY = 12;
        name.x = 12;
        picture(p.save(), 0, 50, -6, 0);
        keys(name, Y, 0, -9, time.enterMs(), 0);
    }

    private void crest() throws IOException {
        // 上下各一片同源的潮汐花结，首尾对称绘制。
        TitlePaint p = canvas(media, 131, 13);
        p.symmetryX = true;
        stroke(p, SAND, 0, 6, 38, 6, 51, 2, 60, 6, 65, 1);
        stroke(p, JADE, 16, 8, 45, 8, 50, 5, 56, 8, 61, 8, 65, 12);
        p.add("");
        stroke(p, FOAM, 4, 6, 7, 3, 10, 6, 7, 9, 4, 6);
        stroke(p, FOAM, 60, 6, 65, 11);
        stroke(p, FOAM, 63, 6, 65, 4, 65, 8, 63, 6);
        TitleArtwork motif = p.save();
        name.scale = 1.4f;
        name.format.padding = 30;
        name.format.spacing = 2;
        name.format.pivotY = 33;
        name.format.outline = 1;
        for (Layer border : List.of(strip(motif, 0, -5, 27, 135), strip(motif, 100, 5, 15, 103)))
            keys(border, APERTURE, 0, 6, 530, 100);
        arrive(name, 225);
        subtitle(22, 360);
    }

    private void line() throws IOException {
        TitlePaint p = canvas(media, 129, 3);
        p.symmetryX = true;
        for (int x = 0; x < 64; x += 8)
            stroke(p, (32 + x * 3) << 24 | 0xffdf99, x, 1, x + 7, 1);
        stroke(p, FOAM, 63, 1, 64, 0, 64, 2);
        name.format.pivotY = 48;
        name.format.padding = 21;
        name.scale = 1.35f;
        name.format.spacing = 1;
        name.format.background = 42;
        keys(strip(p.save(), 100, 2, 20, 117), APERTURE, 0, 5, time.enterMs(), 100);
    }

    private void block() {
        name.scale = 2.4f;
        name.format.fit = TitleFormat.Fit.AUTO;
        name.format.padding = 24;
        name.format.pivotY = 46;
        name.format.spacing = 1;
        name.format.outline = 2;
        keys(name, SCALE, 0, 1, time.enterMs(), 1);
        name.clips.get(0).animation.keys(SCALE).get(0).value = 1.16f;
    }

    private void band() throws IOException {
        TitlePaint p = canvas(media, 144, 34);
        p.tool = TitlePaint.Tool.GRADIENT;
        p.secondary = 0xef102335;
        stroke(p, 0xba123643, 0, 0, 73, 33);
        p.add("");
        p.tool = TitlePaint.Tool.PENCIL;
        p.symmetryY = p.symmetryX = true;
        stroke(p, SAND, 3, 2, 39, 2, 42, 4, 51, 4);
        stroke(p, JADE, 0, 7, 7, 0);
        stroke(p, FOAM, 48, 2, 58, 2);
        name.format.pivotY = 29;
        name.format.padding = 32;
        name.format.spacing = 1;
        open(strip(p.save(), 50, 0, 32, 145), APERTURE);
        open(name, APERTURE);
        open(subtitle(12, 110), APERTURE);
    }

    private void discover() {
        name.scale = 1.3f;
        name.format.pivotY = 31;
        name.format.spacing = 1;
        Layer caption = text(Source.TEXT, .53f, 50, 0);
        caption.text = "沿岸手记";
        caption.color = "#FFD896";
        caption.format.background = 77;
        caption.format.padding = 4;
        caption.format.spacing = 2;
        caption.decoration = true;
        link(caption, name, 50, 0, 0, -9);
        arrive(name, 135);
        keys(name, Y, 0, 5, time.enterMs(), 0);
        subtitle(5, 245);
    }

    private void corner() {
        name.format.pivotX = 100;
        name.format.pivotY = 100;
        name.format.padding = 16;
        name.format.maxWidth = 224;
        name.format.align = TitleFormat.Align.RIGHT;
        name.y = -48;
        name.scale = .82f;
        name.decoration = true;
        keys(name, X, 0, 12, time.enterMs(), 0);
        Layer region = text(Source.UP, .52f, 100, 100);
        region.format.align = TitleFormat.Align.RIGHT;
        region.format.padding = 16;
        region.format.maxWidth = 224;
        region.y = -69;
        keys(region, X, 0, 12, time.enterMs(), 0);
    }

    private void side() throws IOException {
        TitlePaint p = canvas(media, 126, 30);
        p.tool = TitlePaint.Tool.GRADIENT;
        p.secondary = 0x59112335;
        stroke(p, 0xef14283e, 2, 0, 125, 0);
        p.tool = TitlePaint.Tool.PENCIL;
        p.add("");
        stroke(p, JADE, 1, 1, 1, 28);
        stroke(p, FOAM, 3, 2, 3, 8);
        name.format.pivotX = 0;
        name.format.pivotY = 42;
        name.format.padding = 20;
        name.format.maxWidth = 238;
        name.format.align = TitleFormat.Align.LEFT;
        name.scale = .94f;
        strip(p.save(), 50, 0, 12, 0);
        phases(name, X, -18, 0);
    }

    private void foot() {
        name.format.pivotY = 100;
        name.y = -67;
        name.scale = .82f;
        name.format.spacing = 1;
        name.format.outline = 1;
        keys(name, Y, 0, 7, time.enterMs(), 0);
        Layer sub = subtitle(5, 130);
        sub.format.background = 58;
        sub.scale = .9f;
    }

    private void hud() throws IOException {
        TitlePaint p = canvas(media, 108, 26);
        p.tool = TitlePaint.Tool.FILL;
        stroke(p, 0xec14202c, 0, 0);
        p.tool = TitlePaint.Tool.PENCIL;
        p.add("");
        stroke(p, SAND, 0, 25, 107, 25);
        stroke(p, JADE, 0, 24, 12, 24, 17, 19);
        stroke(p, FOAM, 100, 1, 106, 1, 106, 6);
        name.format.pivotX = 0;
        name.format.pivotY = 3;
        name.format.padding = 18;
        name.format.maxWidth = 205;
        name.scale = .76f;
        open(strip(p.save(), 50, 0, 10, 0), REVEAL);
        open(name, REVEAL);
    }

    private void chapter() {
        name.format.vertical = true;
        name.format.pivotY = 50;
        name.format.spacing = 2;
        name.format.padding = 14;
        name.format.background = 74;
        name.scale = 1.4f;
        TitleUnits u = name.clips.get(0).animation.units;
        u.target = TitleUnits.Target.CHARACTER;
        u.durationMs = 340;
        u.y = 3;
        Layer sub = subtitle(0, 310);
        sub.format.vertical = true;
        sub.format.leading = 4;
        sub.format.padding = 12;
        link(sub, name, 100, 50, 21, 0);
    }

    private void export(Path file) throws IOException {
        TitleDraft draft = panel.draft();
        draft.style().layers.clear();
        panel.workspace.insert(layers, false);
        // 维度独立绑定，副字幕与上级在无普通域名时自然收起。
        TitleProject project = draft.project();
        TitleProject.Style dimension = draft.style().copy();
        for (Layer layer : dimension.layers) if (layer.source == Source.CURRENT) layer.source = Source.DIMENSION;
        project.styles.add(dimension);
        TitleProject.Rule rule = new TitleProject.Rule();
        rule.level = 0;
        rule.style = 1;
        project.rules.add(rule);
        if (file.getFileName().toString().startsWith("07-")) {
            TitleProject.Style first = draft.style().copy();
            for (Layer layer : first.layers) if (layer.source == Source.TEXT) layer.text = "初次抵达";
            project.styles.add(first);
            TitleProject.Rule visit = new TitleProject.Rule();
            visit.visit = TitleProject.Visit.FIRST;
            visit.style = 2;
            project.rules.add(visit);
        }
        TitleArchive.write(file, new TitleDocument(title, draft), media, Set.of());
    }

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory(Path.of(args[0]), "coast-");
        Path out = Path.of(args[1]);
        String[] ids = {"upper","pin","crest","line","block","band","discover","corner","side","foot","hud","chapter"};
        String[] names = {"潮上微光","双桅航标","珊瑚花结","潮平一线","破浪","海图横幅","沿岸手记","港角落款","侧舷标牌","晚渡字幕","舱号","竖卷潮声"};
        int[][] times = {{500,3000,300},{220,1900,240},{760,2300,550},{480,2400,460},
                {200,1600,420},{360,2000,260},{420,2100,340},{230,1450,240},
                {240,1800,210},{320,1800,300},{190,1500,180},{700,2300,650}};
        for (int i = 0; i < ids.length; i++) {
            int[] t = times[i];
            CoastalExamples editor = new CoastalExamples(root, names[i], t[0], t[1], t[2]);
            switch (i) {
                case 0 -> editor.upper();
                case 1 -> editor.pin();
                case 2 -> editor.crest();
                case 3 -> editor.line();
                case 4 -> editor.block();
                case 5 -> editor.band();
                case 6 -> editor.discover();
                case 7 -> editor.corner();
                case 8 -> editor.side();
                case 9 -> editor.foot();
                case 10 -> editor.hud();
                case 11 -> editor.chapter();
            }
            editor.export(out.resolve(String.format(java.util.Locale.ROOT, "%02d-%s.areahints", i + 1, ids[i])));
        }
    }
}
