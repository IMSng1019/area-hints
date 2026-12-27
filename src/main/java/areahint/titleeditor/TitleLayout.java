package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleAnimation.Pose;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleSequence.Row;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 各平台只提供实际字体度量和绘制。以游戏逻辑像素排版，之后由编辑器缩放整张画布。 */
public final class TitleLayout {
    public interface Painter {
        List<String> wrap(String text, int width, float scale);
        float width(String text);
        default void font(String id) {}
        default Object metricsKey() { return this; }
        default boolean cpu() { return false; }
        default TitleFont typeface() { return null; }
        default TitleMedia media() { return null; }
        default TitleSprites sprites() { return null; }
        default void sprite(TitleFont.Glyph sprite, float x, float y, float scale, float alpha, boolean shadow) {}
        default float advance(Part part) { return width(part.text); }
        default void box(float left, float top, float width, float height, int argb) {}
        default void glyph(Part part, int index, float x, float y, float scale, float alpha, long millis,
                           boolean shadow) {
            line(Collections.singletonList(part), x + advance(part) * scale / 2, y, scale, alpha, millis);
        }
        default void begin(float x, float y, float rotation, float stretch) {}
        default void end() {}
        void line(List<Part> parts, float x, float y, float scale, float alpha, long millis);
        void decoration(float left, float top, float width, float alpha);
    }

    private TitleLayout() {}

    // 随屏样式按 270 高的画布排版，窄于 4:3 时改由宽度限制，超宽屏仍按高度取字号。
    static float screenScale(TitleProject.Style style, int width, int height) {
        return style.scaleToScreen ? Math.min(width / 360f, height / 270f) : 1;
    }

    /** 游戏逻辑坐标中的单行包围框。选框取外接矩形，点选使用逐层变换后的实际四边形。 */
    public static final class Bounds {
        public final Layer layer;
        public final float left, top, right, bottom;
        final int flowY;
        private final float cx, cy, ux, uy, vx, vy;

        public Bounds(Layer layer, float left, float top, float right, float bottom) {
            this(layer, (left + right) / 2, (top + bottom) / 2, 0,
                    (right - left) / 2, (bottom - top) / 2, 1, 0, 0);
        }

        private Bounds(Layer layer, float pivotX, float pivotY, float dy, float halfWidth, float halfHeight,
                       float cos, float sin, int flowY) {
            this(layer, pivotX - dy * sin, pivotY + dy * cos, halfWidth * cos, halfWidth * sin,
                    -halfHeight * sin, halfHeight * cos, flowY);
        }

        // 保存中心与两条半边向量，纵向拉伸已旋转的子层后，两轴不再垂直。
        private Bounds(Layer layer, float cx, float cy, float ux, float uy, float vx, float vy, int flowY) {
            this.layer = layer;
            this.flowY = flowY;
            this.cx = cx;
            this.cy = cy;
            this.ux = ux;
            this.uy = uy;
            this.vx = vx;
            this.vy = vy;
            float w = Math.abs(ux) + Math.abs(vx);
            float h = Math.abs(uy) + Math.abs(vy);
            left = cx - w;
            right = cx + w;
            top = cy - h;
            bottom = cy + h;
        }

        // 与绘制矩阵使用同一个支点，先纵向拉伸再旋转，子层的空角不会挡住下方图层。
        Bounds instance(Layer owner, float x, float pivot, float c, float s, int flow) {
            float dx = cx - x, dy = (cy - pivot) * owner.stretch;
            float u = uy * owner.stretch, v = vy * owner.stretch;
            return new Bounds(owner, x + dx * c - dy * s, pivot + dx * s + dy * c,
                    ux * c - u * s, ux * s + u * c, vx * c - v * s, vx * s + v * c, flow);
        }

