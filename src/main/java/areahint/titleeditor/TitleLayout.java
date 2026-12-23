package areahint.titleeditor;

import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Motion;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleSequence.Row;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 各平台只提供实际字体度量和绘制。以游戏逻辑像素排版，之后由编辑器缩放整张画布。 */
public final class TitleLayout {
    public interface Painter {
        List<String> wrap(String text, int width, float scale);
        float width(String text);
        void line(List<Part> parts, float x, float y, float scale, float alpha, long millis);
        void decoration(float left, float top, float width, float alpha);
    }

    private TitleLayout() {}

    private static final class Line {
        final List<Part> parts;
        final Layer layer;
        final float y, scale, width;

        Line(List<Part> parts, Layer layer, float y, float scale, Painter painter, boolean parallel) {
            this.parts = parts;
            this.layer = layer;
            this.y = y + layer.y;
            this.scale = scale;
            float measured = 0;
            // 普通居中行交由平台绘制时测宽，只有并行布局和饰线需要提前知道宽度。
            if (parallel || layer.decoration) {
                for (Part part : parts) measured += painter.width(part.text);
            }
            width = measured * scale;
        }
    }

    private static final class Block {
        final Frame frame;
        final List<Line> lines = new ArrayList<>();
        float top, bottom, halfWidth;

        Block(Frame frame, int width, float titleScale, float subtitleScale, int fontHeight, Painter painter) {
            this.frame = frame;
            int y = 0;
            // 缺失数据的层在绑定时已收起，后面的文字和饰线不留空行。
            for (Row row : frame.rows) {
                Layer layer = row.layer;
                if (layer.source == Source.SUBTITLE) {
                    float scale = subtitleScale * layer.scale;
                    Part sub = row.parts.get(0);
                    for (String text : painter.wrap(sub.text, width, scale)) {
                        List<Part> parts = Collections.singletonList(new Part(text, sub.color));
                        lines.add(new Line(parts, layer, y, scale, painter, frame.gap >= 0));
                        y += Math.max(1, Math.round((fontHeight + 2) * scale));
                    }
                } else {
                    float scale = titleScale * layer.scale;
                    lines.add(new Line(row.parts, layer, y, scale, painter, frame.gap >= 0));
                    y += Math.round(fontHeight * scale) + 4;
                }
            }
            for (Line line : lines) {
                top = Math.min(top, line.y - 2 * line.scale);
                bottom = Math.max(bottom, line.y + (fontHeight + 2) * line.scale);
                halfWidth = Math.max(halfWidth, Math.abs(line.layer.x) + line.width / 2 + 4 * line.scale);
            }
        }

        void paint(Painter painter, int fontHeight, float center, float anchor, float fit) {
            for (Line line : lines) {
                Layer layer = line.layer;
                float alpha = frame.opacity * (layer.motion == Motion.STATIC ? 1 : frame.phase.alpha);
                if (alpha * 255 < 4) continue;
                float move = 0;
                if (layer.motion == Motion.INHERIT || layer.motion == Motion.RISE) move = frame.phase.offsetY;
                if (layer.motion == Motion.RISE && move == 0) move = (1 - frame.phase.alpha) * 12;
                float x = center + layer.x * fit;
                float y = anchor + (line.y + move) * fit;
                painter.line(line.parts, x, y, line.scale * fit, alpha, frame.elapsed);
                if (layer.decoration) {
                    float length = (line.width + 12) * fit;
                    painter.decoration(x - length / 2, y + (fontHeight * line.scale + 1) * fit, length, alpha);
                }
            }
        }
    }

    public static void draw(List<Frame> frames, int width, int height, float titleScale, float subtitleScale,
                            int fontHeight, Painter painter) {
        if (frames.isEmpty() || width <= 0 || height <= 0) return;
        Frame first = frames.get(0);
        if (first.gap < 0 || frames.size() == 1) {
            for (Frame frame : frames) {
                Block block = new Block(frame, width, titleScale, subtitleScale, fontHeight, painter);
                block.paint(painter, fontHeight, width / 2, height / 4, 1);
            }
            return;
        }

        // 并行模式按实测包围盒堆叠或分栏，过多时等比缩小，间距也受可用空间约束。
        List<Block> blocks = new ArrayList<>();
        float available = first.columns ? width : height * .75f;
        float gap = Math.min(first.gap, available / (2 * frames.size()));
        float extent = 0, cross = 1;
        for (Frame frame : frames) {
            Block block = new Block(frame, width, titleScale, subtitleScale, fontHeight, painter);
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
            block.paint(painter, fontHeight, x, y, fit);
            cursor += (first.columns ? 2 * block.halfWidth : block.bottom - block.top) * fit + gap;
        }
    }
}
