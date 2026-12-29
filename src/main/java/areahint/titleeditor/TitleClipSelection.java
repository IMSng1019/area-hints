package areahint.titleeditor;

import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 片段选择独立于画布图层选择。只操作选中的时间区间，保留原来的整层联动拖移。 */
final class TitleClipSelection {
    private final TitleWorkspace work;
    private final TitleTracksPanel tracks;
    private final Map<Clip, Part> picked = new LinkedHashMap<>();
    private Style owner;
    private Bundle clipboard;
    private Box box;
    private CopyDrag copy;
    private boolean active;
    private int top, step, visible, offset;

    // 一个片段只有一个所属轨道。音频除了时钟还需携带素材、淡化、音量包络等设置。
    private static final class Part {
        final Layer layer;
        final Track track;
        final TitleAudio.Clip sound;
        final Clip time;

        Part(Layer layer, Clip time) {
            this.layer = layer;
            this.time = time;
            track = null;
            sound = null;
        }

        Part(Track track, TitleAudio.Clip sound) {
            this.track = track;
            this.sound = sound;
            time = sound.time;
            layer = null;
        }

        boolean locked() { return layer == null ? track.locked : layer.locked; }
        int index() { return layer == null ? track.clips.indexOf(sound) : layer.clips.indexOf(time); }
        int owner(Style style) { return layer == null ? -1 - style.audio.indexOf(track) : style.layers.indexOf(layer); }
        boolean present(Style style) { return layer == null ? style.audio.contains(track) : style.layers.contains(layer); }
        Part copy() { return layer == null ? new Part(track, sound.copy()) : new Part(layer, time.copy()); }
        void remove() { if (layer == null) track.clips.remove(sound); else layer.clips.remove(time); }
        void add() { if (layer == null) track.clips.add(sound); else layer.clips.add(time); }
    }

    TitleClipSelection(TitleWorkspace work, TitleTracksPanel tracks) {
        this.work = work;
        this.tracks = tracks;
    }

    void reset() {
        active = false;
        picked.clear();
        box = null;
        copy = null;
    }

    private void sync() {
        if (owner != work.style()) {
            reset();
            clipboard = null;
            owner = work.style();
        }
        picked.values().removeIf(part -> part.locked() || work.studio.audio() && part.layer != null
                || !part.present(owner) || part.index() < 0);
    }

    boolean active() { return active; }
    boolean hasPicks() { return active && !picked.isEmpty(); }
    boolean canPaste() { return clipboard != null; }
    void clearClipboard() { clipboard = null; }
    boolean chosen(Clip clip) { return active && picked.containsKey(clip); }
    boolean groupMove(Clip clip) { return picked.size() > 1 && chosen(clip); }
    void keepAudioFocus() { active = true; }
    void focusAudio(Track track, TitleAudio.Clip sound) {
        reset();
        sync();
        active = true;
        if (sound != null) pick(new Part(track, sound));
    }
    void release() { box = null; copy = null; }

    void prepare(boolean lanes) {
        if (lanes) sync();
        else reset();
    }

    void highlight(Canvas c, int l, int y, int r, int h) {
        c.box(l, y, r, y + 1, 0xffffcd76);
        c.box(l, y + h - 1, r, y + h, 0xffffcd76);
        c.box(l, y, l + 1, y + h, 0xffffcd76);
        c.box(r - 1, y, r, y + h, 0xffffcd76);
    }

    // 与工程快照一起记录轨号和片段号，撤销后不再操作旧草稿的对象。
    int[] snapshot() {
        sync();
        int[] data = new int[1 + picked.size() * 2];
        data[0] = active ? 1 : 0;
        int i = 1;
        for (Part part : picked.values()) {
            data[i++] = part.owner(owner);
            data[i++] = part.index();
        }
        return data;
    }

    void restore(int[] data) {
        reset();
        sync();
        active = data[0] != 0;
        for (int i = 1; i < data.length; i += 2) {
            int id = data[i], index = data[i + 1];
            if (id >= 0) {
                if (work.studio.audio()) continue;
                Layer layer = owner.layers.get(id);
                pick(new Part(layer, layer.clips.get(index)));
            } else {
                Track track = owner.audio.get(-id - 1);
                pick(new Part(track, track.clips.get(index)));
            }
        }
    }

    private void pick(Part part) { if (!part.locked()) picked.put(part.time, part); }