        public boolean contains(float x, float y) {
            if (x < left || x > right || y < top || y > bottom) return false;
            double dx = x - cx, dy = y - cy;
            double area = Math.abs((double) ux * vy - (double) uy * vx);
            return Math.abs(dx * vy - dy * vx) <= area && Math.abs(ux * dy - uy * dx) <= area;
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
        List<Line> lines;
        final float scale;
        float width, height;
        boolean fitted;
        TitleFont.Glyph picture;
        TitleFont.Glyph[] pictures;
        TitleFont.Glyph[][] clipped;
        final TitleTypeset text;
        final String font;
        float x, y;
        float referenceX, referenceY;
        boolean resolved, live;
        TextLayer parent;
        List<Block> children;
        float nestedX, nestedY;
        List<TextLayer> targets;
        int screenW, screenH;
        final int advance;
        int flowY;

        TextLayer(Row row, int screenW, int screenH, float titleScale, float subtitleScale,
                  int fontHeight, Painter painter, boolean measure, Frame frame) {
            this.row = row;
            Layer layer = row.layer;
            font = frame.legacyFont ? "" : layer.format.font;
            painter.font(font);
            x = layer.x;
            y = layer.y;
            if (layer.source == Source.COMPONENT) {
                children = new ArrayList<>();
                float left = Float.POSITIVE_INFINITY, top = left, right = -left, bottom = -left;
                for (Frame child : row.children) {
                    Block block = new Block(child, screenW, screenH, titleScale, subtitleScale, fontHeight, painter, true);
                    children.add(block);
                    block.measure();
                    left = Math.min(left, block.left);
                    right = Math.max(right, block.right);
                    top = Math.min(top, block.firstY);
                    bottom = Math.max(bottom, block.lastY);
                }
                // 组件内部的坐标原点与整个作品一致，首次链接时不把偏移量归零。
                scale = layer.scale;
                nestedX = (left + right) * .5f;
                nestedY = top;
                width = Math.max(1, right - left) * scale;
                height = Math.max(1, bottom - top) * scale;
                if (layer.format.anchor == TitleFormat.Anchor.FLOW) {
                    x += nestedX * scale;
                    y += nestedY * scale;
                }
                advance = layer.floating || layer.format.anchor != TitleFormat.Anchor.FLOW
                        ? 0 : Math.round(height * layer.stretch) + 4;
                text = null;
                return;
            }
            // 图片按原稿像素排版，不受旧字号命令影响。手动模式允许出屏，其他模式按可用空间缩小。
            if (layer.source == Source.IMAGE) {
                TitleFormat f = layer.format;
                float limit = Math.max(1, screenW - 2 * f.padding);
                if (f.maxWidth > 0) limit = Math.min(limit, f.maxWidth);
                float room = Math.max(1, screenH * .7f - 2 * f.padding) / layer.stretch;
                scale = f.fit == TitleFormat.Fit.MATCH_WIDTH ? Math.min(layer.scale, room / layer.art.height)
                        : f.fit == TitleFormat.Fit.MANUAL ? layer.scale
                        : Math.min(layer.scale, Math.min(limit / layer.art.width, room / layer.art.height));
                width = layer.art.width * scale;
                height = layer.art.height * scale;
                text = null;
                advance = layer.floating || f.backdrop.union || f.anchor != TitleFormat.Anchor.FLOW ? 0 : Math.round(height * layer.stretch) + 4;
                return;
            }
            boolean subtitle = layer.source == Source.SUBTITLE;
            scale = layer.scale * (subtitle ? subtitleScale : titleScale);
            TitleTypeset layout = layer.glyphs == null ? null
                    : TitleTypeset.measure(layer, screenW, screenH, scale, fontHeight, painter);
            // 先确定是否需要缩小或换行，只有无需逐字处理的普通短行可交回平台整行绘制。
            if (layout != null && (frame.typography() || !layout.singleLine || row.parts.size() != 1
                    || row.parts.get(0).text.indexOf('§') >= 0)) {
                text = layout;
                height = text.height;
                width = text.width;
                advance = layer.floating || layer.format.anchor != TitleFormat.Anchor.FLOW ? 0
                        : Math.round(height * layer.stretch) + (subtitle ? Math.max(0, Math.round(layer.format.leading * text.scale)) : 4);
                return;
            }
            text = null;
            lines = new ArrayList<>();
            measure |= layer.decoration;
            int step = Math.max(1, Math.round((fontHeight + 2) * scale));
            if (subtitle) {
                Part sub = row.parts.get(0);
                for (String text : painter.wrap(sub.text, screenW, scale)) {
                    List<Part> parts = Collections.singletonList(new Part(text, sub.color));
                    lines.add(new Line(parts, lines.size() * step, scale, painter, measure));
                }
            } else {
                lines.add(new Line(row.parts, 0, scale, painter, measure));
            }
            height = lines.isEmpty() ? 0 : (lines.size() - 1) * step + fontHeight * scale;
            float widest = 0;
            for (Line line : lines) widest = Math.max(widest, line.width);
            width = widest;
            advance = layer.floating ? 0 : subtitle ? Math.round(lines.size() * step * layer.stretch)
                    : Math.round(height * layer.stretch) + 4;
        }

        // 屏幕百分比对齐同侧边缘，图层百分比则向外贴边。相对层使用自身 X/Y 作为间距。
        void position(int screenW, int screenH, Map<Layer, TextLayer> byLayer, Frame frame) {
            Layer layer = row.layer;
            TitleFormat f = layer.format;
            if (f.backdrop.union) {
                this.screenW = screenW;
                this.screenH = screenH;
                targets = new ArrayList<>();
                for (Layer target : f.backdrop.targets) {
                    TextLayer item = byLayer.get(target);
                    if (item != null) targets.add(item);
                }
                return;
            }
            float ax = f.pivotX / 100f, ay = f.pivotY / 100f;
            if (f.anchor == TitleFormat.Anchor.SCREEN) {
                fitWidth(screenW);
                float pad = text == null ? f.padding : text.inset;
                // 旧流式标题以整数中点为基准，屏幕锚点在奇数宽度上补回半个像素。
                x += (screenW - width - 2 * pad) * (ax - .5f) + (screenW % 2) * .5f;
                y = layer.y + pad + (screenH - height * layer.stretch - 2 * pad) * ay - screenH / 4;
            }
            parent = byLayer.get(TitleFormat.parent(frame.style.layers, layer));
            if (parent != null) y = layer.y;
        }

        // 参照可以排在底纹之后。所有指针建立完毕后再从根向下求宽，原稿高度独立保留。
        void fitWidth(int screenW) {
            TitleFormat f = row.layer.format;
            if (fitted || f.backdrop.union || f.fit != TitleFormat.Fit.MATCH_WIDTH || row.layer.source != Source.IMAGE) return;
            fitted = true;
            if (parent != null) parent.fitWidth(screenW);
            float room = Math.max(1, screenW - 2 * f.padding);
            float wanted = parent == null ? room : parent.width + 2 * f.padding;
            int max = f.maxWidth > 0 ? Math.min(screenW, f.maxWidth) : screenW;
            width = Math.min(Math.max(wanted, f.minWidth), parent == null ? Math.min(room, max) : max);
        }

        int start(Pose pose) { return row.layer.format.backdrop.nineSlice ? 0 : Math.round(row.layer.art.width * pose.inset); }
        int span(Pose pose) { return row.layer.format.backdrop.nineSlice ? row.layer.art.width
                : Math.round(row.layer.art.width * pose.right()) - start(pose); }

        // 绘制前统一排好全部播放项的彩色图集，延迟提交的平台也只需上传各页的最终内容。
        void prepare(Painter painter) {
            Layer layer = row.layer;
            if (layer.art == null && !layer.format.backdrop.glyphCrop || row.poses.isEmpty()) return;
            painter.font(font);
            TitleMedia media = painter.media();
            boolean imageLayer = layer.source == Source.IMAGE;
            int count = row.poses.size();
            if (imageLayer && count > 1) pictures = new TitleFont.Glyph[count];
            if (!imageLayer) clipped = new TitleFont.Glyph[count][];
            for (int i = 0; i < count; i++) {
                Pose pose = row.poses.get(i);
                if (!pose.visible()) continue;
                TitleArtwork art = layer.art;
                BufferedImage image = art == null || !imageLayer && art.missing(pose.ms, media)
                        ? null : art.frame(pose.ms, media);
                if (image == null && (!layer.format.backdrop.glyphCrop || pose.inset == 0 && pose.reveal == 1)) continue;
                if (imageLayer) {
                    TitleFont.Glyph sprite = painter.sprites().image(image, start(pose), span(pose));
                    if (count == 1) picture = sprite;
                    else pictures[i] = sprite;
                } else if (text != null) {
                    clipped[i] = text.clip(painter, image, pose, layer.textureSpeed);
                }
            }
        }

        // 并行测量与实际绘制各求一次参照位置，两轴共享父链。重叠片段只单独计算自己的缩放。
        void resolve(boolean animated) {
            if (resolved && live == animated) return;
            resolved = true;
            live = animated;
            if (targets != null && !targets.isEmpty()) union(animated);
            referenceX = x;
            referenceY = y;
            if (parent == null) return;
            parent.resolve(animated);
            List<Pose> poses = parent.row.poses;
            Pose pose = animated && !poses.isEmpty() ? poses.get(poses.size() - 1) : null;
            float zoom = pose == null ? 1 : pose.scale;
            double angle = Math.toRadians(pose == null ? parent.row.layer.rotation : pose.rotation);
            float c = (float) Math.abs(Math.cos(angle)), s = (float) Math.abs(Math.sin(angle));
            float w = parent.width * zoom, h = parent.height * parent.row.layer.stretch * zoom;
            TitleFormat f = row.layer.format;
            referenceX += parent.originX(zoom) + (f.pivotX / 100f - .5f) * (w * c + h * s);
            referenceY += parent.originY(zoom) + h / 2 + (f.pivotY / 100f - .5f) * (w * s + h * c);
            if (pose != null) {
                referenceX += pose.x;
                referenceY += pose.y;
            }
        }

        // 使用整段文字的布局尺寸，逐字缩放、透明度和揭示均不参与。整层移动通过动画位移跟随。
        private void union(boolean animated) {
            float l = Float.POSITIVE_INFINITY, t = l, r = -l, b = -l;
            for (TextLayer item : targets) {
                item.resolve(animated);
                List<Pose> poses = item.row.poses;
                Pose pose = animated && !poses.isEmpty() ? poses.get(poses.size() - 1) : null;
                float w = item.width, h = item.height * item.row.layer.stretch;
                float cx = item.originX(1) + (pose == null ? 0 : pose.x);
                float cy = item.originY(1) + h / 2 + (pose == null ? 0 : pose.y);
                double angle = Math.toRadians(item.row.layer.rotation);
                float c = (float) Math.abs(Math.cos(angle)), s = (float) Math.abs(Math.sin(angle));
                float dx = (c * w + s * h) / 2, dy = (s * w + c * h) / 2;
                l = Math.min(l, cx - dx);
                r = Math.max(r, cx + dx);
                t = Math.min(t, cy - dy);
                b = Math.max(b, cy + dy);
            }
            TitleFormat f = row.layer.format;
            TitleBackdrop box = f.backdrop;
            l -= box.padding[0];
            t -= box.padding[1];
            r += box.padding[2];
            b += box.padding[3];
            width = bounded(r - l, f.minWidth, f.maxWidth, screenW);
            float h = bounded(b - t, box.minHeight, box.maxHeight, screenH);
            height = h / row.layer.stretch;
            x = row.layer.x + Math.max(width / 2 - screenW / 2,
                    Math.min((l + r) / 2, screenW - screenW / 2 - width / 2));
            y = row.layer.y + Math.max(-screenH / 4, Math.min((t + b - h) / 2, screenH - screenH / 4 - h));
        }

        private static float bounded(float value, int min, int max, int screen) {
            return Math.min(screen, Math.min(max == 0 ? screen : max, Math.max(Math.max(1, min), value)));
        }

        float originX(float zoom) {
            return parent == null ? x : referenceX + (row.layer.format.pivotX / 100f - .5f) * width * zoom;
        }

        float originY(float zoom) {
            return parent == null ? y : referenceY + (row.layer.format.pivotY / 100f - 1) * height * row.layer.stretch * zoom;
        }
    }

