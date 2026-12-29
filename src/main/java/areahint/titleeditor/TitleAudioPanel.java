package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 与创作页共享一个画布、时标、播放头和撤销栈。音轨的选择不改变当前视觉图层。 */
final class TitleAudioPanel {
    final TitleWorkspace work;
    final TitleAssetPanel library;
    final TitleKeyPanel keys;
    private final TitleTracksPanel tracks;
    private Track selected;
    private Clip current, clipboard;
    private boolean audition, reveal, dragging;
    boolean inspector;
    int page, scroll;
    private double fraction = .38;
    private TitleTrackAxis axis;
    private int firstY, bottom, step;

    TitleAudioPanel(TitleWorkspace work) {
        this.work = work;
        tracks = work.tracks;
        library = new TitleAssetPanel(this);
        keys = new TitleKeyPanel(work, tracks, this);
    }

    private Style style() { return work.style(); }
    private String t(String id) { return work.t(id); }
    private long position() { return work.transport.position(); }
    private List<Track> items() { return style().audio; }

    Track track() {
        if (!items().contains(selected)) select(items().isEmpty() ? null : items().get(0), null);
        return selected;
    }

    Clip clip() {
        Track track = track();
        if (track == null || track.clips.isEmpty()) return null;
        if (!track.clips.contains(current)) current = track.clips.get(0);
        return current;
    }

    void select(Track track, Clip clip) {
        if (selected != track) reveal = true;
        selected = track;
        current = clip;
    }

    void revealTrack() { reveal = true; }

    // 在混排轨道切开音频以后，Delete 和微移也应针对右段，不能落回当前视觉层。
    void focusOnTimeline() {
        if (work.studio.audio()) return;
        work.shortcuts.pressed("audio_lane_" + items().indexOf(selected));
        tracks.clips.focusAudio(selected, current);
    }

    int[] selection() {
        Track track = track();
        return new int[]{items().indexOf(track), track == null ? -1 : track.clips.indexOf(clip())};
    }

    void restore(int[] selection) {
        Track track = selection[0] < 0 ? null : items().get(selection[0]);
        select(track, selection[1] < 0 ? null : track.clips.get(selection[1]));
    }

    private Track addTrack() {
        if (items().size() >= TitleAudio.MAX_TRACKS) return null;
        Track track = new Track();
        items().add(track);
        select(track, null);
        work.project().legacySound = false;
        return track;
    }

    private void duplicate() {
        Clip clip = clip();
        if (clip == null || track().locked || track().clips.size() >= TitleTimeline.MAX_CLIPS) return;
        long end = 0;
        for (Clip item : track().clips) end = Math.max(end, item.time.end(style()));
        if (end > clip.time.latestStart(style())) return;
        insert(clip.copy(), track(), end);
    }

    private void delete() {
        if (clip() == null || track().locked) return;
        track().clips.remove(current);
        current = null;
    }

    void rippleDelete() {
        if (clip() == null || track().locked) return;
        TitleTimeline.Clip time = current.time;
        long end = time.end(style()), length = time.length(style());
        delete();
        TitleTimeline.ripple(style(), time, end, -length);
    }

    void shortcut(int key) {
        if (key == 86) {
            if (clipboard == null) return;
            Clip next = clipboard.copy();
            if (next.time.linked && !style().layers.contains(next.time.target)) next.time.target = null;
            insert(next, track(), position());
        } else if (clip() != null && !track().locked) {
            if (key == 67 || key == 88) clipboard = current.copy();
            if (key == 261 || key == 88) delete();
            else if (key == 68) duplicate();
        }
    }

    void split() {
        if (clip() == null || track().locked) return;
        Clip right = TitleAudio.split(style(), track(), clip(), position());
        if (right != null) current = right;
    }

    void splitAll(long cut) {
        for (Track track : items()) {
            if (track.locked) continue;
            for (int i = track.clips.size() - 1; i >= 0; i--) {
                Clip clip = track.clips.get(i);
                Clip right = TitleAudio.split(style(), track, clip, cut);
                if (right != null && current == clip) current = right;
            }
        }
    }

