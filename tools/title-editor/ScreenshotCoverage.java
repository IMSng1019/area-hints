package areahint.titleeditor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;

/** 离线复测本地 HUD 截图。标注颜色只在此工具中读取，不参与候选生成。 */
public final class ScreenshotCoverage {
    private static final class Stats {
        int files, full, partial, missed, textFull, singleText, candidates, extraText, distinctSubtitle;
        long marked, covered, area, frame;
        double maxBox;

        void add(int pixels, int inside, int text, int single, int boxes, int extra, int separate, int union, int size, int largest) {
            files++;
            if (inside == pixels) full++;
            else if (inside > 0) partial++;
            else missed++;
            if (text == pixels) textFull++;
            singleText += single;
            marked += pixels;
            covered += inside;
            candidates += boxes;
            extraText += extra;
            distinctSubtitle += separate;
            area += union;
            frame += size;
            maxBox = Math.max(maxBox, 100.0 * largest / size);
        }

        void print(String name) {
            System.out.printf(Locale.ROOT, "%s %d %d/%d/%d %d %d %d/%d %.3f%% %.3f%% %d %d %d%n",
                    name, files, full, partial, missed, textFull, singleText, covered, marked, 100.0 * area / frame,
                    maxBox, candidates, extraText, distinctSubtitle);
        }
    }

    private static final Map<String, Stats> families = new TreeMap<>();
    private static final Stats total = new Stats();

    // 与 PlayerTextProbe.gallery 相同，每个颜色通道最多相差 8。
    private static boolean matches(int rgb, int color) {
        for (int shift = 0; shift <= 16; shift += 8)
            if (Math.abs((rgb >> shift & 255) - (color >> shift & 255)) > 8) return false;
        return true;
    }

    private static void inspect(Path file, boolean verbose) throws Exception {
        String name = file.getFileName().toString();
        String family = name.split("-")[1];
        BufferedImage image = ImageIO.read(file.toFile());
        TitleSeparation shot = new TitleSeparation(image);
        int w = image.getWidth(), h = image.getHeight(), size = w * h;
        int[] data = image.getRGB(0, 0, w, h, null, 0, w);
        BitSet main = new BitSet(size), sub = new BitSet(size), boxes = new BitSet(size), text = new BitSet(size);
        for (int i = 0; i < size; i++) {
            if (matches(data[i], 0x55ffff)) main.set(i);
            if (matches(data[i], 0xff55ff)) sub.set(i);
        }
        if (main.isEmpty()) throw new IllegalStateException("缺少主行标注");
        int largest = 0, extra = 0, separate = 0, single = 0;
        if (verbose) System.out.print(name + " ");
        for (TitleSeparation.Part part : shot.parts) {
            Rectangle b = part.box;
            largest = Math.max(largest, b.width * b.height);
            BitSet one = new BitSet(size);
            for (int y = b.y; y < b.y + b.height; y++) one.set(y * w + b.x, y * w + b.x + b.width);
            boxes.or(one);
            if (part.kind == TitleSeparation.Kind.TEXT) {
                text.or(one);
                if (!one.intersects(main) && !one.intersects(sub)) extra++;
                BitSet remaining = (BitSet) main.clone();
                remaining.andNot(one);
                if (remaining.isEmpty() && !one.intersects(sub)) single = 1;
                if (!sub.isEmpty() && !one.intersects(main)) {
                    remaining = (BitSet) sub.clone();
                    remaining.andNot(one);
                    if (remaining.isEmpty()) separate = 1;
                }
            }
            if (verbose) System.out.printf("%s%s(%d,%d,%d,%d)%s ", part.kind, part.color(),
                    b.x, b.y, b.width, b.height, one.intersects(main) ? "*" : one.intersects(sub) ? "+" : "");
        }
        int union = boxes.cardinality();
        boxes.and(main);
        text.and(main);
        if (verbose) System.out.printf(" %d/%d%n", boxes.cardinality(), main.cardinality());
        for (Stats stats : new Stats[]{total, families.computeIfAbsent(family, ignored -> new Stats())})
            stats.add(main.cardinality(), boxes.cardinality(), text.cardinality(), single, shot.parts.size(),
                    extra, separate, union, size, largest);
    }

    public static void main(String[] args) throws Exception {
        boolean verbose = false;
        for (String arg : args) {
            if ("--verbose".equals(arg)) { verbose = true; continue; }
            try (var paths = Files.walk(Path.of(arg))) {
                for (Path file : paths.filter(p -> p.getFileName().toString()
                        .matches("hud-\\w+-\\w+-(local|variant)-[\\da-f]+\\.png")).sorted().toList())
                    inspect(file, verbose);
            }
        }
        if (total.files == 0) throw new IllegalArgumentException("请指定本地验收目录");
        System.out.println("family samples full/partial/missed text-full single-text pixels covered-area max-box boxes other-text separate-sub");
        families.forEach((name, stats) -> stats.print(name));
        total.print("TOTAL");
    }
}
