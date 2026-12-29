package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;
import java.util.Collections;
import java.util.List;

/** 只处理未被输入框、弹窗拦截的创作快捷键。同一时间轴可同时看见图层、片段和关键帧。 */
final class TitleShortcuts {
    private enum Focus { LAYERS, CANVAS, CLIP, KEYS }
    private final TitleWorkspace work;
    private Focus focus = Focus.LAYERS;
    // 剪贴内容属于当前打开的工程，重建工作区即丢弃，不向系统剪贴板放素材或域名数据。
    private List<Layer> layers = Collections.emptyList();
    private Clip clip;
    private Layer appearance;

    TitleShortcuts(TitleWorkspace work) { this.work = work; }

    void clearLayerClipboard() { layers = Collections.emptyList(); }

    void pressed(String id) {
        boolean page = id.startsWith("tab_") || id.startsWith("view_");
        boolean canvas = id.equals("canvas") || id.startsWith("track_") && !id.equals("track_height")
                || id.equals("select_all") || id.equals("add_layer") || id.equals("insert_component")
                || id.equals("duplicate") || id.equals("group") || id.equals("ungroup")
                || id.equals("show_component") || id.equals("jump_component") || id.equals("save_component")
                || id.equals("save_motion") || id.equals("link_component") || id.equals("show_arrange") || id.equals("jump_arrange");
        boolean clipControl = id.startsWith("clip_") || id.equals("new_clip") || id.equals("copy_clip")
                || id.equals("delete_clip") || id.equals("split") || id.equals("audio_clip");
        if (page) work.tracks.razor = false;
        if (page || canvas || clipControl || id.startsWith("audio_track_") || id.equals("style") || id.startsWith("key_"))
            work.tracks.clips.reset();
        if (canvas) focus = Focus.CANVAS;
        else if (id.startsWith("lane_") || id.startsWith("audio_lane_") || clipControl
                || id.equals("tool") || id.equals("razor")) focus = Focus.CLIP;
        else if (id.startsWith("key_") || id.startsWith("channel_") || id.startsWith("point_")
                || id.equals("view_keys") || id.equals("view_curve") || id.equals("view_batch")
                || id.startsWith("batch_")) focus = Focus.KEYS;
        else if (id.equals("view_tracks") || id.equals("tab_create") || id.equals("style")) focus = Focus.LAYERS;
        else if ((id.equals("seek") || id.equals("ruler")) && focus == Focus.CANVAS) focus = Focus.LAYERS;
    }

    boolean timelineFocus() { return focus == Focus.CLIP || focus == Focus.KEYS; }

    private boolean audio() { return work.studio.audio(); }
    private boolean joint() {
        return work.tracks.jointVisible() && (audio() || work.keysVisible() && focus != Focus.CANVAS);
    }
    private boolean keys() {
        return !work.tracks.jointVisible() && (audio() ? work.audio.page != 0 : focus == Focus.KEYS && work.keysVisible());
    }

    private long next(long best, long candidate, int direction, long limit) {
        if (candidate < 0 || candidate > limit) return best;
        long now = work.transport.position();
        if (direction > 0 ? candidate <= now : candidate >= now) return best;
        if (best < 0 || (direction > 0 ? candidate < best : candidate > best)) return candidate;
        return best;
    }

    private void jump(int direction, boolean markers) {
        Style style = work.style();
        long target = -1, limit = style.totalMs();
        if (markers) {
            for (long point : style.markers) target = next(target, point, direction, limit);
        } else if (audio()) {
            TitleAudio.Track track = work.audio.track();
            if (track != null) for (TitleAudio.Clip item : track.clips) {
                target = next(target, item.time.start(style), direction, limit);
                target = next(target, item.time.end(style), direction, limit);
            }
        } else {
            for (Layer layer : work.selected) for (Clip item : layer.clips) {
                target = next(target, item.start(style), direction, limit);
                target = next(target, item.end(style), direction, limit);
            }
        }
        if (target >= 0) work.tracks.seek(target);
    }