    void abort() {
        dragging = false;
        library.abort();
    }

    boolean insert(Clip clip, Track target, long ms) {
        if (clip == null) return false;
        if (target == null) target = addTrack();
        if (target == null || target.locked || target.clips.size() >= TitleTimeline.MAX_CLIPS) return false;
        work.project().legacySound = false;
        clip.time.move(style(), ms);
        target.clips.add(clip);
        select(target, clip);
        page = 0;
        return true;
    }

    void stopAudition() {
        if (audition && work.panel.sound() != null) work.panel.sound().stop();
        audition = false;
    }

    void audition(TitleSound.Asset asset) {
        TitleSound sound = work.panel.sound();
        if (sound == null) return;
        tracks.seek(position());
        sound.stop();
        float level = work.panel.draft().volume();
        audition = asset == null ? sound.audition(style(), clip(), level * track().volume)
                : sound.audition(asset, level);
        if (!audition) library.error("asset_missing");
    }

    void beginDrag() {
        page = 0;
        tracks.seek(position());
        work.drag((x, y) -> dragging = true);
    }

    boolean draggingAsset() { return dragging; }

    // 鼠标松开才入轨，途中离开素材栏再移回来不会误建片段。
    void release() {
        if (dragging && !work.studio.audio()) tracks.dropAudio(work.mouseX, work.mouseY);
        else if (dragging && axis != null && work.mouseX >= axis.x && work.mouseX <= axis.right
                && work.mouseY >= firstY && work.mouseY < bottom) {
            int index = scroll + (work.mouseY - firstY) / step;
            library.place(index >= items().size() ? null : items().get(index),
                    axis.snap(axis.time(work.mouseX), null, true));
        }
        dragging = false;
    }

    void master(Canvas c, int x, int y, int width, int height) {
        level(c, "master", "master", work.panel.draft().volume(), x, y, width, height, work.panel.draft()::volume);
    }

