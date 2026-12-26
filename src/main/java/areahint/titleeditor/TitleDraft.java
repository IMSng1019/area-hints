package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.font.TitleFontStore;
import java.util.ArrayList;
import java.util.List;

/** 样式和规则仅在应用时提交，公共字号仍与原指令使用相同配置。 */
public final class TitleDraft {
    private String titleSize, subtitleSize, titleStyle, soundEvent;
    private float pitch;
    private String fontId, projectId, projectName;
    final List<String> images = new ArrayList<>();
    private final boolean switched;
    private final TitleProject project;
    private final Initial initial;
    private boolean archivedFont;
    private float volume;
    private int selected;
    private boolean legacy;
    private int component = -1;
    private TitleProject.Style source;
    private final boolean unreadable;

    // 撤销、重做和重新链接沿用打开编辑器时的公共设置，不能把编辑中的值当成比较基准。
    private static final class Initial {
        final String titleSize, subtitleSize, titleStyle, fontId, soundEvent;
        final float volume, pitch;
        final boolean legacyLayout, legacyFont, legacySound;

        Initial(TitleDraft draft) {
            titleSize = draft.titleSize;
            subtitleSize = draft.subtitleSize;
            titleStyle = draft.titleStyle;
            fontId = draft.fontId;
            soundEvent = draft.soundEvent;
            volume = draft.volume;
            pitch = draft.pitch;
            legacyLayout = draft.project.legacyLayout;
            legacyFont = draft.project.legacyFont;
            legacySound = draft.project.legacySound;
        }
    }

    public TitleDraft(ConfigData source) {
        switched = false;
        titleStyle = source.getTitleStyle();
        soundEvent = source.getSoundEvent();
        pitch = source.getSoundPitch();
        fontId = source.getTitleFontId();
        projectId = source.getTitleProjectId();
        projectName = source.getTitleProjectName();
        // 旧配置可手工编辑，损坏的附件引用不能让整个编辑器无法打开。
        for (String id : source.getTitleImages()) {
            if (images.size() >= TitleDocument.MAX_IMAGES) break;
            if (TitleMedia.validId(id) && ".png".equals(TitleResources.extension(id)) && !images.contains(id)) images.add(id);
        }
        volume = source.getSoundLevel();
        titleSize = source.getTitleSize();
        subtitleSize = source.getSubtitleSize();
        TitleProject stored = source.getTitleProject();
        unreadable = stored == null && source.titleProjectJson() != null;
        project = stored == null ? new TitleProject(TitleTiming.DEFAULT) : stored;
        initial = new Initial(this);
    }

    // 数字输入可回滚到编辑前的整份草稿，嵌套图层不可与原草稿共享。
    TitleDraft(TitleDraft source) {
        switched = source.switched;
        titleStyle = source.titleStyle;
        soundEvent = source.soundEvent;
        pitch = source.pitch;
        fontId = source.fontId;
        projectId = source.projectId;
        projectName = source.projectName;
        images.addAll(source.images);
        initial = source.initial;
        archivedFont = source.archivedFont;
        volume = source.volume;
        titleSize = source.titleSize;
        subtitleSize = source.subtitleSize;
        project = source.project.copy();
        selected = source.selected;
        legacy = source.legacy;
        unreadable = source.unreadable;
        editComponent(source.component);
        if (this.source != null) this.source.timing = source.timing();
    }

    // 打开本地或分享工程时只带入跳字公共参数，不读取发送方的客户端配置。
    TitleDraft(TitleDocument document, String id) {
        this(document, id, null);
    }

    TitleDraft(TitleDocument document, String id, TitleDraft previous) {
        project = document.project.copy();
        switched = previous == null || previous.switched;
        unreadable = false;
        legacy = document.legacy;
        titleStyle = document.titleStyle;
        titleSize = document.titleSize;
        subtitleSize = document.subtitleSize;
        soundEvent = document.soundEvent;
        volume = document.volume;
        pitch = document.pitch;
        fontId = document.font;
        projectId = id;
        projectName = document.name;
        images.addAll(document.images);
        initial = previous == null ? new Initial(this) : previous.initial;
        archivedFont = previous != null && (previous.fontId.isEmpty()
                || previous.archivedFont && previous.fontId.equals(fontId));
    }

    public String fontId() { return fontId; }
    void snapshotFont(String id) {
        if (!fontId.isEmpty()) return;
        fontId = id;
        archivedFont = true;
    }
    void fontId(String id) {
        if (!TitleFontStore.validId(id)) return;
        fontId = id;
        archivedFont = false;
    }
    void titleStyle(String style) {
        if (ConfigData.isValidStyleMode(style)) titleStyle = style;
    }
    void sound(String id, float value) {
        if (!ConfigData.isValidSoundEventId(id)) return;
        soundEvent = id.trim().toLowerCase(java.util.Locale.ROOT);
        pitch = ConfigData.clampSoundPitch(value);
    }
    public boolean switched() { return switched; }
    String projectId() { return projectId; }
    String projectName() { return projectName; }
    void identify(String id, String name) {
        projectId = id;
        projectName = name;
    }
    String titleStyle() { return titleStyle; }
    String soundEvent() { return soundEvent; }
    float pitch() { return pitch; }
    boolean legacy() { return legacy; }

