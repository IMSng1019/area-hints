package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import com.sun.management.ThreadMXBean;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** 离线比较相同播放快照的 CPU 准备开销。记录颜色图集页版本变化，绘制回调不访问 GPU。 */
public final class TitleFrameBench implements TitleLayout.Painter {
    private final TitleSprites sprites = new TitleSprites(path -> null);
    private final TitleMedia media;
    private final TitleSequence sequence = new TitleSequence();
    private final int[] revisions = new int[TitleFont.SLOTS];
    private final boolean linked;
    private int uploads, images, glyphs;
    private long checksum;

    private TitleFrameBench(Path output, boolean chain, boolean linked) throws IOException {
        this.linked = linked;
        media = new TitleMedia(Files.createTempDirectory(output, "frame-"), null);
        TitleProject project = new TitleProject(new TitleTiming(500, 60000, 300));
        project.mode = TitleProject.Mode.PARALLEL;
        TitleProject.Style style = project.styles.get(0);
        style.layers.clear();
        TitleArtwork[] art = new TitleArtwork[8];
        for (int i = 0; i < art.length; i++) {
            art[i] = new TitleArtwork(96, 24);
            art[i].frames = 2;
            for (int frame = 0; frame < 2; frame++) {
                BufferedImage image = new BufferedImage(96, 24, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < 24; y++) for (int x = 0; x < 96; x++)
                    image.setRGB(x, y, 0xff000000 | ((x + 24 * frame) << 16) | (y << 8) | i);
                TitleArtwork.Plane layer = new TitleArtwork.Plane();
                layer.frame = frame;
                layer.source = media.store(image);
                art[i].layers.add(layer);
            }
        }
        if (linked) {
            // 八个底层定义和八个包装组件，文字使用满额色标与动态起色，四路并行的可见负载与旧场景一致。
            for (TitleArtwork image : art) {
                Layer picture = new Layer(Source.IMAGE);
                picture.art = image;
                Layer title = new Layer(Source.CURRENT);
                title.format.gradient = "#68DAFF";
                TitleAnimation animation = title.clips.get(0).animation;
                animation.units.target = TitleUnits.Target.CHARACTER;
                animation.put(TitleAnimation.Property.COLOR, new TitleAnimation.Key(0, 0xff9955));
                animation.put(TitleAnimation.Property.COLOR, new TitleAnimation.Key(60000, 0xff6688));
                for (int j = 1; j <= TitleGradient.LIMIT; j++)
                    title.format.ramp.add(j * 660, 0xffffe88d - j * 0x030100);
                project.components.add(Arrays.asList(title, picture));
            }
            for (int i = 0; i < art.length; i++)
                project.components.add(List.of(TitleComponents.instance(project, i)));
        }
        for (int i = 0; i < (linked ? 64 : 128); i++) {
            Layer layer = linked ? TitleComponents.instance(project, art.length + i % art.length)
                    : new Layer(i % 2 == 0 ? Source.CURRENT : Source.IMAGE);
            if (layer.source == Source.IMAGE) layer.art = art[(i / 2) % art.length];
            if (layer.source == Source.CURRENT) layer.clips.get(0).animation.units.target = TitleUnits.Target.CHARACTER;
            layer.rotation = (i % 9) - 4;
            layer.y = 1;
            if (i > 0) {
                layer.format.anchor = TitleFormat.Anchor.LAYER;
                layer.format.relative = style.layers.get(chain ? i - 1 : 0);
            }
            style.layers.add(layer);
        }
        if (linked && !TitleComponents.valid(project)) throw new AssertionError("组件超出预算");
        for (int i = 0; i < 4; i++) {
            TitleContext.Node node = new TitleContext.Node("海峡 Côte 서울 " + i, 1, null, null, null, null, null);
            sequence.trigger(project, TitleContext.create("world", null, null, "simple", node, k -> null),
                    TitleProject.Visit.FIRST, 0);
        }
    }

    public TitleMedia media() { return media; }
    public TitleSprites sprites() { return sprites; }
    public List<String> wrap(String s, int width, float size) { throw new AssertionError(); }
    public float width(String s) { return s.charAt(0) > 128 ? 9 : 6; }
    public void decoration(float x, float y, float w, float alpha) { throw new AssertionError(); }
    public void line(List<Part> parts, float x, float y, float size, float alpha, long ms) {
        glyphs++;
        checksum += Math.round(x + y);
        if (linked) checksum += parts.get(0).color.hashCode();
    }
    public void sprite(TitleFont.Glyph g, float x, float y, float size, float alpha, boolean shadow) {
        if (revisions[g.page.slot] != g.page.revision()) {
            revisions[g.page.slot] = g.page.revision();
            uploads++;
        }
        images++;
        checksum += g.page.pixels()[g.v * TitleFont.SIDE + g.u] + Math.round(x + y);
    }
    private void frame(int index) {
        images = glyphs = 0;
        TitleLayout.draw(sequence.frames(1000 + index % 500 * 100L), 720, 450, 2, 1, 9, this);
        if (images != 256 || glyphs != 3072) throw new AssertionError(images + "/" + glyphs);
    }
    public static void main(String[] args) throws IOException {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        boolean linked = args.length > 1 && args[1].equals("--linked");
        for (boolean chain : new boolean[]{false, true}) {
            TitleFrameBench bench = new TitleFrameBench(Path.of(args[0]), chain, linked);
            long start = System.nanoTime();
            bench.frame(0);
            long cold = System.nanoTime() - start;
            for (int i = 0; i < 300; i++) bench.frame(i);
            bench.uploads = 0;
            long[] times = new long[1000];
            long before = bean.getThreadAllocatedBytes(tid);
            for (int i = 0; i < times.length; i++) {
                start = System.nanoTime();
                bench.frame(i);
                times[i] = System.nanoTime() - start;
            }
            long bytes = bean.getThreadAllocatedBytes(tid) - before;
            Arrays.sort(times);
            System.out.printf(Locale.ROOT,
                    "%s cold=%.2fms p50=%.3fms p95=%.3fms alloc=%dB rev=%.2f checksum=%d%n",
                    (linked ? "linked-" : "") + (chain ? "chain" : "wide"), cold / 1e6, times[499] / 1e6, times[949] / 1e6,
                    bytes / times.length, bench.uploads / (double) times.length, bench.checksum);
        }
    }
}