    // 松手时再刷新属性栏，拖框经过其他行时不滚动轨道，也不把下一次打点留在原片段上。
    private void focusPicked() {
        if (picked.isEmpty()) return;
        Part first = picked.values().iterator().next();
        if (first.layer != null) work.selectClip(first.time);
        else work.audio.select(first.track, first.sound);
    }

    int layout(int top, int step, int visible, int offset, int count) {
        this.top = top;
        this.step = step;
        this.visible = visible;
        this.offset = offset;
        if (box != null) box.scroll(count);
        return this.offset;
    }

    void selectAll() {
        sync();
        tracks.razor = false;
        reset();
        active = true;
        if (!work.studio.audio()) for (Layer layer : owner.layers)
            if (!layer.locked) for (Clip clip : layer.clips) pick(new Part(layer, clip));
        for (Track track : owner.audio)
            if (!track.locked) for (TitleAudio.Clip sound : track.clips) pick(new Part(track, sound));
    }

    boolean press(TitleTrackAxis axis, Layer layer, Clip clip) {
        if (clip == null && !work.shift && !work.ctrl) work.select(layer, false);
        return press(axis, clip == null ? null : new Part(layer, clip));
    }

    boolean press(TitleTrackAxis axis, Track track, TitleAudio.Clip sound) {
        if (sound == null && !work.shift && !work.ctrl) work.audio.select(track, null);
        return press(axis, sound == null ? null : new Part(track, sound));
    }

    private boolean press(TitleTrackAxis axis, Part hit) {
        sync();
        if (work.shift || hit == null && !work.ctrl) {
            if (!work.shift) {
                reset();
                tracks.seek(axis.snap(axis.time(work.mouseX), null, true));
            }
            active = true;
            box = new Box(axis);
            if (hit != null && picked.remove(hit.time) == null) pick(hit);
            work.drag(box::move, this::focusPicked);
            return true;
        }
        // 默认选中的片段和刚点选的片段行为一致；在未选图层上仍保留 Ctrl 加选图层的操作。
        if (hit != null && work.ctrl && !active && !hit.locked()
                && (hit.layer == null ? work.audio.clip() == hit.sound : work.selected.size() == 1 && work.clip() == hit.time)) {
            picked.clear();
            pick(hit);
        }
        if (hit != null && work.ctrl && picked.containsKey(hit.time)
                && tracks.edge(axis, hit.time.start(owner), hit.time.end(owner)) == 0) {
            tracks.freeze(axis);
            work.transport.seek(work.transport.position(), owner);
            copy = new CopyDrag(axis, hit.time);
            work.drag(copy::move, copy::drop);
            return true;
        }
        if (hit != null && groupMove(hit.time) && !work.ctrl) {
            tracks.moveSelection(axis, hit.time, picked.keySet());
            return true;
        }
        // 普通点击只记住下次 Shift 加选的起点，单段修剪、音轨换轨和 Ctrl 整层联动照旧。
        reset();
        if (hit != null) pick(hit);
        return false;
    }

    /** Ctrl 拖动仅绘制副本轮廓。松手前原片段和参照它的其他轨道保持原状。 */
    private final class CopyDrag {
        final TitleTrackAxis axis;
        final int x = work.mouseX;
        final long start, length;
        long first = TitleTimeline.MAX_END_MS, limit = TitleTimeline.MAX_END_MS, delta;

        CopyDrag(TitleTrackAxis axis, Clip hit) {
            this.axis = axis;
            start = hit.start(owner);
            length = hit.length(owner);
            for (Clip clip : picked.keySet()) {
                long at = clip.start(owner);
                first = Math.min(first, at);
                limit = Math.min(limit, clip.latestStart(owner) - at);
            }
        }

        void move(int mx, int my) {
            TitleTrackAxis.Alignment match = axis.align(start + axis.delta(mx - x), length,
                    work.transport.position(), Collections.emptySet(), -1);
            delta = Math.abs(mx - x) < 2 ? 0 : Math.max(-first, Math.min(limit, match.time - start));
            tracks.feedback(match, start + delta, start + delta + length, 0, work.t("duplicate") + " · ");
        }

        void draw(Canvas c) {
            if (delta == 0) return;
            int layers = work.studio.audio() ? 0 : owner.layers.size();
            for (Part part : picked.values()) {
                int row = layers - 1 - part.owner(owner) - offset;
                if (row < 0 || row >= visible) continue;
                int l = Math.max(axis.x, axis.pixel(part.time.start(owner) + delta));
                int r = Math.min(axis.right + 1, axis.pixel(part.time.end(owner) + delta));
                if (l >= r) continue;
                int y = top + row * step;
                c.box(l, y, r, y + step - 1, 0x8851c8ae);
                highlight(c, l, y, r, step - 1);
            }
        }

