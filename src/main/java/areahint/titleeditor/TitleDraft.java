package areahint.titleeditor;

import areahint.data.ConfigData;

/** 只编辑当前工程的公共字号与默认片段，示例文字、播放头和世界数据不进入工程。 */
public final class TitleDraft {
    private String titleSize, subtitleSize;
    private TitleTiming timing;
    private boolean legacy;
    private final boolean unreadable;

    public TitleDraft(ConfigData source) {
        titleSize = source.getTitleSize();
        subtitleSize = source.getSubtitleSize();
        TitleProject project = source.getTitleProject();
        unreadable = project == null && source.titleProjectJson() != null;
        timing = project == null ? TitleTiming.DEFAULT : project.timing();
    }

    // 输入不完整时可丢弃本次修改，不把越界数字的前几位当成有效值提交。
    TitleDraft(TitleDraft source) {
        titleSize = source.titleSize;
        subtitleSize = source.subtitleSize;
        timing = source.timing;
        legacy = source.legacy;
        unreadable = source.unreadable;
    }

    public String titleSize() { return titleSize; }
    public String subtitleSize() { return subtitleSize; }
    public TitleTiming timing() { return timing; }
    public boolean canEditTiming() { return !unreadable; }

    public void size(boolean subtitle, String value) {
        if (subtitle && ConfigData.isValidSubtitleSize(value)) subtitleSize = value;
        if (!subtitle && ConfigData.isValidSize(value)) titleSize = value;
    }

    public void timing(TitleTiming timing) {
        if (unreadable) return;
        this.timing = java.util.Objects.requireNonNull(timing);
        legacy = false;
    }

    public void resetTiming() {
        if (unreadable) return;
        timing = TitleTiming.DEFAULT;
        legacy = true;
    }

    // 外层设置可能还留有其他未确认修改，不用整份配置覆盖它。
    public void mergeInto(ConfigData target) {
        target.setTitleSize(titleSize);
        target.setSubtitleSize(subtitleSize);
        // 未识别的工程继续原样留在配置中，避免旧客户端改字号时丢失新版图层。
        if (!unreadable) target.setTitleProject(legacy ? null : new TitleProject(timing));
    }
}
