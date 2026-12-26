package areahint.soundevent;

import areahint.AreashintClient;
import areahint.config.ClientConfig;
import areahint.i18n.I18nManager;
import areahint.render.TitlePreviewRenderer;
import areahint.titleeditor.TitleAudio;
import areahint.titleeditor.TitleContext;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleSequence;
import areahint.titleeditor.TitleSound;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;

import java.nio.file.Path;

/** 游戏资源由客户端按需读取，专服和未开启声音工程的 HUD 不初始化播放器。 */
public final class TitleAudioClient {
    private static TitleSound sound;
    private static TitleSequence owner;
    private static Object resources;
    private static int generation;

    private TitleAudioClient() {}

    public static TitleSound current() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (sound == null) {
            sound = new TitleSound(AreashintClient.getConfigDir(), (namespace, path) -> {
                Identifier id = Identifier.tryParse(namespace + ":" + path);
                if (id == null) return null;
                return client.getResourceManager().open(id);
            }, (id, volume, pitch) -> {
                var event = SoundEventCatalog.resolve(id);
                if (event.isEmpty()) return null;
                //? if >=1.21.11 {
                /*var instance = PositionedSoundInstance.ui(event.get(), pitch, volume);*/
                //?} else {
                var instance = PositionedSoundInstance.master(event.get(), pitch, volume);
                //?}
                var manager = client.getSoundManager();
                manager.play(instance);
                return () -> manager.stop(instance);
            });
        }
        if (resources != client.getResourceManager()) {
            if (resources != null) reloadResources();
            resources = client.getResourceManager();
            // F3+T 会在同一个资源管理器中替换资源包，按管理器注册一次缓存失效通知。
            if (resources instanceof net.minecraft.resource.ReloadableResourceManagerImpl manager) {
                manager.registerReloader((net.minecraft.resource.SynchronousResourceReloader) ignored -> {
                    if (manager == resources && sound != null) reloadResources();
                });
            }
        }
        // 1.21.6 起分类有效音量已经包含游戏主音量。
        //? if >=1.21.6 {
        /*sound.outputLevel(client.options.getSoundVolume(SoundCategory.PLAYERS));*/
        //?} else {
        sound.outputLevel(client.options.getSoundVolume(SoundCategory.MASTER)
                * client.options.getSoundVolume(SoundCategory.PLAYERS));
        //?}
        return sound;
    }

    public static void attach(TitleEditorPanel panel) {
        TitleSound session = current();
        session.configured(ClientConfig.getSoundEvent(), ClientConfig.getSoundPitch());
        for (SoundEventCatalog.Category category : SoundEventCatalog.getCategories()) {
            for (var instrument : category.instruments()) {
                for (var note : instrument.notes()) session.event(note.soundId(), note.pitch(), note.note(), category.key());
            }
            for (var item : category.sounds()) session.event(item.soundId(), item.pitch(), -1, category.key());
        }
        session.chooser(TitleAudioClient::choose);
        session.attach(panel);
    }

    private static Path choose() {
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*.wav"), stack.UTF8("*.ttf"),
                    stack.UTF8("*.png"), stack.UTF8("*.svg"), stack.UTF8("*.areahints"));
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(
                    I18nManager.translate("areahint.title_editor.import_audio"), "", filters, "WAV / TTF / PNG / SVG / .areahints", false);
            return path == null ? null : Path.of(path);
        }
    }

    public static int generation() { return generation; }

    public static TitleAudio.Clip prompt(TitleProject project, TitleContext context, TitleProject.Visit visit) {
        String id = ClientConfig.getSoundEvent();
        if (!TitleSound.validEvent(id)) return null;
        return current().prompt(project, context, visit, id, ClientConfig.getSoundPitch());
    }

    private static void reloadResources() {
        sound.reload();
        ClientConfig.titleFonts().releasePages();
        TitlePreviewRenderer.releaseTextures(true);
        TitlePreviewRenderer.releaseTextures(false);
    }

    public static void update(TitleSequence sequence, long now) {
        owner = sequence;
        current().update(sequence, now, ClientConfig.getSoundLevel());
    }

    public static void stop(TitleSequence sequence) {
        if (owner != sequence) return;
        owner = null;
        if (sound != null) sound.stopHud();
    }

    // 应用工程、恢复旧提示音或重载后，使旧播放快照失效，不能在下一帧重新发声。
    public static void changed() {
        generation++;
        if (sound != null) sound.reload();
        TitlePreviewRenderer.releaseTextures(false);
        owner = null;
    }

    public static void disconnect() {
        if (sound != null) sound.clear();
        TitlePreviewRenderer.releaseTextures(true);
        TitlePreviewRenderer.releaseTextures(false);
        owner = null;
        sound = null;
        generation++;
    }
}