        void drop() { if (delta != 0) new Bundle().paste(first + delta); }
    }

    private final class Box {
        final TitleTrackAxis axis;
        final Map<Clip, Part> before = new LinkedHashMap<>(picked);
        final int x = work.mouseX, y = work.mouseY;
        final int first = row(y);
        int left, right, last;
        long nextScroll;
        boolean moved;

        Box(TitleTrackAxis axis) { this.axis = axis; }

        int row(int my) { return offset + Math.max(0, Math.min(visible - 1, (my - top) / step)); }

        void move(int mx, int my) {
            if (!moved && Math.abs(mx - x) < 2 && Math.abs(my - y) < 2) return;
            moved = true;
            left = Math.max(axis.x - 2, Math.min(x, mx));
            right = Math.min(axis.right + 2, Math.max(x, mx));
            last = row(my);
            picked.clear();
            picked.putAll(before);
            int layers = work.studio.audio() ? 0 : owner.layers.size();
            for (int i = Math.min(first, last); i <= Math.max(first, last); i++) {
                if (i < layers) {
                    Layer layer = owner.layers.get(layers - 1 - i);
                    if (!layer.locked) for (Clip clip : layer.clips) include(new Part(layer, clip));
                } else if (i - layers < owner.audio.size()) {
                    Track track = owner.audio.get(i - layers);
                    if (!track.locked) for (TitleAudio.Clip sound : track.clips) include(new Part(track, sound));
                }
            }
        }

        void include(Part part) {
            if (axis.pixel(part.time.end(owner)) <= left || axis.pixel(part.time.start(owner)) > right) return;
            if (before.containsKey(part.time)) picked.remove(part.time);
            else pick(part);
        }

        // 起点保存完整行号，翻过一屏后仍从原始选框计算，不丢失已移出视口的行。
        void scroll(int count) {
            if (!moved || work.now < nextScroll) return;
            if (work.mouseY < top && offset > 0) offset--;
            else if (work.mouseY >= top + visible * step && offset + visible < count) offset++;
            else return;
            nextScroll = work.now + 110;
            move(work.mouseX, work.mouseY);
        }

        void draw(Canvas c) {
            if (!moved) return;
            int t = top + Math.max(0, Math.min(first, last) - offset) * step;
            int b = top + Math.min(visible, Math.max(first, last) - offset + 1) * step;
            if (b <= t || left > right) return;
            c.box(left, t, right + 1, b, 0x4040bbdd);
            c.box(left, t, right + 1, t + 1, ACCENT);
            c.box(left, b - 1, right + 1, b, ACCENT);
            c.box(left, t, left + 1, b, ACCENT);
            c.box(right, t, right + 1, b, ACCENT);
        }
    }

    void overlay(Canvas c) {
        if (box != null) box.draw(c);
        if (copy != null) copy.draw(c);
    }

    void span(TitleTracksPanel.Span span) {
        sync();
        for (Clip clip : picked.keySet()) span.include(owner, clip);
    }

    void renameTrack() {
        sync();
        if (hasPicks()) {
            Part first = picked.values().iterator().next();
            work.finder.rename(first.layer, first.track);
        } else if (work.studio.audio()) work.finder.rename(null, work.audio.track());
        else work.finder.rename(work.layer(), null);
    }

    void menu(long time) {
        TitleTimelineMenu menu = tracks.menu;
        menu.open(work.t("clip") + " × " + picked.size(), time);
        menu.add("loop_selection", work.t("loop_selection"), tracks::loopSelection);
        if (picked.keySet().stream().anyMatch(c -> c.start(owner) < time && time < c.end(owner)))
            menu.add("split", work.t("split_here"), () -> { tracks.seek(time); split(); });
        menu.add("duplicate", work.t("duplicate"), () -> edit(68));
        menu.add("remove", work.t("remove"), () -> edit(261));
        menu.add("clear", work.t("help_deselect"), this::reset);
    }