    private static final class Block {
        final Frame frame;
        final List<TextLayer> layers = new ArrayList<>();
        final int fontHeight;
        float top, bottom, halfWidth;
        float left = Float.POSITIVE_INFINITY, right = -left, firstY = left, lastY = -left;
        List<TextLayer> leaves;
        float screenScale = 1;

        Block(Frame frame, int width, int height, float titleScale, float subtitleScale, int fontHeight, Painter painter,
              boolean measure) {
            this.frame = frame;
            this.fontHeight = fontHeight;
            int y = 0;
            boolean relative = false, reflow = false;
            for (Row row : frame.rows) {
                if (row.layer.format.backdrop.union || TitleFormat.parent(frame.style.layers, row.layer) != null) relative = true;
            }
            Map<Layer, TextLayer> byLayer = relative ? new IdentityHashMap<>() : Collections.emptyMap();
            // 先测完所有文字，再按实际换行时长重新采样，避免组件仍使用上一组子帧。
            for (Row row : frame.rows) {
                if (row.children != null) {
                    layers.add(null);
                    if (leaves == null) leaves = new ArrayList<>();
                    continue;
                }
                TitleTypeset previous = row.layer.measured;
                TextLayer item = new TextLayer(row, width, height, titleScale, subtitleScale, fontHeight, painter,
                        measure || relative, frame);
                if (relative) byLayer.put(row.layer, item);
                if (item.text != null && previous != item.text) {
                    row.layer.bind(frame.style, row.parts, true);
                    reflow = true;
                }
                layers.add(item);
            }
            if (reflow) frame.reflow();
            if (leaves == null) leaves = layers;
            else for (int i = 0; i < layers.size(); i++) {
                TextLayer item = layers.get(i);
                if (item != null) leaves.add(item);
                else {
                    Row row = frame.rows.get(i);
                    item = new TextLayer(row, width, height, titleScale, subtitleScale, fontHeight, painter, true, frame);
                    layers.set(i, item);
                    if (relative) byLayer.put(row.layer, item);
                    for (Block child : item.children) leaves.addAll(child.leaves);
                }
            }
            // 按原有层序一次排定流式偏移，允许文字或底纹参照排在自身之后的组件。
            for (TextLayer item : layers) {
                item.flowY = y;
                if (!item.row.layer.floating) item.y += y;
                item.position(width, height, byLayer, frame);
                y += item.advance;
            }
            for (TextLayer item : layers) if (item.targets != null) item.resolve(false);
            for (TextLayer item : layers) item.fitWidth(width);
        }

