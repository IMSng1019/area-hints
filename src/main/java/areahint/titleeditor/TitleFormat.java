package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;

import java.util.ArrayList;
import java.util.List;

/** 文字图层的静态排版约束。尺寸以游戏 GUI 像素为单位，字距与行距随字号缩放。 */
public final class TitleFormat {
    public enum Align { LEFT, CENTER, RIGHT }
    public enum Fit { AUTO, SHRINK, WRAP, MANUAL, MATCH_WIDTH }
    public enum Anchor { FLOW, SCREEN, GROUP, LAYER }

    public String font = "", ink = "#101820", gradient = "";
    public Align align = Align.CENTER;
    public Fit fit = Fit.AUTO;
    public Anchor anchor = Anchor.FLOW;
    public boolean vertical, shadow = true;
    public int spacing, leading = 2, minWidth, maxWidth, padding = 6;
    public int outline, glow, background, pivotX = 50, pivotY = 50;
    public Layer relative;

    private static final TitleFormat DEFAULT = new TitleFormat();

    public TitleFormat copy() {
        TitleFormat f = new TitleFormat();
        f.font = font;
        f.ink = ink;
        f.gradient = gradient;
        f.align = align;
        f.fit = fit;
        f.anchor = anchor;
        f.vertical = vertical;
        f.shadow = shadow;
        f.spacing = spacing;
        f.leading = leading;
        f.minWidth = minWidth;
        f.maxWidth = maxWidth;
        f.padding = padding;
        f.outline = outline;
        f.glow = glow;
        f.background = background;
        f.pivotX = pivotX;
        f.pivotY = pivotY;
        f.relative = relative;
        return f;
    }

    boolean standard() { return sameAs(DEFAULT) && font.isEmpty(); }

    // 字体单独兼容旧设置。跨工程的引用比较由所属图层列表按目标位置完成。
    boolean sameAs(TitleFormat f) {
        return ink.equals(f.ink) && gradient.equals(f.gradient) && align == f.align && fit == f.fit
                && anchor == f.anchor && vertical == f.vertical && shadow == f.shadow && spacing == f.spacing
                && leading == f.leading && minWidth == f.minWidth && maxWidth == f.maxWidth && padding == f.padding
                && outline == f.outline && glow == f.glow && background == f.background
                && pivotX == f.pivotX && pivotY == f.pivotY;
    }

    // 使用对象引用，重新排列轨道不会改绑；仅在写入工程和组件时转换为局部下标。
    static boolean accepts(List<Layer> layers, Layer owner, Layer candidate) {
        for (int i = 0; candidate != null && i < layers.size(); i++) {
            if (candidate == owner) return false;
            candidate = parent(layers, candidate);
            if (candidate == null) return true;
        }
        return false;
    }

    static Layer parent(List<Layer> layers, Layer layer) {
        if (layer.format.anchor == Anchor.LAYER) return layer.format.relative;
        if (layer.format.anchor == Anchor.GROUP) return groupParent(layers, layer);
        return null;
    }

    static Layer groupParent(List<Layer> layers, Layer layer) {
        if (layer.group != 0) {
            for (Layer peer : layers) {
                if (peer != layer && peer.group == layer.group && peer.format.anchor != Anchor.GROUP) return peer;
            }
        }
        return null;
    }

    static void detach(List<Layer> layers) {
        for (Layer item : layers) {
            TitleFormat f = item.format;
            if (f.anchor == Anchor.LAYER && !layers.contains(f.relative)
                    || f.anchor == Anchor.GROUP && !accepts(layers, item, groupParent(layers, item))) {
                f.anchor = Anchor.FLOW;
                f.relative = null;
            }
        }
    }

    // 保存组件和复制组时只保留内部关系，不把其他层或它们绑定的世界数据带进组件。
    static List<Layer> copies(List<Layer> layers) {
        List<Layer> result = new ArrayList<>();
        for (Layer layer : layers) result.add(layer.copy());
        for (Layer layer : result) {
            int index = layers.indexOf(layer.format.relative);
            layer.format.relative = index < 0 ? null : result.get(index);
        }
        detach(result);
        return result;
    }
}
