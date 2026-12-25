package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 九宫格按原稿像素设置，联合框的内边距按 GUI 像素设置。四边顺序均为左、上、右、下。 */
public final class TitleBackdrop {
    public boolean nineSlice, union, glyphCrop;
    public int minHeight, maxHeight;
    public final int[] slice = new int[4], padding = new int[4];
    public final List<Layer> targets = new ArrayList<>();

    boolean used() {
        if (nineSlice || union || glyphCrop || minHeight != 0 || maxHeight != 0 || !targets.isEmpty()) return true;
        for (int i = 0; i < 4; i++) if (slice[i] != 0 || padding[i] != 0) return true;
        return false;
    }

    static boolean used(TitleProject project) {
        for (TitleProject.Style style : project.styles)
            for (Layer layer : style.layers) if (layer.format.backdrop.used()) return true;
        for (List<Layer> rows : project.components)
            for (Layer layer : rows) if (layer.format.backdrop.used()) return true;
        return false;
    }

    TitleBackdrop copy() {
        TitleBackdrop result = new TitleBackdrop();
        result.nineSlice = nineSlice;
        result.union = union;
        result.glyphCrop = glyphCrop;
        result.minHeight = minHeight;
        result.maxHeight = maxHeight;
        System.arraycopy(slice, 0, result.slice, 0, 4);
        System.arraycopy(padding, 0, result.padding, 0, 4);
        result.targets.addAll(targets);
        return result;
    }

    boolean sameAs(TitleBackdrop other) {
        return nineSlice == other.nineSlice && union == other.union && glyphCrop == other.glyphCrop
                && minHeight == other.minHeight && maxHeight == other.maxHeight
                && Arrays.equals(slice, other.slice) && Arrays.equals(padding, other.padding)
                && targets.size() == other.targets.size();
    }

    void remap(List<Layer> source, List<Layer> copies) {
        // 跨组件只保留内部参照，全部断开时仍保持联合模式，让背景收起。
        for (int i = targets.size() - 1; i >= 0; i--) {
            int index = source.indexOf(targets.get(i));
            if (index < 0) targets.remove(i);
            else targets.set(i, copies.get(index));
        }
    }

    void validate(Layer owner, List<Layer> layers) {
        if (maxHeight != 0 && maxHeight < minHeight) throw new IllegalArgumentException("maxHeight");
        if ((union || nineSlice) && owner.source != TitleProject.Source.IMAGE)
            throw new IllegalArgumentException("backdrop");
        for (Layer target : targets) {
            if (!TitleFollow.accepts(layers, owner, target)) throw new IllegalArgumentException("targets");
        }
    }
}