    // 定位、切换工具和缩放都不需要深拷贝整个工程。
    boolean navigate(int key, boolean ctrl, boolean shift) {
        if (ctrl && !shift && (key == 70 || key == 82) && (audio() || !work.studio.legacy())) {
            if (key == 70) work.finder.open();
            else work.tracks.clips.renameTrack();
            return true;
        }
        if (key == 256 && work.tracks.razor) {
            work.tracks.razor = false;
            return true;
        }
        if (key == 256 && work.tracks.clips.active()) {
            work.tracks.clips.reset();
            return true;
        }
        if (ctrl && key == 65 && clipFocus()) {
            work.tracks.clips.selectAll();
            return true;
        }
        if (shift && !ctrl && key == 85 && (audio() || !work.studio.legacy())) {
            work.jointKeys();
            focus = Focus.KEYS;
            return true;
        }
        if (joint()) {
            TitleBatchPanel batch = work.tracks.batch;
            if (key == 256) return batch.clear();
            if (ctrl && key == 65) { batch.selectAll(); return true; }
            if (!ctrl && (key == 74 || key == 75)) { batch.jump(key == 74 ? -1 : 1); return true; }
        }
        if (key == 256 && keys()) return (audio() ? work.audio.keys : work.tracks.keys).dropSelection();
        if (ctrl && key == 65 && keys()) {
            (audio() ? work.audio.keys : work.tracks.keys).selectAll();
        } else if (ctrl && (key == 263 || key == 262)) {
            jump(key == 263 ? -1 : 1, true);
        } else if (ctrl) return false;
        else if (key == 85 && !audio() && !work.studio.legacy()) {
            work.filterKeys();
            focus = Focus.KEYS;
        } else if (key == 74 || key == 75) {
            (audio() ? work.audio.keys : work.tracks.keys).jump(key == 74 ? -1 : 1);
            if (!audio() && work.keysVisible()) focus = Focus.KEYS;
        } else if ((key == 264 || key == 265) && (audio() || focus != Focus.CANVAS)) {
            jump(key == 265 ? -1 : 1, false);
        } else if (key == 83) work.tracks.snap = !work.tracks.snap;
        else if (key == 61 || key == 334 || key == 45 || key == 333 || key == 92) {
            work.tracks.zoomKey(key == 92 ? 0 : key == 45 || key == 333 ? -1 : 1);
        } else if (key == 67 || key == 86 || key == 66 || key == 78 || key == 82) {
            if (audio() ? key != 67 && key != 86 : work.studio.legacy()) return false;
            work.clipTool(key == 67 ? TitleTracksPanel.RAZOR : key == 86 ? 0 : key == 66 ? 1 : key == 78 ? 2 : 3);
            focus = Focus.CLIP;
        } else return false;
        return true;
    }

    private boolean clipFocus() {
        return audio() ? work.audio.page == 0 : focus == Focus.CLIP && !work.tracks.keysVisible();
    }

    // 返回一次完整的编辑操作，交给面板统一记录历史并更新未保存标志。
    Runnable edit(int key, boolean ctrl, boolean shift, boolean alt) {
        if (work.studio.legacy() && !audio()) return null;
        if (joint()) {
            TitleBatchPanel batch = work.tracks.batch;
            if (alt && !ctrl && (key == 263 || key == 262))
                return () -> batch.nudge((key == 263 ? -1 : 1) * (shift ? 10 : 1));
            if (key == 261 || key == 298 && !ctrl || ctrl && (key == 67 || key == 68 || key == 86 || key == 88))
                return () -> batch.shortcut(key);
        }
        if (alt && !ctrl && (key == 263 || key == 262) && keys()) {
            int delta = (key == 263 ? -1 : 1) * (shift ? 10 : 1);
            return () -> (audio() ? work.audio.keys : work.tracks.keys).nudge(delta);
        }
        if (ctrl && shift && !audio() && (key == 67 || key == 86)) return () -> format(key == 67);
        if (clipFocus()) {
            TitleClipSelection clips = work.tracks.clips;
            if (ctrl && !shift && key == 75 && clips.active()) return clips::split;
            if (alt && !ctrl && (key == 263 || key == 262))
                return () -> clips.nudge((key == 263 ? -1 : 1) * (shift ? 10 : 1));
            if (ctrl && key == 86 && clips.canPaste()) return () -> clips.edit(key);
            if (clips.active() && (key == 261 || ctrl && (key == 67 || key == 68 || key == 88)))
                return () -> clips.edit(key);
            if (ctrl && (key == 67 || key == 88)) clips.clearClipboard();
            if (ctrl && key == 86) clips.reset();
        }
        if (!ctrl && key == 77 && !work.panel.editingComponent()) return work.tracks::marker;
        if (!ctrl && key == 298 && keys()) return () -> (audio() ? work.audio.keys : work.tracks.keys).ease();
        if (key == 261 && shift) return () -> {
            if (audio() && work.audio.page == 0) work.audio.rippleDelete();
            else if (!audio() && focus == Focus.CLIP) work.tracks.deleteClip(true);
        };
        if (ctrl && key == 75) return () -> {
            if (shift) splitAll();
            else if (audio()) work.audio.split();
            else {
                work.tracks.split();
                if (!work.keysVisible()) focus = Focus.CLIP;
            }
        };
        if (!ctrl && !audio() && focus == Focus.CANVAS && key >= 262 && key <= 265)
            return () -> work.canvas.nudge(key, shift ? 10 : 1);
        if (ctrl && !audio() && (key == 65 || key == 71)) return () -> {
            work.shortcut(key, shift);
            focus = Focus.CANVAS;
        };
        if (key != 261 && !(ctrl && (key == 67 || key == 68 || key == 86 || key == 88))) return null;
        if (keys()) return () -> (audio() ? work.audio.keys : work.tracks.keys).shortcut(key);
        if (audio()) return () -> work.audio.shortcut(key);
        if (focus == Focus.CLIP) return () -> editClip(key);
        return () -> {
            if (key == 67 || key == 88) {
                if (!work.selected.isEmpty() && (key != 88 || work.editable())) {
                    layers = work.copies();
                    if (key == 88) work.shortcut(261, false);
                }
            } else if (key == 86) work.insert(layers, false);
            else work.shortcut(key, shift);
        };
    }