        // 并行时只让层的尺寸和角度参与堆叠。若把动画位移也算进锚点，上移退场会被反向抵消。
        private void measure() {
            for (TextLayer item : layers) {
                Layer layer = item.row.layer;
                float pad = layer.source == Source.IMAGE || layer.source == Source.COMPONENT ? 0
                        : item.text == null ? Math.max(4 * item.scale, layer.decoration ? 6 : 0) : item.text.inset;
                float w = item.width / 2 + pad;
                float h = (item.height / 2 + pad / 2) * layer.stretch;
                item.resolve(false);
                float x = item.originX(1), y = item.originY(1);
                float pivot = y + item.height * layer.stretch / 2;
                // 即使片段处于空档也保留文字排版，放大和旋转超出静态范围时为相邻域名让位。
                include(x, pivot, w, h, layer.rotation);
                for (Pose pose : item.row.poses) {
                    if (pose.scale <= 1 && pose.rotation == layer.rotation) continue;
                    float center = y + (pivot - y) * pose.scale;
                    include(x, center, w * pose.scale, h * pose.scale, pose.rotation);
                }
            }
        }

        private void include(float x, float y, float w, float h, float rotation) {
            double angle = Math.toRadians(rotation);
            float cos = (float) Math.abs(Math.cos(angle)), sin = (float) Math.abs(Math.sin(angle));
            float extent = h * cos + w * sin;
            top = Math.min(top, y - extent);
            bottom = Math.max(bottom, y + extent);
            float dx = w * cos + h * sin;
            halfWidth = Math.max(halfWidth, Math.abs(x) + dx);
            left = Math.min(left, x - dx);
            right = Math.max(right, x + dx);
            firstY = Math.min(firstY, y - extent);
            lastY = Math.max(lastY, y + extent);
        }

