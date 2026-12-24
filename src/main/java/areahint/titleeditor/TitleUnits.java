package areahint.titleeditor;

import areahint.titleeditor.TitleContext.Part;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** 片段只保存一份单元动画。文字、分行和批次表由本次命中的内容临时生成。 */
public final class TitleUnits {
    public enum Target { OFF, ALL, CHARACTER, WORD, LINE, LEVEL }
    public enum Order { FORWARD, REVERSE, OUTWARD, INWARD, RANDOM }
    public enum Pace { TOTAL, INTERVAL, ADAPTIVE }

    public Target target = Target.OFF;
    public Order order = Order.FORWARD;
    public Pace pace = Pace.TOTAL;
    public int from, to = 100, center = 50, seed, durationMs = 200, intervalMs = 50;
    public boolean spaces, separators;
    public float x, y = 8, scale = 1, rotation, opacity;
    public TitleAnimation.Key curve = new TitleAnimation.Key(0, 0);

    private static final TitleUnits DEFAULT = new TitleUnits();
    private static final String[] COLORS = {
            "#000000", "#0000AA", "#00AA00", "#00AAAA", "#AA0000", "#AA00AA", "#FFAA00", "#AAAAAA",
            "#555555", "#5555FF", "#55FF55", "#55FFFF", "#FF5555", "#FF55FF", "#FFFF55", "#FFFFFF"
    };

    public boolean enabled() { return target != Target.OFF; }

    // 暂时关闭选择器也保留作者调好的参数，只有完全默认的片段才可按旧格式存盘。
    public boolean empty() { return sameAs(DEFAULT); }

    public boolean sameAs(TitleUnits other) {
        return target == other.target && order == other.order && pace == other.pace && from == other.from
                && to == other.to && center == other.center && seed == other.seed && durationMs == other.durationMs
                && intervalMs == other.intervalMs && spaces == other.spaces && separators == other.separators
                && x == other.x && y == other.y && scale == other.scale && rotation == other.rotation
                && opacity == other.opacity && curve.sameAs(other.curve);
    }

    public TitleUnits copy() {
        TitleUnits result = new TitleUnits();
        result.target = target;
        result.order = order;
        result.pace = pace;
        result.from = from;
        result.to = to;
        result.center = center;
        result.seed = seed;
        result.durationMs = durationMs;
        result.intervalMs = intervalMs;
        result.spaces = spaces;
        result.separators = separators;
        result.x = x;
        result.y = y;
        result.scale = scale;
        result.rotation = rotation;
        result.opacity = opacity;
        result.curve = curve.copy();
        return result;
    }

    /** 一个可独立测量的字素或一个换行标记。颜色码已独立解析，其余格式随字素交给平台。 */
    public static final class Glyph {
        public final String text, color;
        public final boolean newline, space, separator;
        public final int part;
        private final int word;

        boolean sameWord(Glyph other) {
            return part == other.part && word == other.word;
        }

        private Glyph(String value, Format format, int part, int word) {
            int cp = value.codePointAt(0);
            newline = cp == '\n';
            space = !newline && (Character.isSpaceChar(cp) || Character.isWhitespace(cp));
            int type = Character.getType(cp);
            // 键帽表情的首码点可能是标点，整个表情依然是一个可见字符。
            separator = (type >= Character.DASH_PUNCTUATION && type <= Character.OTHER_PUNCTUATION
                    || type == Character.INITIAL_QUOTE_PUNCTUATION || type == Character.FINAL_QUOTE_PUNCTUATION
                    || cp == '|') && value.indexOf('\u20E3') < 0;
            text = newline || format.style.isEmpty() ? value : format.style + value;
            color = format.color;
            this.part = part;
            this.word = word;
        }
    }

    private static final class Format {
        final int offset;
        final String color, style;

        Format(int offset, String color, String style) {
            this.offset = offset;
            this.color = color;
            this.style = style;
        }
    }

