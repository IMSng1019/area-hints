package areahint.titleeditor;

import areahint.font.TitleSprites;
import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleProject.Style;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** 客户端声音会话。HUD 和编辑器只共享只读采样与目录，各自拥有声音实例和播放头。 */
public final class TitleSound {
    public interface Resources { InputStream open(String namespace, String path) throws IOException; }
    public interface Events { Runnable play(String id, float volume, float pitch); }

    private static final Pattern EVENT = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*");
    public static boolean validEvent(String id) {
        return id != null && id.length() <= 256 && !id.contains("..") && !id.startsWith(".:")
                && !id.endsWith("/.") && !id.contains("/./") && !id.contains(":./") && EVENT.matcher(id).matches();
    }

    public static final class Asset {
        public final String id, name, category;
        public final float pitch;
        public final int note;

        public Asset(String id, String name, String category, float pitch, int note) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.pitch = pitch;
            this.note = note;
        }
    }

    private final TitleGameAudio game;
    private final TitleMedia media;
    private final Resources resources;
    private TitleSprites hudSprites, previewSprites;
    private final Events events;
    private final Bus hud, editor;
    private final List<Asset> catalog = new ArrayList<>();
    private List<Asset> assets;
    private TitleEditorPanel panel;
    private Supplier<Path> chooser;
    private Clip sample, previewPrompt;
    private Style sampleStyle;
    private long sampleStart, lastPosition = -1, pass;
    private float sampleVolume;
    private float outputLevel = 1;

    public TitleSound(Path configDir, Resources resources, Events events) {
        this.resources = resources;
        game = new TitleGameAudio(resources);
        media = new TitleMedia(configDir, game::resolve);
        this.events = events;
        hud = new Bus();
        editor = new Bus();
    }

    public void event(String id, float pitch, int note, String category) {
        if (validEvent(id)) catalog.add(new Asset(id, id, category, pitch, note));
        assets = null;
    }

    public void configured(String id, float pitch) { event(id, pitch, -1, "sound"); }

    public List<Asset> assets() {
        if (assets == null) {
            TitlePcm.warmUp();
            List<Asset> all = new ArrayList<>(catalog);
            for (String id : media.files()) {
                String kind = TitleMedia.validAudio(id) ? "local" : id.toLowerCase(Locale.ROOT).endsWith(".png") ? "image" : "font";
                all.add(new Asset(id, media.name(id), kind, 1, -1));
            }
            assets = Collections.unmodifiableList(all);
        }
        return assets;
    }

    public void attach(TitleEditorPanel target) {
        stop();
        panel = target;
        assets = null;
        panel.sound(this);
    }

    public void chooser(Supplier<Path> picker) { chooser = picker; }

    public TitleMedia media() { return media; }

    // 复用当前客户端的资源管理器和刷新通知。字库、图片仅在工程实际需要时加载。
    public TitleSprites sprites(boolean preview) {
        TitleSprites atlas = preview ? previewSprites : hudSprites;
        if (atlas == null) {
            atlas = new TitleSprites(path -> resources.open("minecraft", path));
            if (preview) previewSprites = atlas;
            else hudSprites = atlas;
        }
        return atlas;
    }

    // 切换草稿时终止编辑器声音并刷新文件索引，保留 HUD 的会话和音符盒目录。
    void refreshPreview() {
        stop();
        previewPrompt = null;
        previewSprites = null;
        editor.fired.clear();
        media.clear();
        assets = null;
    }

    public void choose() {
        if (panel == null) return;
        stop();
        try {
            Path file = chooser == null ? chooseFile() : chooser.get();
            if (file != null) panel.importFiles(Collections.singletonList(file));
        } catch (RuntimeException | LinkageError unavailable) {
            // 无系统选择器的旧版仍可拖入，或把文件放进客户端素材目录后刷新。
            assets = null;
            panel.importFailed();
        }
    }

    private Path chooseFile() {
        java.awt.FileDialog dialog = new java.awt.FileDialog((java.awt.Frame) null, panel.t("audio_format"));
        try {
            dialog.setVisible(true);
            return dialog.getFile() == null ? null : java.nio.file.Paths.get(dialog.getDirectory(), dialog.getFile());
        } finally {
            dialog.dispose();
        }
    }

    public String add(Path file) throws IOException {
        return add(file, panel == null ? Collections.<String>emptySet() : panel.reservedForImport());
    }

    String add(Path file, java.util.Set<String> reserved) throws IOException {
        String id = media.add(file, reserved);
        assets = null;
        return id;
    }

    public long duration(String id) { return media.duration(id); }
    public float peak(String id, long from, long to) { return media.peak(id, from, to); }

    public Clip clip(Asset asset) {
        if (asset == null) return null;
        long length = duration(asset.id);
        if (length == 0 && !validEvent(asset.id)) return null;
        Clip clip = new Clip(asset.id, length == 0 ? 1000 : length);
        clip.pitch = asset.pitch;
        return clip;
    }

    // 真实到达和模拟进入均冻结当时的事件与音高。空轨、静音轨仍表示作者主动接管声音。
    public Clip prompt(TitleProject project, TitleContext context, TitleProject.Visit visit, String id, float pitch) {
        return visit == null || project.handlesSound(context, visit) ? null : prompt(id, pitch);
    }

    private Clip prompt(String id, float pitch) {
        return validEvent(id) ? clip(new Asset(id, id, "sound", pitch, -1)) : null;
    }

    public boolean audition(Asset asset, float volume) {
        return audition(new Style(), clip(asset), volume);
    }

    public boolean audition(Style style, Clip clip, float volume) {
        stop();
        if (clip == null || !validEvent(clip.id) && duration(clip.id) == 0) return false;
        sample = clip.copy();
        sample.muted = false;
        sampleStyle = style;
        sampleVolume = volume;
        sampleStart = -1;
        return true;
    }

    // 试听不改播放头。恢复播放或循环回绕时结束之前的声音实例。
    void preview(TitleDraft draft, PreviewTransport transport, TitleSequence simulation, long now) {
        if (panel == null) return;
        boolean playing = transport.playing();
        if (playing || simulation != null) sample = null;
        if (sample != null) {
            if (sampleStart < 0) sampleStart = now;
            long ms = sample.time.start(sampleStyle) + now - sampleStart;
            if (ms >= sample.time.end(sampleStyle)) {
                stop();
                return;
            }
            editor.begin();
            editor.play(sampleStyle, sample, ms, sampleVolume, 1);
            editor.end();
        } else if (simulation != null) {
            editor.sequence(simulation, now, draft.volume());
        } else if (playing) {
            long ms = transport.position();
            if (pass != transport.pass() || ms < lastPosition) {
                editor.stop();
                editor.fired.clear();
                pass = transport.pass();
            }
            lastPosition = ms;
            editor.begin();
            if (draft.project().legacySound || draft.style().audio.isEmpty()) {
                // 同一播放轮次内沿用实例，暂停恢复不会把无法定位的原生事件当成新片段。
                if (previewPrompt == null || !previewPrompt.id.equals(draft.soundEvent()) || previewPrompt.pitch != draft.pitch()) {
                    previewPrompt = prompt(draft.soundEvent(), draft.pitch());
                }
                if (previewPrompt != null && ms < previewPrompt.time.end(draft.style())) {
                    editor.play(draft.style(), previewPrompt, ms, draft.volume(), transport.speed);
                }
            } else {
                TitleSequence.prepareAudio(draft.style(), panel.workspace.studio.context());
                editor.style(draft.style(), ms, draft.volume(), transport.speed);
            }
            editor.end();
        } else if (editor.active || lastPosition >= 0) stop();
    }

    public void outputLevel(float gain) { outputLevel = Math.max(0, Math.min(1, gain)); }
    public void update(TitleSequence sequence, long now, float volume) {
        TitlePcm.warmUp();
        hud.sequence(sequence, now, volume);
    }
    public void stopHud() { hud.stop(); }

    public void stop() {
        sample = null;
        sampleStyle = null;
        lastPosition = -1;
        editor.stop();
    }

    public void closePreview() {
        if (panel != null) panel.scene.clear();
        // 关闭草稿时释放缩略图、合成帧、波形与解码缓存，HUD 已提交的声音实例独立持有采样。
        refreshPreview();
        game.clear();
        panel = null;
        chooser = null;
        catalog.clear();
    }

    public void reload() {
        if (panel != null) panel.scene.clear();
        stopHud();
        stop();
        previewPrompt = null;
        media.clear();
        game.clear();
        previewSprites = hudSprites = null;
        assets = null;
    }

    public void clear() {
        closePreview();
        reload();
        hud.fired.clear();
    }

    // 无法解码的事件只在越过片段起点时触发一次，停止回调只针对自己创建的实例。
    private static final class Native {
        final String id;
        Runnable stop;
        boolean used;

        Native(String id) { this.id = id; }
    }

    private final class Bus {
        static final int MAX_VOICES = 64;
        final TitlePcm pcm = new TitlePcm(media);
        // 暂停后仍记住原生事件是否已响过，队列快照销毁时弱引用随之失效。
        final Map<Clip, Boolean> fired = new java.util.WeakHashMap<>();
        final Map<Clip, Native> nativeSounds = new IdentityHashMap<>();
        boolean active;
        int voices;

        void begin() {
            voices = 0;
            pcm.begin();
            for (Native sound : nativeSounds.values()) sound.used = false;
        }

        void sequence(TitleSequence sequence, long now, float volume) {
            begin();
            sequence.audio(now, (style, elapsed, opacity) -> style(style, elapsed, volume * opacity, 1));
            end();
        }

        void style(Style style, long ms, float gain, float speed) {
            if (voices >= MAX_VOICES || gain <= 0 || outputLevel <= 0) return;
            boolean solo = TitleAudio.soloing(style);
            for (Track track : style.audio) {
                if (track.muted || track.volume <= 0 || solo && !track.solo) continue;
                for (Clip clip : track.clips) {
                    if (voices >= MAX_VOICES) return;
                    // 提前一刻排入解码片段。混音线程按采样位置入声，不受绘制帧率影响。
                    if (!clip.muted && clip.time.available(style) && ms + 50 * speed >= clip.time.start(style) && ms < clip.time.end(style))
                        play(style, clip, ms, gain * track.volume, speed);
                }
            }
        }

        void play(Style style, Clip clip, long ms, float gain, float speed) {
            if (voices >= MAX_VOICES || gain <= 0 || outputLevel <= 0 || clip.volume <= 0) return;
            voices++;
            if (pcm.play(clip, style, clip.playback(style), ms, gain * outputLevel, speed) || ms < clip.time.start(style)) return;
            Native sound = nativeSounds.get(clip);
            if (sound == null) {
                // 同一个原生实例只在首次提交时核验事件名，避免每帧为所有声音重新匹配正则。
                if (!validEvent(clip.id) || fired.put(clip, Boolean.TRUE) != null) return;
                sound = new Native(clip.id);
                nativeSounds.put(clip, sound);
                if (ms - clip.time.start(style) <= 100 && clip.time.headMs == 0) {
                    float pitch = (float) Math.max(.5, Math.min(2, clip.pitch * clip.speed(style) * speed));
                    // 原生事件没有连续增益控制，取片头关键帧，避免淡入首帧的零值使整段静音。
                    float level = gain * clip.volume * clip.time.animation.value(TitleAnimation.Property.OPACITY, 0, clip.time.timing);
                    sound.stop = events.play(clip.id, level, pitch);
                }
            }
            sound.used = sound.id.equals(clip.id);
        }

        void end() {
            pcm.end();
            active = voices > 0;
            Iterator<Native> iter = nativeSounds.values().iterator();
            while (iter.hasNext()) {
                Native sound = iter.next();
                if (sound.used) continue;
                if (sound.stop != null) sound.stop.run();
                iter.remove();
            }
        }

        void stop() {
            pcm.close();
            for (Native sound : nativeSounds.values()) if (sound.stop != null) sound.stop.run();
            nativeSounds.clear();
            active = false;
        }
    }
}