        void paint(Painter painter, float center, float anchor, float fit, Consumer<Bounds> bounds) {
            for (TextLayer item : layers) {
                painter.font(item.font);
                item.resolve(true);
                for (int i = 0; i < item.row.poses.size(); i++) {
                    Pose pose = item.row.poses.get(i);
                    if (!pose.visible()) continue;
                    float x = center + (item.originX(pose.scale) + pose.x) * fit;
                    float y = anchor + (item.originY(pose.scale) + pose.y) * fit;
                    paintLayer(item, pose, painter, x, y, pose.scale * fit, bounds, i);
                }
            }
        }

        // 先按同一个支点计算屏幕包围框与矩阵，再一次变换整层，包括多行副字幕、背景及饰线。
        private void paintLayer(TextLayer item, Pose pose, Painter painter, float x, float top, float factor,
                                Consumer<Bounds> bounds, int index) {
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
                if (item.children != null) {
                    float c = cos, s = sin;
                    Consumer<Bounds> target = bounds == null ? null : box ->
                            bounds.accept(box.instance(layer, x, pivot, c, s, item.flowY));
                    item.children.get(index).paint(painter, x - item.nestedX * scale,
                            pivot - half - item.nestedY * scale, scale, target);
                    return;
                }
                if (layer.source == Source.IMAGE) {
                    float w = item.width * factor / 2;
                    if (bounds != null) bounds.accept(new Bounds(layer, x, pivot, 0, w, half * layer.stretch, cos, sin, item.flowY));
                    TitleFont.Glyph sprite = item.pictures == null ? item.picture : item.pictures[index];
                    if (sprite != null) {
                        if (layer.format.backdrop.nineSlice) {
                            TitleSlices.draw(painter, layer, sprite, pose, x - w, pivot - half, 2 * w, 2 * half, factor);
                        } else {
                            float pixel = 2 * w / layer.art.width;
                            TitleSlices.paint(painter, sprite, x - w + pixel * item.start(pose), pivot - half,
                                    pixel * item.span(pose), 2 * half, pose.alpha);
                        }
                    }
                    return;
                }
                if (item.text != null) {
                    if (bounds != null) {
                        float pad = item.text.inset * factor;
                        float w = item.width * factor / 2 + (layer.decoration || layer.format.background > 0 ? pad : 0);
                        float h = half + (layer.format.background > 0 ? pad / 2 : layer.decoration ? factor : 0);
                        bounds.accept(new Bounds(layer, x, pivot, 0, w, h * layer.stretch, cos, sin, item.flowY));
                    }
                    item.text.draw(painter, pose, x, pivot - half, factor, frame.elapsed,
                            item.clipped == null ? null : item.clipped[index]);
                    return;
                }
                for (Line line : item.lines) {
                    float dy = line.y * factor - half;
                    float length = (line.width + 12) * factor;
                    if (bounds != null) {
                        float hw = (layer.decoration ? length : line.width * factor) / 2;
                        float h = fontHeight * scale + (layer.decoration ? factor + 1 : 0);
                        bounds.accept(new Bounds(layer, x, pivot, (dy + h / 2) * layer.stretch,
                                hw, h / 2 * layer.stretch, cos, sin, item.flowY));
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
        boolean stack = first.gap >= 0 && frames.size() > 1;
        List<Block> blocks = new ArrayList<>(frames.size());
        Map<TitleArtwork, java.util.Set<Integer>> samples = null;
        int images = 0;
        for (Frame frame : frames) {
            // 只换算最外层，组件、九宫格与文字在同一设计坐标系内测量，绘制时一起放缩。
            float scale = screenScale(frame.style, width, height);
            Block block = new Block(frame, Math.round(width / scale), Math.round(height / scale),
                    titleScale, subtitleScale, fontHeight, painter, stack || bounds != null);
            block.screenScale = scale;
            blocks.add(block);
            for (TextLayer item : block.leaves) {
                TitleArtwork art = item.row.layer.art;
                if (art == null && !item.row.layer.format.backdrop.glyphCrop || item.row.poses.isEmpty()) continue;
                if (samples == null) samples = new IdentityHashMap<>();
                if (item.row.layer.source != Source.IMAGE) continue;
                // 原稿最大 512 列、24 帧。按帧和裁切列去重，重复装饰无需降低分辨率。
                for (Pose pose : item.row.poses) {
                    if (!pose.visible() || item.span(pose) <= 0) continue;
                    int index = (int) (pose.ms / art.frameMs % art.frames);
                    int key = (index << 20) | (item.start(pose) << 10) | item.span(pose);
                    if (samples.computeIfAbsent(art, unused -> new java.util.HashSet<>()).add(key)) images++;
                }
            }
        }
        if (samples != null && painter.sprites() != null) {
            painter.sprites().begin(images);
            for (Block block : blocks) for (TextLayer item : block.leaves) item.prepare(painter);
        }
        if (!stack) {
            for (Block block : blocks) {
                float s = block.screenScale;
                block.paint(painter, (Math.round(width / s) / 2) * s, (Math.round(height / s) / 4) * s, s, bounds);
            }
            return;
        }

        // 并行模式按实测包围盒堆叠或分栏，过多时等比缩小，间距也受可用空间约束。
        float available = first.columns ? width : height * .75f;
        float gap = Math.min(first.gap, available / (2 * frames.size()));
        float extent = 0, cross = 1;
        for (Block block : blocks) {
            block.measure();
            float w = block.halfWidth * 2 * block.screenScale, h = (block.bottom - block.top) * block.screenScale;
            extent += first.columns ? w : h;
            cross = Math.max(cross, first.columns ? h : w);
        }
        float gaps = gap * (blocks.size() - 1);
        float fit = Math.min(1, Math.min((available - gaps) / Math.max(1, extent),
                (first.columns ? height * .75f : width) / cross));
        float cursor = first.columns ? (width - extent * fit - gaps) / 2 : height / 4;
        for (Block block : blocks) {
            float factor = fit * block.screenScale;
            float x = first.columns ? cursor + block.halfWidth * factor : width / 2;
            float y = (first.columns ? height / 4 : cursor) - block.top * factor;
            block.paint(painter, x, y, factor, bounds);
            cursor += (first.columns ? 2 * block.halfWidth : block.bottom - block.top) * factor + gap;
        }
    }
}
