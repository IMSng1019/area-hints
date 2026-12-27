package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleAnimation.Pose;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleFormat.Fit;
import areahint.titleeditor.TitleLayout.Painter;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleUnits.Glyph;

import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** 排版结果以静态逻辑像素为准，动画只变换已经排好的字形。每层最多保留最近一次测量。 */
final class TitleTypeset {
    private final TitleFormat format;
    private final WeakReference<Object> font;
    private final int screenW, screenH, lineHeight;
    private final float size, stretch;
    private final boolean subtitle, decorated;
    final int[] lines;
    final boolean singleLine;
    final float width, height, scale, inset;
    private final List<Cell> cells = new ArrayList<>();
    private java.util.Map<String, BufferedImage> colors;

    private static final class Cell {
        final int index;
        final Part text, edge;
        final String base;
        final float advance;
        float opacity = 1;
        float x, y, distance;

        Cell(int index, Part text, String base, String ink, float advance) {
            this.base = base;
            this.index = index;
            this.text = text;
            this.edge = new Part(text.text, ink);
            this.advance = advance;
        }
    }

    // 字体、窗口、GUI 缩放、排版属性或绑定内容变化才需要重新断行。
    static TitleTypeset measure(Layer layer, int width, int height, float size, int fontHeight, Painter painter) {
        TitleTypeset old = layer.measured;
        if (old == null || old.screenW != width || old.screenH != height || old.size != size
                || old.lineHeight != fontHeight || old.font.get() != painter.metricsKey()
                || old.stretch != layer.stretch || old.decorated != layer.decoration
                || old.subtitle != (layer.source == Source.SUBTITLE) || !old.format.sameAs(layer.format)) {
            layer.measured = new TitleTypeset(layer, width, height, size, fontHeight, painter);
        }
        return layer.measured;
    }

    private TitleTypeset(Layer layer, int screenW, int screenH, float size, int fontHeight, Painter painter) {
        this.screenW = screenW;
        this.screenH = screenH;
        this.size = size;
        this.stretch = layer.stretch;
        this.lineHeight = fontHeight;
        decorated = layer.decoration;
        subtitle = layer.source == Source.SUBTITLE;
        font = new WeakReference<>(painter.metricsKey());
        TitleFormat f = format = layer.format.copy();
        boolean vertical = f.vertical;
        float margin = Math.min(f.padding, Math.min(screenW, screenH) / 4f);
        float limit = Math.max(1, screenW - 2 * margin);
        if (f.maxWidth > 0) limit = Math.min(f.maxWidth, limit);
        else if (subtitle && f.fit == Fit.AUTO) limit *= .7f;
        float room = Math.max(1, (screenH * .7f - 2 * margin) / stretch);
        float extent = (vertical ? room : limit) / size;
        List<Glyph> glyphs = layer.glyphs;
        lines = new int[glyphs.size()];
        boolean manual = false;
        int count = 0;
        for (Glyph glyph : glyphs) {
            if (glyph.newline) manual = true;
            else count++;
        }
        // 自动模式下普通标题优先单行；若需缩到六成以下，改用多行保护可读性。
        Part[] parts = new Part[glyphs.size()];
        float[] advances = new float[glyphs.size()];
        float natural = 0, widest = 0;
        int ordinal = 0;
        for (int i = 0; i < glyphs.size(); i++) {
            Glyph glyph = glyphs.get(i);
            if (glyph.newline) {
                natural = 0;
                continue;
            }
            parts[i] = new Part(glyph.text, color(glyph.color, f.gradient, ordinal++, count));
            advances[i] = Math.max(0, painter.advance(parts[i]));
            natural += (natural == 0 ? 0 : f.spacing) + (vertical ? fontHeight : advances[i]);
            widest = Math.max(natural, widest);
        }
        boolean wrap = f.fit == Fit.WRAP || f.fit == Fit.AUTO && (subtitle && !manual || widest * .6f > extent);

        // 所有字素先测量再分配位置，变色、逐字出现和播放头定位均不改变换行点。
        float length = 0, across = 0, longest = 0, breadth = fontHeight;
        int first = 0, line = 0;
        for (int i = 0; i <= glyphs.size(); i++) {
            Glyph g = i == glyphs.size() ? null : glyphs.get(i);
            boolean end = g == null || g.newline;
            int n = cells.size();
            float advance = end ? 0 : advances[i];
            float step = vertical ? fontHeight : advance;
            float offset = n == first ? 0 : Math.max(length + f.spacing,
                    (vertical ? cells.get(n - 1).y : cells.get(n - 1).x) + .1f);
            // 整个词能放进下一行时不从中间截断；超长单词仍然逐字素折行。
            float required = step;
            if (wrap && !vertical && !end && n > first && !g.space && !g.sameWord(glyphs.get(i - 1))) {
                float word = step;
                for (int j = i + 1; j < glyphs.size() && g.sameWord(glyphs.get(j)); j++)
                    word += f.spacing + advances[j];
                if (word <= extent) required = Math.max(required, word);
            }
            if (end || wrap && n > first && offset + required > extent) {
                float align = f.align.ordinal() * .5f;
                for (int j = first; j < n; j++) {
                    Cell cell = cells.get(j);
                    cell.distance = j - first - (n - first - 1) * align;
                    if (vertical) {
                        cell.x = across + (breadth - cell.advance) / 2;
                        cell.y -= length * align;
                    } else {
                        cell.x -= length * align;
                        cell.y = across;
                    }
                }
                longest = Math.max(longest, length);
                across += Math.max(1, breadth + f.leading);
                line++;
                first = n;
                length = offset = 0;
                breadth = fontHeight;
                if (end) continue;
            }
            Cell cell = new Cell(i, parts[i], g.color, f.ink, advance);
            if (f.ramp.usesOpacity()) {
                // 单字取曲线中央，端点透明的标题也能在短名上显示。排版时只取样一次。
                double position = count == 1 ? .5 : n / (double) (count - 1);
                cell.opacity = (float) f.ramp.opacityAt(f.ramp.position(position));
            }
            lines[i] = line;
            cells.add(cell);
            if (vertical) {
                cell.y = offset;
                breadth = Math.max(breadth, advance);
            } else cell.x = offset;
            length = offset + step;
        }
        float cross = Math.max(fontHeight, across - f.leading);
        float w = Math.max(.1f, vertical ? cross : longest), h = vertical ? longest : cross;
        float fit = f.fit == Fit.MANUAL ? size : Math.min(size, Math.min(limit / w, room / Math.max(1, h)));
        scale = fit;
        singleLine = line == 1 && fit == size;
        width = Math.max(Math.min(limit, f.minWidth), w * fit);
        height = h * fit;
        inset = margin;
        float align = f.align.ordinal() * .5f;
        for (Cell cell : cells) {
            cell.x = vertical ? width / 2 - (cell.x + cell.advance) * fit
                    : cell.x * fit + width * (align - .5f);
            cell.y = cell.y * fit + (vertical ? height * align : 0);
        }
    }