    private void level(Canvas c, String id, String label, float value, int x, int y, int w, int h, Consumer<Float> update) {
        String original = Integer.toString(Math.round(value * 100));
        String full = t(label) + " " + original + "%";
        String shown = full;
        if (c.width(shown) > w - 4) shown = t("volume") + " " + original + "%";
        if (c.width(shown) > w - 4) shown = original + "%";
        work.studio.number(c, id, shown, original, x, y, w, h, 1, 0, 100, raw -> {
            float next = new BigDecimal(raw).floatValue();
            if (!(next >= 0 && next <= 100)) throw new IllegalArgumentException();
            update.accept(original.equals(raw) ? value : next / 100);
        });
        // 即使小窗放不下属性名也要能读到完整百分比，底线表示它在这一层的增益。
        if (!work.studio.focused(id)) {
            int length = Math.round((w - 2) * value);
            if (length > 0) c.box(x + 1, y + h - 2, x + 1 + length, y + h - 1, ACCENT);
            if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + h)
                work.hint(full + "  [0, 100]");
        }
    }

    void draw(Canvas c, int width, int height, boolean failed) {
        int w = width - 6, top = 38;
        int h = Math.max(71, Math.min(height - top - 69, (int) Math.round(height * fraction)));
        int divider = height - h - 3, room = divider - top - 4;
        boolean both = width >= 550;
        int side = both ? Math.min(258, w * 28 / 100) : Math.min(206, w / 2);
        int left = both || !inspector ? side + 3 : 0;
        int right = both || inspector ? side + 3 : 0;
        ribbon(c, w, both);
        work.studio.fieldGroup();
        if (left > 0) library.draw(c, 3, top, side, room);
        work.studio.fieldGroup();
        if (right > 0) properties(c, width - side - 3, top, side, room);
        int monitor = w - left - right;
        String status = failed || work.studio.invalid() ? t(failed ? "failed" : "invalid") : library.status();
        boolean warning = status != null;
        if (status == null && clip() != null && work.panel.sound() != null && work.panel.sound().duration(clip().id) == 0) {
            warning = true;
            status = t(clip().id.indexOf(':') < 0 ? "asset_missing" : "audio_limited");
        }
        if (status == null && clip() != null) {
            TitleTimeline.Clip time = clip().time;
            status = tracks.format(time.start(style())) + " → " + tracks.format(time.end(style())) + " · "
                    + tracks.format(time.length(style())) + " " + tracks.unit() + "   " + clip().id;
        }
        if (status == null) status = t("drop_audio");
        work.canvas.draw(c, 3 + left, top, monitor, room - 13, width, height);
        work.panel.label(c, status, 5 + left, top + room - 10, monitor - 4, warning ? 0xffffad83 : ACCENT);
        c.box(3, divider - 3, width - 3, divider - 1, 0xff36485d);
        c.box(width / 2 - 14, divider - 4, width / 2 + 14, divider - 1, MUTED);
        work.region("divider", 3, divider - 4, w, 4, () -> work.drag((a, b) ->
                fraction = Math.max(.2, Math.min(.7, (height - b - 3.0) / height))));
        tracks.draw(c, 3, divider, w, h);
    }

    private void ribbon(Canvas c, int width, boolean both) {
        PreviewTransport transport = work.transport;
        TitleProject project = work.project();
        int col = width / (both ? 10 : 11), x = 3;
        if (!both) {
            work.button(c, "audio_drawer", t(inspector ? "library" : "properties"), x, 20, col - 1, 16,
                    false, () -> inspector = !inspector);
            x += col;
        }
        int i = work.panel.draft().styleIndex();
        work.button(c, "style", work.studio.styleName(i), x, 20, col - 1, 16, false,
                () -> work.studio.selectStyle((i + 1) % project.styles.size()));
        work.button(c, "play", t(transport.playing() ? "pause" : "play"), x + col, 20, col - 1, 16,
                transport.playing(), null);
        work.button(c, "restart", t("restart"), x + col * 2, 20, col - 1, 16, false, null);
        work.button(c, "loop", t("loop"), x + col * 3, 20, col - 1, 16, transport.loop,
                () -> transport.loop = !transport.loop);
        work.button(c, "speed", transport.speed + "×", x + col * 4, 20, col - 1, 16, false,
                () -> transport.speed = transport.speed == 1 ? .25f : transport.speed * 2);
        int start = x + col * 5, large = (width + 3 - start) / 3;
        work.button(c, "expand", t("expand"), start, 20, large - 1, 16, false, null);
        if (project.hasCustomSound())
            work.button(c, "legacy_sound", t(project.legacySound ? "custom_sound" : "legacy_sound"),
                    start + large, 20, large - 1, 16, project.legacySound, () -> {
                        tracks.seek(position());
                        project.legacySound = !project.legacySound;
                    });
        master(c, start + 2 * large, 20, width + 3 - start - 2 * large, 16);
    }

    private void properties(Canvas c, int x, int y, int w, int h) {
        c.box(x, y, x + w, y + h, 0xff182638);
        Track track = track();
        if (track == null) {
            work.panel.label(c, t("drop_audio"), x + 3, y + 4, w - 6, MUTED);
            return;
        }
        boolean precise = h >= 91;
        int row = Math.min(22, h / (precise ? 7 : 6)), bh = row - 1, half = w / 2;
        if (track.locked) {
            work.button(c, "unlock_audio", t("lock") + " ×", x, y, w, bh, true, () -> track.locked = false);
            return;
        }
        level(c, "track_volume", "track_gain", track.volume, x, y, half - 1, bh, n -> track.volume = n);
        work.button(c, "delete_track", t("remove") + " · A" + (items().indexOf(track) + 1), x + half, y, half, bh, false, () -> {
            items().remove(track);
            if (!work.project().hasCustomSound()) work.project().legacySound = false;
        });
        Clip clip = clip();
        if (clip == null) return;
        int i = track.clips.indexOf(clip), size = track.clips.size();
        work.button(c, "audio_clip", t("clip") + " " + (i + 1) + "/" + size, x, y + row,
                half - 1, bh, false, () -> current = track.clips.get((i + 1) % size));
        work.button(c, "clip_audition", t("audition"), x + half, y + row,
                half, bh, false, () -> audition(null));
        level(c, "audio_volume", "clip_gain", clip.volume, x, y + 2 * row, half - 1, bh, n -> clip.volume = n);
        work.button(c, "clip_mute", t("mute"), x + half, y + 2 * row, half, bh, clip.muted, () -> clip.muted = !clip.muted);
        TitleTimeline.Clip time = clip.time;
        String pitch = Float.toString(clip.pitch);
        work.field(c, "audio_pitch", t("pitch") + " " + pitch, pitch, x, y + row * 3, half - 1, bh, raw -> {
            float n = new BigDecimal(raw).floatValue();
            if (!(n >= .5 && n <= 2)) throw new IllegalArgumentException();
            clip.pitch = n;
        });
        String rate = Double.toString(Math.round(clip.speed(style()) * 1000) / 1000.0);
        work.studio.clipField(c, "audio_rate", t("rate") + " " + rate + "×", x + half, y + row * 3, half, bh,
                time, () -> Double.toString(Math.round(clip.speed(style()) * 1000) / 1000.0),
                raw -> clip.speed(style(), new BigDecimal(raw).doubleValue()));
        for (int j = 0; j < 2; j++) {
            boolean in = j == 0;
            String id = in ? "fade_in" : "fade_out";
            String value = Long.toString(in ? clip.fadeInMs : clip.fadeOutMs);
            long previous = in ? clip.fadeFrom : clip.fadeTo;
            work.field(c, id, t(id) + " " + value + " ms", value, x + j * half, y + row * 4, half - 1, bh, raw -> {
                long ms = Long.parseLong(raw);
                if (ms < 0 || ms > TitleAudio.MAX_SOURCE_MS) throw new IllegalArgumentException();
                if (in) {
                    clip.fadeInMs = ms;
                    clip.fadeFrom = raw.equals(value) ? previous : -1;
                } else {
                    clip.fadeOutMs = ms;
                    clip.fadeTo = raw.equals(value) ? previous : -1;
                }
            });
        }
        work.button(c, "audio_anchor", t(TitleTracksPanel.BINDINGS[time.anchor.ordinal()]), x, y + row * 5,
                w / 3 - 1, bh, false, () -> {
                    Anchor next = Anchor.values()[(time.anchor.ordinal() + 1) % Anchor.values().length];
                    time.bind(style(), next);
                    if (next != Anchor.FIXED && next != Anchor.RATIO) time.offsetMs = 0;
                });
        tracks.follow(c, "audio_follow", time, null, x + w / 3, y + row * 5, w / 3 - 1, bh);
        String start = tracks.format(time.start(style()));
        work.studio.clipField(c, "audio_start", t("start") + " " + start + " " + tracks.unit(),
                x + w / 3 * 2, y + row * 5, w - w / 3 * 2, bh, time, () -> tracks.format(time.start(style())), raw -> {
            long value = tracks.parse(raw);
            if (value > time.latestStart(style())) throw new IllegalArgumentException();
            time.move(style(), value);
        });
        if (!precise) return;
        for (int edge = 0; edge < 2; edge++) {
            boolean left = edge == 0;
            String label = tracks.format(left ? time.start(style()) : time.end(style()));
            work.studio.clipField(c, left ? "audio_trim_left" : "audio_trim_right",
                    t("trim") + (left ? " [ " + label : " " + label + " ]"),
                    x + edge * half, y + row * 6, half - 1, bh, time,
                    () -> tracks.format(left ? time.start(style()) : time.end(style())), raw -> {
                        long ms = tracks.parse(raw);
                        if (ms > TitleTimeline.MAX_END_MS) throw new IllegalArgumentException();
                        if (left) time.trim(style(), ms, time.end(style()));
                        else time.trim(style(), time.start(style()), ms);
                        if ((left ? time.start(style()) : time.end(style())) != ms) throw new IllegalArgumentException();
                    });
        }
        int space = h - row * 7;
        if (space >= 42) source(c, clip.playback(style()).time, clip.id, x + 4, y + row * 7, w - 8, space);
    }

    // 在完整源波形上标出保留区间，便于分割后找回两个切点外的素材。
    private void source(Canvas c, TitleTimeline.Clip time, String id, int x, int y, int w, int h) {
        TitleSound sound = work.panel.sound();
        long duration = sound == null ? 0 : sound.duration(id);
        if (duration == 0) return;
        long from = time.source(style(), time.start(style()));
        long to = time.source(style(), time.end(style()));
        work.panel.label(c, from + " → " + to + " / " + duration + " ms", x, y + 5, w, MUTED);
        int top = y + 18, height = Math.min(75, h - 22), mid = top + height / 2;
        c.box(x, top, x + w, top + height, 0xff0d1623);
        int left = Math.min(w, (int) (from * w / duration)), right = Math.min(w, (int) Math.ceil(to * (double) w / duration));
        if (right > left) c.box(x + left, top, x + right, top + height, 0xff145157);
        for (int i = 0; i < w; i++) {
            long ms = duration * i / w;
            int peak = Math.round(sound.peak(id, ms, Math.max(ms + 1, duration * (i + 1) / w)) * (height / 2 - 1));
            c.box(x + i, mid - peak, x + i + 1, mid + peak + 1, i >= left && i < right ? ACCENT : 0xff56718d);
        }
        if (position() >= time.start(style()) && position() < time.end(style())) {
            int px = (int) (time.source(style(), position()) * w / duration);
            if (px >= 0 && px < w) c.box(x + px, top, x + px + 1, top + height, WHITE);
        }
    }

    void timeline(Canvas c, int x, int y, int w, int h, int header, TitleTrackAxis axis) {
        this.axis = axis;
        if (page == 0 && tracks.clips.hasPicks()) tracks.clips.tools(c, x, y + 16, w);
        else if (page == 0) tools(c, x, y + 16, w);
        else {
            keys.tools(c, x, y + 16, w);
            if (page == 2) {
                keys.graph(c, x, y + 32, w, h - 32);
                return;
            }
        }
        firstY = y + 46;
        bottom = y + h;
        int rows = Math.max(1, (h - 46) / 22);
        int count = Math.min(TitleAudio.MAX_TRACKS, items().size() + 1);
        step = Math.min(65, (h - 46) / Math.min(rows, count));
        int focus = items().indexOf(track());
        if (reveal && (focus < scroll || focus >= scroll + rows)) scroll = focus - rows / 2;
        reveal = false;
        scroll = Math.max(0, Math.min(scroll, count - rows));
        scroll = tracks.clips.layout(firstY, step, Math.min(rows, count), scroll, count);
        tracks.ruler(c, x, y + 32, header, axis, count, rows);
        for (int i = 0; i < Math.min(rows, count); i++) {
            int index = scroll + i, top = firstY + i * step;
            if (index < items().size()) lane(c, x, top, header, step - 1, axis, index);
            else {
                work.button(c, "audio_lane_" + index, "+ " + t("audio_track"), x, top, header, step - 1, false, this::addTrack);
                c.box(axis.x - 2, top, axis.right + 3, top + step - 1, 0xff172536);
                work.panel.label(c, t("drop_audio"), axis.x + 6, top + (step - 9) / 2, axis.right - axis.x - 10, MUTED);
                if (!tracks.razor) work.region("audio_empty", axis.x - 2, top, axis.right - axis.x + 5, step - 1,
                        () -> library.place(null, axis.snap(axis.time(work.mouseX), null, true)));
            }
        }
        if (dragging && work.mouseY >= firstY && work.mouseY < bottom && work.mouseX >= axis.x && work.mouseX <= axis.right) {
            long ms = axis.snap(axis.time(work.mouseX), null, true);
            int px = Math.max(axis.x, Math.min(axis.right, axis.pixel(ms)));
            c.box(px, firstY, px + 2, bottom, ACCENT);
            work.hint(tracks.format(ms) + " " + tracks.unit());
        }
    }

    private void tools(Canvas c, int x, int y, int w) {
        int cell = w / 7;
        tracks.razorButton(c, x + 6 * cell, y, w - 6 * cell);
        if (items().size() < TitleAudio.MAX_TRACKS)
            work.button(c, "add_track", "+ " + t("audio_track"), x, y, cell - 1, 15, false, this::addTrack);
        if (clip() == null || track().locked) return;
        work.button(c, "audio_split", t("split"), x + cell, y, cell - 1, 15, false, this::split);
        work.button(c, "audio_duplicate", t("duplicate"), x + 2 * cell, y, cell - 1, 15, false, this::duplicate);
        work.button(c, "audio_delete", t("remove"), x + 3 * cell, y, cell - 1, 15, false, this::delete);
        work.button(c, "audio_key_add", "+ " + t("keys"), x + 4 * cell, y, cell - 1, 15, false, () -> {
            keys.insert();
            page = 1;
        });
        work.button(c, "audio_trim", t("trim") + " / " + t("end"), x + 5 * cell, y, cell - 1, 15, false, () -> {
            TitleTimeline.Clip time = clip().time;
            if (time.start(style()) < position() && position() < time.end(style()))
                time.trim(style(), time.start(style()), position());
        });
    }

    // 两页共用同一行波形。创作页允许水平剪辑，普通单击松手时才跳转到音频页。
    void lane(Canvas c, int x, int y, int header, int h, TitleTrackAxis axis, int index) {
        Track track = items().get(index);
        int item = Math.min(43, header / 5), label = header - 3 * item;
        boolean active = track == track();
        String trackName = track.label.isEmpty() ? Math.round(track.volume * 100) + "%" : track.label;
        work.panel.option(c, "audio_track_" + index, "A" + (index + 1) + " · " + trackName,
                x, y, label - 1, h, active, () -> {
                    select(track, null);
                    work.panel.openAudio();
                    if (track.locked) return;
                    int start = work.mouseY;
                    work.drag((mx, my) -> {
                        int target = index + Math.round((my - start) / (float) (h + 1));
                        target = Math.max(0, Math.min(items().size() - 1, target));
                        if (items().get(target) == track) return;
                        items().remove(track);
                        items().add(target, track);
                    });
                }, () -> work.finder.rename(null, track));
        int l = x + label;
        work.button(c, "audio_lock_" + index, t("lock"), l, y, item - 1, h, track.locked, () -> track.locked = !track.locked);
        work.button(c, "audio_mute_" + index, t("mute"), l + item, y, item - 1, h, track.muted, () -> track.muted = !track.muted);
        work.button(c, "audio_solo_" + index, t("listen_only"), l + 2 * item, y, item - 1, h, track.solo, () -> track.solo = !track.solo);
        c.box(axis.x - 2, y, axis.right + 3, y + h, active ? 0xff233f44 : 0xff1b2c3a);
        boolean dim = track.muted || track.locked || !track.solo && TitleAudio.soloing(style()) || work.project().legacySound;
        Clip focus = active ? clip() : null;
        for (Clip itemClip : track.clips) if (itemClip != focus) waveform(c, itemClip, axis, y, h, false, dim);
        if (focus != null) waveform(c, focus, axis, y, h, true, dim);
        if ((!work.studio.audio() || page == 0) && tracks.hovered(axis, y, h)) {
            Clip target = hit(track, axis);
            tracks.previewClip(c, axis, y, h, target == null ? null : target.time, track.locked, true);
        }
        work.panel.timelineRegion("audio_lane_" + index, axis.x - 2, y, axis.right - axis.x + 5, h,
                () -> press(track, axis, y, h), () -> {
                    Clip target = hit(track, axis);
                    if (target == null) { tracks.menu.ruler(tracks.cursorTime(axis)); return; }
                    Runnable select = () -> select(track, target);
                    if (work.studio.audio() && page == 1 && !track.locked) {
                        keys.menu(axis, target.time, Property.OPACITY, select);
                        return;
                    }
                    String name = "A" + (index + 1) + " / " + (track.clips.indexOf(target) + 1);
                    tracks.menu.clip(name, tracks.cursorTime(axis), target.time, track.locked, true, select);
                });
    }

    private int pointY(int y, int h, float value) { return y + h - 4 - Math.round((h - 8) * value); }

    private void waveform(Canvas c, Clip clip, TitleTrackAxis axis, int y, int h, boolean focus, boolean dim) {
        Style s = style();
        // 波形逐列采样，仅在本行开始时解析一次可能嵌套的图层时钟。
        Clip resolved = clip.playback(s);
        TitleTimeline.Clip time = resolved.time;
        long start = time.start(s), end = time.end(s);
        int a = axis.pixel(start), b = axis.pixel(end);
        int l = Math.max(axis.x, a), r = Math.min(axis.right + 1, Math.max(a + 1, b));
        if (r <= l) return;
        dim |= clip.muted || !clip.time.available(s);
        c.box(l, y, r, y + h, dim ? 0xff3a4350 : focus ? 0xff145157 : 0xff253f59);
        TitleSound sound = work.panel.sound();
        boolean samples = sound != null && sound.duration(clip.id) > 0;
        int mid = y + h / 2;
        boolean envelope = work.studio.audio() && page == 1;
        int previous = -1;
        for (int px = l; px < r; px++) {
            long ms = Math.min(end - 1, Math.max(start, axis.time(px)));
            long source = time.source(s, ms);
            if (samples) {
                long to = time.source(s, Math.min(end, axis.time(px + 1)));
                int peak = Math.round(sound.peak(clip.id, source, Math.max(source + 1, to)) * (h / 2 - 2));
                c.box(px, mid - peak, px + 1, mid + peak + 1, dim ? 0xff666e7a : focus ? 0xff45acac : 0xff5280ab);
            }
            float value = envelope ? time.animation.value(Property.OPACITY, source, time.timing) : resolved.gain(s, ms);
            int py = pointY(y, h, value);
            if (previous == -1) previous = py;
            c.box(px, Math.min(previous, py), px + 1, Math.max(previous, py) + 1, dim ? MUTED : 0xffffc574);
            previous = py;
        }
        if (!samples && r - l > 35)
            work.panel.label(c, clip.id, l + 4, mid - 4, r - l - 8, WHITE);
        if (tracks.clips.chosen(clip.time)) tracks.clips.highlight(c, l, y, r, h);
        else if (focus && !tracks.clips.active()) c.box(l, y + h - 1, r, y + h, ACCENT);
        if (a == l) c.box(l, y + 2, Math.min(r, l + 2), y + h - 2, MUTED);
        if (b == r) c.box(Math.max(l, r - 2), y + 2, r, y + h - 2, MUTED);
        if (!envelope && work.studio.audio()) return;
        Key active = envelope && focus ? keys.current() : null;
        for (Key key : clip.time.animation.channel(Property.OPACITY)) {
            long ms = time.keyTime(s, key);
            if (ms < 0 || !axis.visible(ms)) continue;
            int px = axis.pixel(ms), py = pointY(y, h, envelope ? key.value : resolved.gain(s, Math.min(ms, end - 1)));
            c.box(px - 2, py - 2, px + 3, py + 3, key == active || focus && keys.chosen(key) ? WHITE : 0xffffc574);
        }
    }

    private Clip hit(Track track, TitleTrackAxis axis) {
        int px = work.mouseX;
        Clip hit = null;
        for (Clip candidate : track.clips) {
            if (axis.pixel(candidate.time.start(style())) <= px && axis.pixel(candidate.time.end(style())) >= px) {
                hit = candidate;
                if (candidate == current) break;
            }
        }
        return hit;
    }

    private void press(Track track, TitleTrackAxis axis, int y, int h) {
        int px = work.mouseX;
        Clip hit = hit(track, axis);
        if (tracks.razor) {
            if (hit != null) select(track, hit);
            tracks.cut(axis, hit == null ? null : hit.time, track.locked, this::split);
            if (hit != null) focusOnTimeline();
            return;
        }
        boolean visual = !work.studio.audio();
        if ((visual || page == 0) && tracks.clips.press(axis, track, hit)) return;
        if (!visual || hit == null || track.locked) work.panel.openAudio();
        select(track, hit);
        if (hit == null || visual && track.locked) {
            tracks.seek(axis.snap(axis.time(px), null, true));
            return;
        }
        work.transport.seek(position(), style());
        if (track.locked) return;
        tracks.freeze(axis);
        if (!visual && page == 1) {
            gainPoint(hit, axis, y, h);
            return;
        }
        TitleTimeline.Clip time = hit.time;
        long a = time.start(style()), b = time.end(style());
        int edge = tracks.edge(axis, a, b);
        TitleTimeline.Clip snapshot = new TitleTimeline.Clip();
        snapshot.restore(time);
        int index = items().indexOf(track), original = track.clips.indexOf(hit);
        Clip moving = hit;
        long head = position();
        work.drag((mx, my) -> {
            time.restore(snapshot);
            // 竖向换轨时忽略一个逻辑像素的横向抖动，Alt 精调仍允许单像素移动。
            int dx = !work.alt && Math.abs(mx - px) < 2 ? 0 : mx - px;
            if (visual) {
                if (dx == 0 && !tracks.clips.active()) return;
                tracks.clips.keepAudioFocus();
            }
            long origin = edge == 1 ? b : a;
            TitleTrackAxis.Alignment match = axis.align(origin + axis.delta(dx), edge == 0 ? b - a : 0,
                    head, java.util.Collections.singleton(time), -1);
            long target = dx == 0 ? origin : match.time;
            if (edge == -1) time.trim(style(), Math.min(b - 1, target), b);
            else if (edge == 1) time.trim(style(), a, Math.max(a + 1, target));
            else if (dx != 0) time.move(style(), target);
            tracks.feedback(match, time, edge);
            if (edge == 0 && !visual) {
                int destination = index + Math.floorDiv(my - y, h + 1);
                if (destination < 0 || destination >= items().size()) return;
                Track next = items().get(destination);
                if (next == selected || next.locked || next.clips.size() >= TitleTimeline.MAX_CLIPS) return;
                selected.clips.remove(moving);
                next.clips.add(next == track ? original : next.clips.size(), moving);
                select(next, moving);
            }
        }, () -> {
            if (visual && !tracks.clips.active()) {
                work.panel.openAudio();
                tracks.seek(axis.snap(axis.time(px), null, true));
            }
        });
    }

    private void gainPoint(Clip clip, TitleTrackAxis axis, int y, int h) {
        TitleTimeline.Clip time = clip.time;
        Key nearest = keys.nearest(axis, time, Property.OPACITY);
        if (nearest != null && keys.pressPoint(nearest, Property.OPACITY, axis, h - 8)) return;
        if (nearest == null) {
            if (work.ctrl || work.shift) { keys.audioBox(axis, y, h); return; }
            if (time.animation.channel(Property.OPACITY).size() >= TitleAnimation.MAX_KEYS) return;
            tracks.seek(axis.snap(axis.time(work.mouseX), null, true));
            keys.insert();
            nearest = keys.current();
            if (nearest == null) return;
            nearest.value = valueAt(work.mouseY, y, h);
        } else keys.select(nearest);
        Key key = nearest;
        // 从按下时的精确值计算位移，纯竖拖不吸附时间，纯横拖不按像素重新量化音量。
        int x0 = work.mouseX, y0 = work.mouseY;
        long source = key.source(time.timing), absolute = time.keyTime(style(), key);
        float original = key.value;
        work.drag((mx, my) -> {
            boolean moved = mx == x0 ? keys.moveSource(key, source)
                    : keys.move(key, axis.snap(absolute + axis.delta(mx - x0), null, true));
            if (moved) key.value = Math.max(0, Math.min(1, original + (y0 - my) / (float) (h - 8)));
        });
    }

    private static float valueAt(int py, int y, int h) {
        return Math.max(0, Math.min(1, (y + h - 4 - py) / (float) (h - 8)));
    }
}
