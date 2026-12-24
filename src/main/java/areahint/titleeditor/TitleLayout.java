package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Pose;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleSequence.Row;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** 各平台只提供实际字体度量和绘制。以游戏逻辑像素排版，之后由编辑器缩放整张画布。 */
public final class TitleLayout {
    public interface Painter {
        List<String> wrap(String text, int width, float scale);
        float width(String text);
        default void begin(float x, float y, float rotation, float stretch) {}
        default void end() {}
        void line(List<Part> parts, float x, float y, float scale, float alpha, long millis);
        void decoration(float left, float top, float width, float alpha);
    }

    private TitleLayout() {}

    /** 游戏逻辑坐标中的单行包围框。选框取外接矩形，点选只命中旋转后的实际矩形。 */
    public static final class Bounds {
        public final Layer layer;
        public final float left, top, right, bottom;
        private final float cx, cy, halfWidth, halfHeight, cos, sin;

        public Bounds(Layer layer, float left, float top, float right, float bottom) {
            this(layer, (left + right) / 2, (top + bottom) / 2, 0,
                    (right - left) / 2, (bottom - top) / 2, 1, 0);
        }

        private Bounds(Layer layer, float pivotX, float pivotY, float dy, float halfWidth, float halfHeight,
                       float cos, float sin) {
            this.layer = layer;
            this.halfWidth = halfWidth;
            this.halfHeight = halfHeight;
            this.cos = cos;
            this.sin = sin;
            cx = pivotX - dy * sin;
            cy = pivotY + dy * cos;
            float w = Math.abs(cos) * halfWidth + Math.abs(sin) * halfHeight;
            float h = Math.abs(sin) * halfWidth + Math.abs(cos) * halfHeight;
            left = cx - w;
            right = cx + w;
            top = cy - h;
            bottom = cy + h;
        }

        public boolean contains(float x, float y) {
            float dx = x - cx, dy = y - cy;
            return Math.abs(dx * cos + dy * sin) <= halfWidth && Math.abs(dy * cos - dx * sin) <= halfHeight;
        }
    }

    private static final class Line {
        final List<Part> parts;
        final float y, width;

        Line(List<Part> parts, float y, float scale, Painter painter, boolean measure) {
            this.parts = parts;
            this.y = y;
            float measured = 0;
            // HUD 居中行交由平台绘制时测宽，只有画布命中、并行布局和饰线需要提前测宽。
            if (measure) {
                for (Part part : parts) measured += painter.width(part.text);
            }
            width = measured * scale;
        }
    }

    // 按静态字号换行一次，同层重叠片段复用整份排版，动画不会把下一行挤来挤去。
    private static final class TextLayer {
        final Row row;
        final List<Line> lines = new ArrayList<>();
        final float y, scale, height;
        final int advance;

        TextLayer(Row row, int flowY, int width, float titleScale, float subtitleScale,
                  int fontHeight, Painter painter, boolean measure) {
            this.row = row;
            Layer layer = row.layer;
            y = (layer.floating ? 0 : flowY) + layer.y;
            boolean subtitle = layer.source == Source.SUBTITLE;
            scale = layer.scale * (subtitle ? subtitleScale : titleScale);
            measure |= layer.decoration;
            int step = Math.max(1, Math.round((fontHeight + 2) * scale));
            if (subtitle) {
                Part sub = row.parts.get(0);
                for (String text : painter.wrap(sub.text, width, scale)) {
                    List<Part> parts = Collections.singletonList(new Part(text, sub.color));
                    lines.add(new Line(parts, lines.size() * step, scale, painter, measure));
                }
            } else {
                lines.add(new Line(row.parts, 0, scale, painter, measure));
            }
            height = lines.isEmpty() ? 0 : (lines.size() - 1) * step + fontHeight * scale;
            advance = layer.floating ? 0 : subtitle ? Math.round(lines.size() * step * layer.stretch)
                    : Math.round(height * layer.stretch) + 4;
        }
    }

    private static final class Block {
        final Frame frame;
        final List<TextLayer> layers = new ArrayList<>();
        final int fontHeight;
        float top, bottom, halfWidth;

        Block(Frame frame, int width, float titleScale, float subtitleScale, int fontHeight, Painter painter,
              boolean measure) {
            this.frame = frame;
            this.fontHeight = fontHeight;
            int y = 0;
            // 缺失数据的层在绑定时已收起，后面的文字和饰线不留空行。
            for (Row row : frame.rows) {
                TextLayer item = new TextLayer(row, y, width, titleScale, subtitleScale, fontHeight, painter, measure);
                layers.add(item);
                y += item.advance;
            }
        }

        // 并行时只让层的尺寸和角度参与堆叠。若把动画位移也算进锚点，上移退场会被反向抵消。
        private void measure() {
            for (TextLayer item : layers) {
                Layer layer = item.row.layer;
                float w = 0;
                for (Line line : item.lines) w = Math.max(w, line.width / 2);
                w += Math.max(4 * item.scale, layer.decoration ? 6 : 0);
                float h = (item.height / 2 + Math.max(2 * item.scale, layer.decoration ? 2 : 0)) * layer.stretch;
                float pivot = item.y + item.height * layer.stretch / 2;
                // 即使片段处于空档也保留文字排版，放大和旋转超出静态范围时为相邻域名让位。
                include(layer.x, pivot, w, h, layer.rotation);
                for (Pose pose : item.row.poses) {
                    if (pose.scale <= 1 && pose.rotation == layer.rotation) continue;
                    float center = item.y + (pivot - item.y) * pose.scale;
                    include(layer.x, center, w * pose.scale, h * pose.scale, pose.rotation);
                }
            }
        }