    // 先剥离格式，再按可见字符串断字和断词，防止变色把同一单词或组合字符切开。
    private static String plain(Part part, List<Format> formats) {
        String text = part.text;
        String color = part.color, style = "";
        formats.add(new Format(0, color, style));
        if (text.indexOf('§') < 0 && text.indexOf('\r') < 0 && text.indexOf('\u2028') < 0
                && text.indexOf('\u2029') < 0) return text;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '§') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') continue;
                out.append(c == '\r' || c == '\u2028' || c == '\u2029' ? '\n' : c);
                continue;
            }
            if (++i == text.length()) break;
            char code = Character.toLowerCase(text.charAt(i));
            int index = Character.digit(code, 16);
            if (index >= 0 || code == 'r') {
                color = index < 0 ? part.color : COLORS[index];
                style = "";
            } else if ("klmno".indexOf(code) >= 0) {
                if (style.indexOf(code) < 0) style += "§" + code;
            } else if (code == 'x' && i + 12 < text.length()) {
                // 部分服务端用六个带前缀的十六进制位表示一个 RGB 颜色。
                StringBuilder hex = new StringBuilder("#");
                for (int j = i + 1; j < i + 13; j += 2) {
                    if (text.charAt(j) != '§' || Character.digit(text.charAt(j + 1), 16) < 0) break;
                    hex.append(text.charAt(j + 1));
                }
                if (hex.length() != 7) continue;
                i += 12;
                color = hex.toString();
                style = "";
            } else {
                // 无效格式码不能吞掉后面的补充平面字符或换行。
                i--;
                continue;
            }
            formats.add(new Format(out.length(), color, style));
        }
        return out.toString();
    }

    // 旧 Java 的字符边界会分开肤色、变体、旗帜和零宽连接符表情，补齐这些边界。
    private static boolean joined(String text, int start, int boundary) {
        if (boundary >= text.length()) return false;
        int before = text.codePointBefore(boundary), after = text.codePointAt(boundary);
        if (before == '\n' || after == '\n') return false;
        if (after >= 0x1F1E6 && after <= 0x1F1FF && before >= 0x1F1E6 && before <= 0x1F1FF) {
            return boundary - start == Character.charCount(before);
        }
        int type = Character.getType(after);
        return after == 0x200D || before == 0x200D && boundary - start > 1 && pictograph(after)
                || after >= 0x1F3FB && after <= 0x1F3FF || after >= 0xE0020 && after <= 0xE007F
                || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    // 独立的连接符不能把后面的汉字吞掉，仅在旧版需要补合连接符表情时使用。
    private static boolean pictograph(int cp) {
        return cp >= 0x1F000 && cp <= 0x1FAFF
                || cp >= 0x2000 && cp < 0x3000 && Character.getType(cp) == Character.OTHER_SYMBOL;
    }

    public static List<Glyph> split(List<Part> parts) {
        List<Glyph> result = new ArrayList<>();
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        BreakIterator words = BreakIterator.getWordInstance(Locale.ROOT);
        for (int part = 0; part < parts.size(); part++) {
            List<Format> formats = new ArrayList<>();
            String text = plain(parts.get(part), formats);
            chars.setText(text);
            words.setText(text);
            int start = 0, wordEnd = words.next(), format = 0;
            for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
                if (joined(text, start, end)) continue;
                while (wordEnd != BreakIterator.DONE && wordEnd <= start) wordEnd = words.next();
                while (format + 1 < formats.size() && formats.get(format + 1).offset <= start) format++;
                int cp = text.codePointAt(start);
                // 单独的零宽格式控制符不产生占位或节拍，字素内部的连接符原样传给绘制端。
                if (Character.getType(cp) != Character.FORMAT && (!Character.isISOControl(cp) || cp == '\n' || cp == '\t')) {
                    result.add(new Glyph(text.substring(start, end), formats.get(format), part, wordEnd));
                }
                start = end;
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** lines 按字素索引给出排版后的行号（竖排时为列号），为空则仅按原文换行。 */
    public Plan plan(List<Glyph> glyphs, int[] lines, long enterMs) {
        int[] groups = new int[glyphs.size()];
        Arrays.fill(groups, -1);
        int count = 0, line = 0, lastLine = -1;
        Glyph previous = null;
        for (int i = 0; enabled() && i < groups.length; i++) {
            Glyph glyph = glyphs.get(i);
            if (glyph.newline) {
                line++;
                continue;
            }
            if (lines != null) line = lines[i];
            // 不占拍的间隔随上一个可见单元运动，开头的间隔随第一个单元。
            if (glyph.space && !spaces || glyph.separator && !separators) {
                groups[i] = target == Target.LINE && line != lastLine ? count : Math.max(0, count - 1);
                continue;
            }
            if (previous == null || target == Target.CHARACTER
                    || target == Target.LEVEL && previous.part != glyph.part
                    || target == Target.WORD && !previous.sameWord(glyph)
                    || target == Target.LINE && line != lastLine) count++;
            groups[i] = count - 1;
            lastLine = line;
            previous = glyph;
        }
        // 按单元覆盖的百分比区间求交，非空小范围在单字标题上仍然有效。
        int first = (int) (count * (long) from / 100);
        int last = (int) ((count * (long) to + 99) / 100);
        int[] batches = new int[from >= to ? 0 : last - first];
        int size = order(batches);
        int[] unit = groups.clone();
        for (int i = 0; i < groups.length; i++) {
            int k = groups[i] - first;
            groups[i] = k < 0 || k >= batches.length ? -1 : batches[k];
        }
        return new Plan(this, groups, unit, size, enterMs);
    }

    private int order(int[] batches) {
        int n = batches.length;
        if (order == Order.OUTWARD || order == Order.INWARD) {
            // 每轮取距离相对中心最远的一端。整数比较保证偶数长度的对称单元严格同批。
            long pivot = (n - 1L) * center;
            int left = 0, right = n - 1, batch = 0;
            while (left <= right) {
                long a = Math.abs(left * 100L - pivot), b = Math.abs(right * 100L - pivot);
                if (a >= b) batches[left++] = batch;
                if (a <= b) batches[right--] = batch;
                batch++;
            }
            if (order == Order.OUTWARD) {
                for (int i = 0; i < n; i++) batches[i] = batch - 1 - batches[i];
            }
            return batch;
        }
        for (int i = 0; i < n; i++) batches[i] = order == Order.REVERSE ? n - 1 - i : i;
        if (order == Order.RANDOM) {
            Random random = new Random(seed);
            for (int i = n - 1; i > 0; i--) {
                int j = random.nextInt(i + 1), saved = batches[j];
                batches[j] = batches[i];
                batches[i] = saved;
            }
        }
        return n;
    }

    /** 批次表不含文字或字体，采样只看片段源时间，反复拖动播放头不会推进随机状态。 */
    public static final class Plan {
        public final int batches;
        public final long totalMs;
        private final int[] group, unit;
        private final long duration;
        private final TitleAnimation.Key curve;

        private Plan(TitleUnits units, int[] group, int[] unit, int batches, long enterMs) {
            this.batches = batches;
            this.group = group;
            this.unit = unit;
            curve = units.curve.copy();
            duration = Math.min(enterMs, units.durationMs);
            long span = duration + (batches - 1L) * units.intervalMs;
            if (batches == 0 || enterMs == 0) totalMs = 0;
            else if (batches == 1) totalMs = duration;
            else if (units.pace == Pace.INTERVAL) totalMs = Math.min(TitleTiming.MAX_PHASE_MS, span);
            else if (units.pace == Pace.ADAPTIVE) totalMs = Math.min(enterMs, span);
            else totalMs = enterMs;
        }

        public int batch(int index) { return group[index]; }
        int unit(int index) { return unit[index]; }

        public double startMs(int index) {
            if (batches < 2 || group[index] < 0) return 0;
            // 只在最终采样时使用小数，不把相邻启动间隔取整后再累加。
            return (double) (group[index] * (totalMs - duration)) / (batches - 1);
        }

        public float progress(int index, long ms) {
            if (group[index] < 0 || ms >= totalMs) return 1;
            double age = ms - startMs(index);
            if (age < 0) return 0;
            return age >= duration ? 1 : (float) curve.progress(age / duration);
        }
    }
}
