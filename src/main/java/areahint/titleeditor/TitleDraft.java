package areahint.titleeditor;

import areahint.data.ConfigData;

/** 样式和规则仅在应用时提交，公共字号仍与原指令使用相同配置。 */
public final class TitleDraft {
    private String titleSize, subtitleSize;
    private final TitleProject project;
    private int selected;
    private boolean legacy;
    private final boolean unreadable;

    public TitleDraft(ConfigData source) {
        titleSize = source.getTitleSize();
        subtitleSize = source.getSubtitleSize();
        TitleProject stored = source.getTitleProject();
        unreadable = stored == null && source.titleProjectJson() != null;
        project = stored == null ? new TitleProject(TitleTiming.DEFAULT) : stored;
    }

    // 数字输入可回滚到编辑前的整份草稿，嵌套图层不可与原草稿共享。
    TitleDraft(TitleDraft source) {
        titleSize = source.titleSize;
        subtitleSize = source.subtitleSize;
        project = source.project.copy();
        selected = source.selected;
        legacy = source.legacy;
        unreadable = source.unreadable;
    }

    public TitleProject project() { return project; }

    // 切页、选择样式和试播不改变工程，不应占用撤销步骤。
    boolean sameContent(TitleDraft other) {
        return legacy == other.legacy && titleSize.equals(other.titleSize) && subtitleSize.equals(other.subtitleSize)
                && project.sameAs(other.project);
    }
    public void selectStyle(int index) {
        if (index >= 0 && index < project.styles.size()) selected = index;
    }
    public int styleIndex() { return Math.min(selected, project.styles.size() - 1); }
    public TitleProject.Style style() { return project.styles.get(styleIndex()); }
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
        target.setTitleSize(titleSize);
        target.setSubtitleSize(subtitleSize);
        // 重置单套时长不能丢掉其他等级、规则和局部表现，未知格式始终保留原文。
        if (!unreadable) target.setTitleProject(legacy && !project.advanced() ? null : project);
    }
}