    // 倒序遍历原片段，避免再次分割刚插入的右段，所有操作只占一步历史。
    void splitAll() {
        Style style = work.style();
        long cut = work.transport.position();
        Clip selected = work.clip();
        for (Layer layer : style.layers) {
            if (layer.locked) continue;
            for (int i = layer.clips.size() - 1; i >= 0; i--) {
                Clip clip = layer.clips.get(i);
                Clip right = TitleTimeline.split(style, layer, clip, cut);
                if (right != null && selected == clip) work.selectClip(right);
            }
        }
        work.audio.splitAll(cut);
        if (!audio() && !work.keysVisible()) focus = Focus.CLIP;
    }

    private void editClip(int key) {
        Layer layer = work.layer();
        if (layer == null || layer.locked) return;
        if (key == 86) {
            if (clip == null || layer.clips.size() >= TitleTimeline.MAX_CLIPS) return;
            if (!TitleKeyPanel.supports(layer.source, clip.animation)) {
                work.panel.warn("motion_unsupported");
                return;
            }
            Clip next = clip.copy();
            if (next.linked && !TitleFollow.accepts(work.style().layers, layer, next.target)) next.target = null;
            next.move(work.style(), work.transport.position());
            layer.clips.add(next);
            work.selectClip(next);
        } else if (work.clip() != null) {
            if (key == 67 || key == 88) clip = work.clip().copy();
            if (key == 261 || key == 88) work.tracks.deleteClip();
            else if (key == 68) work.tracks.duplicateClip();
        }
    }

    // 格式刷只复制字形和外观，排版父链、时间、文字绑定与原稿保留在目标层上。
    private void format(boolean copy) {
        if (copy) {
            if (work.layer() != null && work.layer().source != TitleProject.Source.IMAGE
                    && work.layer().source != TitleProject.Source.COMPONENT) appearance = work.layer().copy();
        } else if (appearance != null) {
            for (Layer layer : work.selected) {
                if (layer.locked || layer.source == TitleProject.Source.IMAGE || layer.source == TitleProject.Source.COMPONENT) continue;
                layer.color = appearance.color;
                layer.decoration = appearance.decoration;
                TitleFormat f = layer.format, from = appearance.format;
                f.font = from.font;
                f.spacing = from.spacing;
                f.leading = from.leading;
                f.shadow = from.shadow;
                f.outline = from.outline;
                f.glow = from.glow;
                f.ink = from.ink;
                f.gradient = from.gradient;
                f.ramp = from.ramp.copy();
                f.background = from.background;
                f.cpuBackground = from.cpuBackground;
                f.padding = from.padding;
            }
        }
    }
}