    private String color(String base, String last, int i, int count) {
        // 按可见字素比例投影，动态闪烁色仍由原生绘制端求值。
        if (count < 2 || base.length() != 7 || base.charAt(0) != '#') return base;
        boolean custom = format.ramp.used();
        if (!custom && (last.isEmpty() || i == 0)) return base;
        try {
            int a = Integer.parseInt(base.substring(1), 16);
            int b = last.isEmpty() ? a : Integer.parseInt(last.substring(1), 16);
            double t = i / (double) (count - 1);
            return custom ? TitleColor.rgb(format.ramp.color(a, b, format.ramp.position(t)), true)
                    : TitleColor.rgb(TitleColor.mix(a, b, t), false);
        } catch (NumberFormatException invalid) {
            return base;
        }
    }

    // 逐字插值以可见字素序号为准。仅改变绘制颜色，不改动已测量的字距、换行或域名取值。
    private Part tinted(Cell cell, int index, Pose pose) {
        if (pose.fillColor == null && pose.endColor == null) return cell.text;
        String start = pose.fillColor == null ? cell.base : pose.fillColor;
        String end = pose.endColor == null ? format.gradient : pose.endColor;
        return new Part(cell.text.text, color(start, end, index, cells.size()));
    }

    // 依据最终排版映射纹理，再执行逐字变换。整层先写图集，避免每绘一个字都重新上传。
    TitleFont.Glyph[] clip(Painter painter, BufferedImage image, Pose pose, float speed) {
        TitleSprites sprites = painter.sprites();
        if (sprites == null) return null;
        TitleFont font = painter.typeface();
        TitleFont.Glyph[] glyphs = new TitleFont.Glyph[cells.size()];
        int offset = (int) (pose.ms * (double) speed / 1000);
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            int u = Math.round((cell.x + width / 2) * TitleFont.SCALE / scale);
            int v = Math.round(cell.y * TitleFont.SCALE / scale);
            BufferedImage source = image == null ? solid(tinted(cell, i, pose).color) : image;
            if (source != null) glyphs[i] = sprites.clip(source, font, cell.text.text, u - offset, v);
        }
        return glyphs;
    }

    // 没有贴图时把纯色当作单像素纹理，沿用同一份本机 TTF 或游戏字形遮罩。
    private BufferedImage solid(String color) {
        if (color.length() != 7 || color.charAt(0) != '#') return null;
        if (colors == null) colors = new java.util.LinkedHashMap<>();
        if (colors.containsKey(color)) return colors.get(color);
        // 长变色动画淘汰最早使用的色片，不能在第 257 种颜色后永久失去字形裁切。
        if (colors.size() >= 256) colors.remove(colors.keySet().iterator().next());
        try {
            BufferedImage sample = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            sample.setRGB(0, 0, 0xff000000 | Integer.parseInt(color.substring(1), 16));
            colors.put(color, sample);
            return sample;
        } catch (NumberFormatException invalid) { return null; }
    }

    // 每个单元绕自身包围盒中心变换。对称两字可同批启动，依然有各自的旋转中心。
    void draw(Painter painter, Pose pose, float x, float y, float factor, long millis, TitleFont.Glyph[] glyphs) {
        float pad = inset * factor, w = width * factor, h = height * factor;
        float leftEdge = x + (w + 2 * pad) * (pose.inset - .5f);
        float span = (w + 2 * pad) * (pose.right() - pose.inset);
        float background = clamp((format.background + pose.background) / 100);
        int ink = Integer.parseInt((pose.inkColor == null ? format.ink : pose.inkColor).substring(1), 16);
        // 明确设置的底色优先；旧图层仍在 CPU 后端补半透明黑底。
        if (background > 0 || format.cpuBackground && painter.cpu()) {
            int rgb = background == 0 ? 0 : ink;
            float alpha = pose.alpha * (background == 0 ? .5f : background);
            painter.box(leftEdge, y - pad / 2, span, h + pad,
                    (Math.round(alpha * 255) << 24) | rgb);
        }
        if (decorated) painter.decoration(leftEdge, y + h + factor, span, pose.alpha);
        TitleUnits u = pose.units;
        float reveal = pose.reveal * cells.size();
        // 一行大字先一起写入图集，避免每个新字都使绘制端重新上传整页。
        TitleFont face = painter.typeface();
        if (glyphs == null && face != null && face.detailed(scale * factor)) {
            for (int i = 0; i < cells.size() && i < reveal; i++)
                face.display(cells.get(i).text.text, scale * factor);
        }
        for (int first = 0; first < cells.size() && first < reveal;) {
            Cell cell = cells.get(first);
            float left = cell.x, right = left + cell.advance * scale, top = cell.y, bottom = top + lineHeight * scale;
            int next = first + 1;
            if (pose.plan != null) {
                while (next < cells.size() && pose.plan.unit(cell.index) == pose.plan.unit(cells.get(next).index)) {
                    Cell other = cells.get(next++);
                    left = Math.min(left, other.x);
                    right = Math.max(right, other.x + other.advance * scale);
                    top = Math.min(top, other.y);
                    bottom = Math.max(bottom, other.y + lineHeight * scale);
                }
            }
            float remaining = pose.plan == null ? 0 : 1 - pose.plan.progress(cell.index, pose.ms);
            float zoom = Math.max(0, 1 + (u.scale - 1) * remaining);
            float angle = remaining * u.rotation;
            float alpha = pose.alpha * clamp(1 + (u.opacity - 1) * remaining);
            if (alpha * 255 >= 4 && zoom > 0) {
                float cx = (left + right) / 2, cy = (top + bottom) / 2;
                float px = x + (cx + u.x * remaining) * factor, py = y + (cy + u.y * remaining) * factor;
                if (angle != 0) painter.begin(px, py, angle, 1);
                try {
                    for (int i = first; i < next && i < reveal; i++) {
                        Cell current = cells.get(i);
                        float glyphAlpha = alpha * current.opacity;
                        if (glyphAlpha * 255 < 4) continue;
                        // 按最终字框与中心区域的交叠比例显现，换行和组合字符不改变擦除方向。
                        float coverage = Math.min(1, reveal - i);
                        TitleFont.Glyph glyph = glyphs == null ? null : glyphs[i];
                        boolean cut = false;
                        if (format.backdrop.glyphCrop && glyph != null && (pose.inset > 0 || coverage < 1)) {
                            // 裁切边界从布局空间反算到图集像素，负边距和移动纹理仍沿用原采样起点。
                            float edge = width * (.5f - pose.inset);
                            int from = pose.inset == 0 ? 0 : Math.max(0,
                                    Math.round((-edge - current.x) * TitleFont.SCALE / scale) - glyph.dx);
                            int to = pose.inset == 0 ? glyph.width : Math.min(glyph.width,
                                    Math.round((edge - current.x) * TitleFont.SCALE / scale) - glyph.dx);
                            if (coverage < 1) to = Math.min(to,
                                    Math.round(current.advance * coverage * TitleFont.SCALE) - glyph.dx);
                            if (to <= from) continue;
                            cut = from > 0 || to < glyph.width;
                            if (cut) glyph = glyph.region(from, 0, to - from, glyph.height, true);
                            coverage = 1;
                        } else if (pose.inset > 0) {
                            float edgeX = width * (.5f - pose.inset);
                            float cellWidth = Math.max(.1f, current.advance * scale);
                            float inside = Math.min(current.x + cellWidth, edgeX) - Math.max(current.x, -edgeX);
                            if (inside <= 0) continue;
                            coverage *= Math.min(1, inside / cellWidth);
                        }
                        float wave = pose.wave == 0 ? 0 : pose.wave * (float) Math.sin(i * .8 - pose.ms * .008);
                        float gap = pose.spacing * current.distance * scale;
                        float dx = current.x - cx + (format.vertical ? wave : gap);
                        float dy = current.y - cy + (format.vertical ? gap : wave);
                        float gx = px + dx * zoom * factor, gy = py + dy * zoom * factor;
                        // 切口不能再叠加一整枚未裁切的描边或阴影，否则会漏出尚未揭开的笔画。
                        if (cut) painter.sprite(glyph, gx, gy, scale * zoom * factor, glyphAlpha, false);
                        else drawGlyph(painter, pose, current, i, gx, gy, scale * zoom * factor,
                                glyphAlpha * coverage, millis, factor, glyph);
                    }
                } finally {
                    if (angle != 0) painter.end();
                }
            }
            first = next;
        }
        // 粒子位置只依赖片段时钟和序号，倒拖播放头与从头播放得到相同结果。
        for (int i = 0; i < Math.round(pose.particles); i++) {
            double age = (pose.ms / 1300.0 + i * .61803399) % 1;
            float px = x + (float) (Math.sin(i * 32.413) * (w / 2 + pad) + Math.sin(age * 6 + i) * 2 * factor);
            float py = y + h - (float) (age * (h + pad));
            int a = (int) (pose.alpha * Math.sin(Math.PI * age) * 220);
            painter.box(px, py, factor, factor, (a << 24) | 0xffffff);
        }
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    private void drawGlyph(Painter painter, Pose pose, Cell cell, int i, float x, float y, float scale,
                           float alpha, long millis, float factor, TitleFont.Glyph texture) {
        if (alpha * 255 < 4) return;
        Part text = tinted(cell, i, pose);
        float glow = Math.min(8, format.glow + pose.glow), edge = Math.min(8, format.outline + pose.outline);
        // 旧平台也支持的有限次偏移采样，开销不随效果半径平方增长。
        if (glow > 0) {
            ring(painter, text, i, x, y, scale, alpha * .09f, millis, glow * factor);
            ring(painter, text, i, x, y, scale, alpha * .16f, millis, glow * factor * .5f);
        }
        if (edge > 0) {
            Part outline = pose.inkColor == null ? cell.edge : new Part(text.text, pose.inkColor);
            ring(painter, outline, i, x, y, scale, alpha, millis, edge * factor);
        }
        if (pose.blur > 0) {
            float mix = Math.min(1, pose.blur);
            ring(painter, text, i, x, y, scale, alpha * mix / 8, millis, pose.blur * factor * .5f);
            alpha *= 1 - .75f * mix;
        }
        if (alpha * 255 < 4) return;
        if (texture != null) painter.sprite(texture, x, y, scale, alpha, format.shadow);
        else painter.glyph(text, i, x, y, scale, alpha, millis, format.shadow);
    }

    private static void ring(Painter painter, Part part, int i, float x, float y, float scale, float alpha,
                             long millis, float radius) {
        if (alpha * 255 < 4) return;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                float r = a * b == 0 ? radius : radius * .70710678f;
                painter.glyph(part, i, x + a * r, y + b * r, scale, alpha, millis, false);
            }
        }
    }
}
