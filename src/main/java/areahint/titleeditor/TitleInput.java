package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/** 共享输入框。首次输入覆盖原值，移动光标后按选区替换，离开焦点才合并为一次工程修改。 */
final class TitleInput {
    final String id, original;
    private final int limit;
    private final Consumer<String> update;
    private final Deque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String text;
    private int anchor, cursor, first;
    private BigDecimal step, min, max;
    private boolean dragged;
    private int[] stops;
    private char high;
    boolean invalid;

    private static final class Edit {
        final String text;
        final int anchor, cursor;

        Edit(TitleInput field) {
            text = field.text;
            anchor = field.anchor;
            cursor = field.cursor;
        }
    }

    TitleInput(String id, String original, int limit, Consumer<String> update) {
        this.id = id;
        this.text = this.original = original;
        this.limit = limit;
        this.update = update;
        selectAll();
    }

    String value() { return text; }
    void cancel() { if (invalid || !text.equals(original)) update.accept(original); }
    void selectAll() { anchor = 0; cursor = text.length(); }
    private int left() { return Math.min(anchor, cursor); }
    private int right() { return Math.max(anchor, cursor); }

    private void set(String value) {
        text = value;
        try {
            // 可拖动数值只支持普通小数，避免极端指数输入在微调时展开为超长字符串。
            if (step != null && !value.equals(original) && !value.matches("[+-]?(?:[0-9]+[.]?[0-9]*|[.][0-9]+)"))
                throw new IllegalArgumentException();
            update.accept(value);
            invalid = false;
        } catch (IllegalArgumentException incomplete) {
            invalid = true;
            update.accept(original);
        }
    }

    private void restore(Deque<Edit> source, Deque<Edit> target) {
        if (source.isEmpty()) return;
        target.push(new Edit(this));
        Edit edit = source.pop();
        cursor = edit.cursor;
        anchor = edit.anchor;
        set(edit.text);
    }

    private void replace(int a, int b, String insertion) {
        // 粘贴过长时整段拒绝，不能把截短的数字、色号或文件名当成有效输入。
        if (insertion.length() > limit * 2) return;
        String next = text.substring(0, a) + insertion + text.substring(b);
        if (next.codePointCount(0, next.length()) > limit || id.equals("project_name") && next.length() > 80) return;
        if (!next.equals(text)) {
            if (undo.size() == 64) undo.removeLast();
            undo.push(new Edit(this));
            redo.clear();
        }
        cursor = anchor = a + insertion.length();
        set(next);
    }

    // 初次按下时的数值是拖动基准，反向拖回原点没有累计误差，也不会留下撤销步骤。
    void numeric(float increment, float lower, float upper) {
        step = new BigDecimal(Float.toString(increment));
        min = new BigDecimal(Float.toString(lower));
        max = new BigDecimal(Float.toString(upper));
    }

    private String adjusted(String base, int delta) {
        BigDecimal value = new BigDecimal(base).add(step.multiply(BigDecimal.valueOf(delta))).max(min).min(max);
        return value.stripTrailingZeros().toPlainString();
    }

    void drag(int dx, boolean shift) {
        if (Math.abs(dx) < 3 && !dragged) return;
        dragged = true;
        String next = dx == 0 ? original : adjusted(original, dx / 2 * (shift ? 10 : 1));
        if (!text.equals(next)) set(next);
        cursor = anchor = text.length();
    }

    boolean dragged() { return dragged; }

    private void insert(String value) { replace(left(), right(), value); }
    private boolean multiline() { return id.equals("fixed") || id.equals("preview_subtitle"); }

    boolean type(int cp) {
        if (Character.isISOControl(cp) || !Character.isValidCodePoint(cp)) return false;
        // 旧版回调把补充平面字符分为两次 char 事件，半个代理对不进入草稿或撤销栈。
        if (cp >= Character.MIN_HIGH_SURROGATE && cp <= Character.MAX_HIGH_SURROGATE) {
            high = (char) cp;
            return true;
        }
        if (cp >= Character.MIN_LOW_SURROGATE && cp <= Character.MAX_LOW_SURROGATE) {
            if (high == 0) return true;
            cp = Character.toCodePoint(high, (char) cp);
        }
        high = 0;
        insert(new String(Character.toChars(cp)));
        return true;
    }

