package areahint.titleeditor;

import areahint.data.ConfigData;
import java.util.ArrayList;
import java.util.List;

/** 样式和规则仅在应用时提交，公共字号仍与原指令使用相同配置。 */
public final class TitleDraft {
    private String titleSize, subtitleSize;
    private final String titleStyle, soundEvent;
    private final float pitch;
    private String fontId, projectId, projectName;
    final List<String> images = new ArrayList<>();
    private final boolean switched;
    private final TitleProject project;
    private final float initialVolume;
    private float volume;
    private int selected;
    private boolean legacy;
    private final boolean unreadable;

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
        initialVolume = volume = source.getSoundLevel();
        titleSize = source.getTitleSize();
        subtitleSize = source.getSubtitleSize();
        TitleProject stored = source.getTitleProject();
        unreadable = stored == null && source.titleProjectJson() != null;
        project = stored == null ? new TitleProject(TitleTiming.DEFAULT) : stored;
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
        initialVolume = source.initialVolume;
        volume = source.volume;
        titleSize = source.titleSize;
        subtitleSize = source.subtitleSize;
        project = source.project.copy();
        selected = source.selected;
        legacy = source.legacy;
        unreadable = source.unreadable;
    }

    // 打开本地或分享工程时只带入跳字公共参数，不读取发送方的客户端配置。
    TitleDraft(TitleDocument document, String id) {
        project = document.project.copy();
        switched = true;
        unreadable = false;
        legacy = document.legacy;
        titleStyle = document.titleStyle;
        titleSize = document.titleSize;
        subtitleSize = document.subtitleSize;
        soundEvent = document.soundEvent;
        initialVolume = volume = document.volume;
        pitch = document.pitch;
        fontId = document.font;
        projectId = id;
        projectName = document.name;
        images.addAll(document.images);
    }

    public String fontId() { return fontId; }
    void snapshotFont(String id) { if (fontId.isEmpty()) fontId = id; }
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
        if (index >= 0 && index < project.styles.size()) selected = index;
    }
    public int styleIndex() { return Math.min(selected, project.styles.size() - 1); }
    public TitleProject.Style style() { return project.styles.get(styleIndex()); }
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
        // 只合并实际改动的总音量，避免覆盖外层设置中未应用的滑块值。
        if (switched || volume != initialVolume) target.setSoundLevel(volume);
        if (switched) {
            target.setTitleStyle(titleStyle);
            target.setSoundEvent(soundEvent);
            target.setSoundPitch(pitch);
        }
        if (!unreadable) {
            target.setTitleProjectId(projectId);
            target.setTitleProjectName(projectName);
            target.setTitleFontId(fontId);
            target.setTitleImages(images);
        }
        target.setTitleSize(titleSize);
        target.setSubtitleSize(subtitleSize);
        // 重置单套时长不能丢掉其他等级、规则和局部表现，未知格式始终保留原文。
        if (!unreadable) target.setTitleProject(legacy && !project.advanced() ? null : project);
    }
}