        private void include(float x, float y, float w, float h, float rotation) {
            double angle = Math.toRadians(rotation);
            float cos = (float) Math.abs(Math.cos(angle)), sin = (float) Math.abs(Math.sin(angle));
            float extent = h * cos + w * sin;
            top = Math.min(top, y - extent);
            bottom = Math.max(bottom, y + extent);
            halfWidth = Math.max(halfWidth, Math.abs(x) + w * cos + h * sin);
        }

        void paint(Painter painter, float center, float anchor, float fit, Consumer<Bounds> bounds) {
            for (TextLayer item : layers) {
                for (Pose pose : item.row.poses) {
                    // 零缩放和完全透明的片段不产生矩阵、装饰或命中框，静态行高仍保留。
                    if (pose.alpha * 255 < 4 || pose.scale <= 0) continue;
                    float x = center + (item.row.layer.x + pose.x) * fit;
                    float y = anchor + (item.y + pose.y) * fit;
                    paintLayer(item, pose, painter, x, y, pose.scale * fit, bounds);
                }
            }
        }

        // 先按同一个支点计算屏幕包围框与矩阵，再一次变换整层，包括多行副字幕、背景及饰线。
        private void paintLayer(TextLayer item, Pose pose, Painter painter, float x, float top, float factor,
                                Consumer<Bounds> bounds) {
            Layer layer = item.row.layer;
            float scale = item.scale * factor;
            float half = item.height * factor / 2;
            float pivot = top + half * layer.stretch;
            float cos = 1, sin = 0;
            if (bounds != null && pose.rotation != 0) {
                double angle = Math.toRadians(pose.rotation);
                cos = (float) Math.cos(angle);
                sin = (float) Math.sin(angle);
            }
            boolean transform = pose.rotation != 0 || layer.stretch != 1;
            if (transform) painter.begin(x, pivot, pose.rotation, layer.stretch);
            try {
                for (Line line : item.lines) {
                    float dy = line.y * factor - half;
                    float length = (line.width + 12) * factor;
                    if (bounds != null) {
                        float hw = (layer.decoration ? length : line.width * factor) / 2;
                        float h = fontHeight * scale + (layer.decoration ? factor + 1 : 0);
                        bounds.accept(new Bounds(layer, x, pivot, (dy + h / 2) * layer.stretch,
                                hw, h / 2 * layer.stretch, cos, sin));
                    }
                    float y = pivot + dy;
                    painter.line(line.parts, x, y, scale, pose.alpha, frame.elapsed);
                    if (layer.decoration) {
                        painter.decoration(x - length / 2, y + fontHeight * scale + factor, length, pose.alpha);
                    }
                }
            } finally {
                if (transform) painter.end();
            }
        }
    }

    public static void draw(List<Frame> frames, int width, int height, float titleScale, float subtitleScale,
                            int fontHeight, Painter painter) {
        draw(frames, width, height, titleScale, subtitleScale, fontHeight, painter, null);
    }

    public static void draw(List<Frame> frames, int width, int height, float titleScale, float subtitleScale,
                            int fontHeight, Painter painter, Consumer<Bounds> bounds) {
        if (frames.isEmpty() || width <= 0 || height <= 0) return;
        Frame first = frames.get(0);
        if (first.gap < 0 || frames.size() == 1) {
            for (Frame frame : frames) {
                Block block = new Block(frame, width, titleScale, subtitleScale, fontHeight, painter, bounds != null);
                block.paint(painter, width / 2, height / 4, 1, bounds);
            }
            return;
        }

        // 并行模式按实测包围盒堆叠或分栏，过多时等比缩小，间距也受可用空间约束。
        List<Block> blocks = new ArrayList<>();
        float available = first.columns ? width : height * .75f;
        float gap = Math.min(first.gap, available / (2 * frames.size()));
        float extent = 0, cross = 1;
        for (Frame frame : frames) {
            Block block = new Block(frame, width, titleScale, subtitleScale, fontHeight, painter, true);
            block.measure();
            blocks.add(block);
            float w = block.halfWidth * 2, h = block.bottom - block.top;
            extent += first.columns ? w : h;
            cross = Math.max(cross, first.columns ? h : w);
        }
        float gaps = gap * (blocks.size() - 1);
        float fit = Math.min(1, Math.min((available - gaps) / Math.max(1, extent),
                (first.columns ? height * .75f : width) / cross));
        float cursor = first.columns ? (width - extent * fit - gaps) / 2 : height / 4;
        for (Block block : blocks) {
            float x = first.columns ? cursor + block.halfWidth * fit : width / 2;
            float y = (first.columns ? height / 4 : cursor) - block.top * fit;
            block.paint(painter, x, y, fit, bounds);
            cursor += (first.columns ? 2 * block.halfWidth : block.bottom - block.top) * fit + gap;
        }
    }
}