    private void paste(String value) {
        if (value == null || value.isEmpty() || value.length() > limit * 2 + 2) return;
        if (multiline()) value = value.replace("\r\n", "\n").replace('\r', '\n');
        else if (!id.equals("project_name") && !id.endsWith("_search") && !id.equals("preview_name")) value = value.trim();
        if (value.isEmpty()) return;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (Character.isISOControl(cp) && !(cp == '\n' && multiline())
                    || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) return;
            i += Character.charCount(cp);
        }
        insert(value);
    }

    private int move(int direction, boolean word) {
        int at = cursor;
        while (at != (direction < 0 ? 0 : text.length())) {
            at = text.offsetByCodePoints(at, direction);
            if (!word || at == 0 || at == text.length()) break;
            if (Character.isWhitespace(text.codePointBefore(at)) && !Character.isWhitespace(text.codePointAt(at))) break;
        }
        return at;
    }

    boolean key(TitleEditorPanel panel, int key, boolean ctrl, boolean shift) {
        high = 0;
        if (ctrl) {
            switch (key) {
                case 65: selectAll(); return true;
                case 67: case 88:
                    if (left() < right() && panel.copy(text.substring(left(), right())) && key == 88) insert("");
                    return true;
                case 86: paste(panel.paste()); return true;
                case 89: case 90:
                    if (key == 89 || shift) restore(redo, undo);
                    else restore(undo, redo);
                    return true;
            }
        }
        switch (key) {
            case 257: case 335:
                if (!shift || !multiline()) return false;
                insert("\n");
                return true;
            case 264: case 265:
                if (step == null) return false;
                if (!invalid) {
                    String number = adjusted(text, (key == 265 ? 1 : -1) * (shift ? 10 : 1));
                    replace(0, text.length(), number);
                    selectAll();
                }
                return true;
            case 259: case 261:
                if (left() < right()) insert("");
                else if (key == 259 && cursor > 0) replace(move(-1, ctrl), cursor, "");
                else if (key == 261 && cursor < text.length()) replace(cursor, move(1, ctrl), "");
                return true;
            case 268: cursor = 0; break;
            case 269: cursor = text.length(); break;
            case 263: case 262:
                if (!shift && cursor != anchor) cursor = key == 263 ? left() : right();
                else cursor = move(key == 263 ? -1 : 1, ctrl);
                break;
            default: return false;
        }
        if (!shift) anchor = cursor;
        return true;
    }

    // 只记录可见文字的像素位置，不持有宿主上一帧的绘图对象。
    void draw(Canvas c, int x, int y, int w, int h) {
        String shown = text.replace('\n', '↵');
        int room = Math.max(1, w - 7);
        first = Math.min(first, cursor);
        if (first > 0 && first < shown.length() && Character.isLowSurrogate(shown.charAt(first))) first--;
        while (first < cursor && c.width(shown.substring(first, cursor)) > room) first = shown.offsetByCodePoints(first, 1);
        while (first > 0) {
            int prior = shown.offsetByCodePoints(first, -1);
            if (c.width(shown.substring(prior, cursor)) > room) break;
            first = prior;
        }
        int end = cursor, start = x + 3;
        stops = new int[text.length() + 1];
        stops[first] = start;
        for (int i = first; i < text.length();) {
            int next = text.offsetByCodePoints(i, 1);
            int size = c.width(shown.substring(first, next));
            if (size > room) break;
            stops[next] = start + size;
            end = i = next;
        }
        int l = stops[Math.max(first, left())], r = stops[Math.min(end, right())];
        if (l < r) c.box(l, y + 1, r, y + h - 1, 0xff355d89);
        c.text(shown.substring(first, end), start, y + (h - 8) / 2, TitleEditorPanel.WHITE);
        c.box(stops[cursor], y + 1, stops[cursor] + 1, y + h - 1, TitleEditorPanel.ACCENT);
    }

    void point(int x, boolean extend) {
        if (stops == null || stops.length != text.length() + 1) return;
        cursor = first;
        for (int i = first; i < stops.length; i++) {
            if (stops[i] > 0 && Math.abs(x - stops[i]) < Math.abs(x - stops[cursor])) cursor = i;
        }
        if (!extend) anchor = cursor;
    }
}