    public TitleProject project() { return project; }

    // 切页、选择样式和试播不改变工程，不应占用撤销步骤。
    boolean sameContent(TitleDraft other) {
        return volume == other.volume && legacy == other.legacy && titleSize.equals(other.titleSize) && subtitleSize.equals(other.subtitleSize)
                && titleStyle.equals(other.titleStyle) && soundEvent.equals(other.soundEvent) && pitch == other.pitch
                && fontId.equals(other.fontId) && images.equals(other.images) && project.sameAs(other.project);
    }
    public void selectStyle(int index) {
        if (component < 0 && index >= 0 && index < project.styles.size()) selected = index;
    }
    public int styleIndex() { return Math.min(selected, project.styles.size() - 1); }
    public TitleProject.Style style() { return source == null ? project.styles.get(styleIndex()) : source; }
    int component() { return component; }

    // 源编辑复用普通的画布和时间轴，层表直接对应本次草稿里的模板，局部时钟不写入整体样式。
    void editComponent(int index) {
        component = index;
        source = index < 0 ? null : new TitleProject.Style(project.components.get(index));
        if (source != null) source.timing = project.styles.get(styleIndex()).timing;
    }
    public float volume() { return volume; }
    public void volume(float value) { volume = ConfigData.normalizeSoundLevel(value); }
    public String titleSize() { return titleSize; }
    public String subtitleSize() { return subtitleSize; }
    public TitleTiming timing() { return style().timing; }
    public boolean canEditTiming() { return !unreadable; }

    public void size(boolean subtitle, String value) {
        if (subtitle && ConfigData.isValidSubtitleSize(value)) subtitleSize = value;
        if (!subtitle && ConfigData.isValidSize(value)) titleSize = value;
    }

    public void timing(TitleTiming timing) {
        if (unreadable) return;
        style().timing = java.util.Objects.requireNonNull(timing);
        legacy = false;
    }

    public void resetTiming() {
        if (unreadable) return;
        style().timing = TitleTiming.DEFAULT;
        legacy = styleIndex() == 0;
    }

    public void mergeInto(ConfigData target) {
        mergeInto(target, null);
    }

    // 生效配置和外层草稿分别合并；只有显式切换工程才整体带入工程的公共参数。
    public void mergeInto(ConfigData target, TitleFontStore.Draft pendingFont) {
        if (switched || !titleSize.equals(initial.titleSize)) target.setTitleSize(titleSize);
        if (switched || !subtitleSize.equals(initial.subtitleSize)) target.setSubtitleSize(subtitleSize);
        if (switched || volume != initial.volume) target.setSoundLevel(volume);
        boolean styleChanged = switched || !titleStyle.equals(initial.titleStyle);
        boolean soundChanged = switched || !soundEvent.equals(initial.soundEvent) || pitch != initial.pitch;
        if (styleChanged) target.setTitleStyle(titleStyle);
        if (soundChanged) {
            target.setSoundEvent(soundEvent);
            target.setSoundPitch(pitch);
        }
        if (unreadable) return;
        target.setTitleProjectId(projectId);
        target.setTitleProjectName(projectName);
        target.setTitleImages(images);

        // 首次保存只给旧公共字体归档，设置页已拖入或重置的字体仍要等玩家点完成。
        boolean fontChanged = switched || !archivedFont && !fontId.equals(initial.fontId);
        if (fontChanged) {
            target.setTitleFontId(fontId);
            if (pendingFont != null) pendingFont.discard();
        } else if (archivedFont && target.getTitleFontId().equals(initial.fontId)
                && (pendingFont == null || !pendingFont.changed())) target.setTitleFontId(fontId);

        // 旧设置的三个独立开关保存在工程内，外层未提交的选择不能写进生效快照。
        TitleProject next = legacy && !project.advanced() ? null : project;
        TitleProject outer = next == null || switched ? null : target.getTitleProject();
        if (outer != null) {
            boolean layout = !styleChanged && project.legacyLayout == initial.legacyLayout;
            boolean font = !fontChanged && project.legacyFont == initial.legacyFont;
            boolean sound = !soundChanged && project.legacySound == initial.legacySound;
            if (layout && project.legacyLayout != outer.legacyLayout || font && project.legacyFont != outer.legacyFont
                    || sound && project.legacySound != outer.legacySound) {
                next = project.copy();
                if (layout) next.legacyLayout = outer.legacyLayout;
                if (font) next.legacyFont = outer.legacyFont;
                if (sound) next.legacySound = outer.legacySound;
            }
        }
        target.setTitleProject(next);
    }
}