    void tools(Canvas c, int x, int y, int w) {
        int cell = w / 6;
        String count = work.t("clip") + " × " + picked.size();
        work.panel.label(c, count, x + 3, y + 3, cell - 4, ACCENT);
        work.button(c, "clips_back", "←", x + cell, y, cell - 1, 15, false, () -> nudge(work.shift ? -10 : -1));
        work.button(c, "clips_forward", "→", x + cell * 2, y, cell - 1, 15, false, () -> nudge(work.shift ? 10 : 1));
        work.button(c, "clips_duplicate", work.t("duplicate"), x + cell * 3, y, cell - 1, 15, false, () -> edit(68));
        work.button(c, "clips_delete", work.t("remove"), x + cell * 4, y, cell - 1, 15, false, () -> edit(261));
        work.button(c, "clips_clear", work.t("help_deselect"), x + cell * 5, y, w - cell * 5, 15, false, this::reset);
    }

    void nudge(int steps) {
        sync();
        Map<Clip, Long> origins = new LinkedHashMap<>();
        if (active) {
            for (Clip clip : picked.keySet()) origins.put(clip, clip.start(owner));
        } else if (work.studio.audio()) {
            if (work.audio.clip() == null || work.audio.track().locked) return;
            Clip clip = work.audio.clip().time;
            origins.put(clip, clip.start(owner));
        } else if (work.clip() != null && !work.layer().locked) origins.put(work.clip(), work.clip().start(owner));
        TitleTimeline.moveTogether(owner, origins, steps * (tracks.snap ? TitleTiming.TICK_MS : 1));
    }

    // 只分割穿过播放头的已选片段。与单段分割一致，操作后选中切口右边。
    void split() {
        sync();
        long at = work.transport.position();
        for (Part part : new ArrayList<>(picked.values())) {
            Part right;
            if (part.layer != null) {
                Clip clip = TitleTimeline.split(owner, part.layer, part.time, at);
                if (clip == null) continue;
                right = new Part(part.layer, clip);
            } else {
                TitleAudio.Clip sound = TitleAudio.split(owner, part.track, part.sound, at);
                if (sound == null) continue;
                right = new Part(part.track, sound);
            }
            picked.remove(part.time);
            pick(right);
        }
        focusPicked();
    }

    void edit(int key) {
        sync();
        if (key == 86) {
            if (clipboard != null) clipboard.paste(work.transport.position());
            return;
        }
        if (!active || picked.isEmpty()) return;
        if (key == 67 || key == 88) clipboard = new Bundle();
        if (key == 68) {
            Bundle bundle = new Bundle();
            bundle.paste(bundle.end);
        }
        if (key == 88 || key == 261) {
            for (Part part : picked.values()) part.remove();
            picked.clear();
        }
    }

    // 整组只在原轨道内复用，先核对全部目标和容量，再一次性加入，避免半组粘贴或时差变形。
    private final class Bundle {
        final List<Part> parts = new ArrayList<>();
        final List<Long> starts = new ArrayList<>();
        long first = TitleTimeline.MAX_END_MS, end;

        Bundle() {
            Set<Integer> tracks = new HashSet<>();
            for (Part part : picked.values()) {
                long at = part.time.start(owner);
                first = Math.min(first, at);
                if (tracks.add(part.owner(owner))) {
                    if (part.layer != null) for (Clip clip : part.layer.clips) end = Math.max(end, clip.end(owner));
                    else for (TitleAudio.Clip sound : part.track.clips) end = Math.max(end, sound.time.end(owner));
                }
                parts.add(part.copy());
                starts.add(at);
            }
        }

        void paste(long at) {
            Map<Integer, Integer> sizes = new LinkedHashMap<>();
            for (int i = 0; i < parts.size(); i++) {
                Part part = parts.get(i);
                int id = part.owner(owner);
                int size = sizes.getOrDefault(id, part.layer == null ? part.track.clips.size() : part.layer.clips.size());
                if (work.studio.audio() && part.layer != null || !part.present(owner) || part.locked() || size >= TitleTimeline.MAX_CLIPS
                        || starts.get(i) + at - first > part.time.latestStart(owner)
                        || part.time.linked && part.time.target != null && (part.layer == null
                        ? !owner.layers.contains(part.time.target) : !TitleFollow.accepts(owner.layers, part.layer, part.time.target))) {
                    work.panel.warn("clip_conflict");
                    return;
                }
                sizes.put(id, size + 1);
            }
            picked.clear();
            active = true;
            Map<Clip, Long> origins = new LinkedHashMap<>();
            for (int i = 0; i < parts.size(); i++) {
                Part part = parts.get(i).copy();
                part.add();
                pick(part);
                origins.put(part.time, starts.get(i));
            }
            TitleTimeline.moveTogether(owner, origins, at - first);
            focusPicked();
        }
    }
}
