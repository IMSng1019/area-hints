package areahint.classic;

import areahint.data.ConfigData;
import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleProject;
import java.io.IOException;
import java.util.*;

/** 配置面板统一保留草稿，选择音符、输入自定义倍率或取消时不提前写入磁盘。 */
final class ClassicMenuSettings {
    private static final Map<String,String> FIELDS = new LinkedHashMap<>();
    static {
        FIELDS.put("enabled","enabled"); FIELDS.put("frequency","frequency");
        FIELDS.put("replacesoundevent","sound_event"); FIELDS.put("soundlevel","sound_level");
        FIELDS.put("hintrender","hint_render"); FIELDS.put("titlestyle","title_style");
        FIELDS.put("font","font");
        FIELDS.put("hideParentTitleOnReturn","hide_parent_title_on_return");
        FIELDS.put("titlesize","title_size"); FIELDS.put("replacesubtitlesize","subtitle_size");
        FIELDS.put("replacebutton","record_key"); FIELDS.put("language","language");
        FIELDS.put("languageLocked","language_locked"); FIELDS.put("bound","bound_viz");
        FIELDS.put("mini","xaero_minimap_overlay"); FIELDS.put("worldMap","xaero_world_map_overlay");
        FIELDS.put("settp","teleport_format");
    }
    private static final List<String> LANGS=Arrays.asList("de_de","en_pt","en_us","es_es","fr_fr","ja_jp","ko_kr","ru_ru","zh_cn","zh_cn_neko","zh_tw");
    private static final List<String> LANGUAGE_NAMES=Arrays.asList("Deutsch","Pirate Speak","English","Español","Français","日本語","한국어","Русский","简体中文","简体中文（喵）","繁體中文");
    private final ClassicMenuFlow ui;
    private ConfigData draft;
    private TitleFontStore.Draft fontDraft;
    private ClassicMenuFlow.Page form, standaloneParent;
    private ClassicMenuFlow.Page keyConfirmation;
    private Runnable confirmKey;

    void keyDecision(String decision) {
        if (ui.page == null || form != null) return;
        if ("confirm".equals(decision) && ui.page == keyConfirmation && confirmKey != null) {
            Runnable apply = confirmKey;
            confirmKey = null;
            apply.run();
        } else if ("cancel".equals(decision) && (ui.page.key != null || ui.page == keyConfirmation)) {
            confirmKey = null;
            if (standaloneParent == null) ui.host.close(); else ui.returnTo(standaloneParent);
        }
    }
    ClassicMenuSettings(ClassicMenuFlow ui) { this.ui=ui; }
    private String t(String key) { return ui.t(key); }
    private String label(String op) { return t("screen.areahint.config."+FIELDS.get(op)); }

    private void openEditor(boolean layers) {
        ui.open(t("areahint.title_editor.title"),page -> {
            if (page.titleEditor != null) return;
            page.titleEditor = new ClassicTitleEditor(ui,draft,form == null ? null : fontDraft);
            if (layers) page.titleEditor.panel.openLayers();
        });
    }

    void open() {
        draft=ClassicClientSettings.get().copy();
        fontDraft=ClassicClientSettings.titleFonts.edit();
        ui.open(t("screen.areahint.config.title"),p -> {
            p.action(t("areahint.title_editor.title"),() -> openEditor(false));
            for (String field:FIELDS.keySet()) {
                p.action(label(field)+"   "+value(field),() -> select(field));
                if ("font".equals(field)) {
                    p.fontRow=p.entries.get(p.entries.size()-1);
                    p.fontPreview=fontPreview();
                }
            }
            p.info(t("screen.areahint.config.group.singleplayer_dimension_names"));
            for (String id : ConfigData.DEFAULT_DIMENSION_NAMES.keySet()) {
                String label = t("screen.areahint.config.dimension." + id.substring("minecraft:".length()));
                String name = draft.getSingleplayerDimensionName(id);
                p.action(label + "   " + name, () -> ui.input(label, name, ConfigData.DIMENSION_NAME_MAX_LENGTH, value -> {
                    draft.setSingleplayerDimensionName(id, value);
                    finish();
                }));
            }
            p.action(t("screen.areahint.config.done"),() -> { if (save()) ui.back(); });
            p.action(t("screen.areahint.config.cancel"),ui::back);
            p.action(t("screen.areahint.config.reset"),() -> { draft=new ConfigData(); fontDraft.reset(); ui.refresh(); });
        });
        form=ui.page;
    }
    void standalone(String field) {
        standaloneParent=ui.page; form=null; draft=ClassicClientSettings.get().copy();
        select(field);
    }
    private boolean save() {
        if (form!=null) {
            try { if (draft.getTitleFontId().isEmpty()) fontDraft.save(ClassicClientSettings.get(),draft); }
            catch (IOException | SecurityException error) {
                ui.showError("screen.areahint.config.font.save_failed");
                return false;
            }
        }
        try {
            ClassicClientSettings.save(draft);
            ui.host.applySettings();
            return true;
        } catch (IOException invalid) {
            ui.showError("vizedit.error.storage");
            return false;
        }
    }
    private String on(boolean enabled) { return t("screen.areahint.config.value."+(enabled?"on":"off")); }
    private areahint.font.TitleFont fontPreview() {
        return ClassicClientSettings.titleFonts.resolve(draft.getTitleFontId(),fontDraft.preview());
    }
    private String value(String op) {
        switch (op) {
            case "enabled": return on(draft.isEnabled());
            case "frequency": return ConfigData.formatFrequency(draft.getFrequency())+" Hz";
            case "soundlevel": return ConfigData.formatSoundLevel(draft.getSoundLevel());
            case "titlestyle": return draft.isCustomTitleStyle() ? t("screen.areahint.config.value.custom")
                    : t("commandui.titlestyle."+draft.getTitleStyle());
            case "hideParentTitleOnReturn": return on(draft.shouldHideParentTitleOnReturn());
            case "titlesize": return size(draft.getTitleSize());
            case "font": return draft.isCustomTitleFont() ? t("screen.areahint.config.value.custom")
                    : t(fontPreview()!=null ? "screen.areahint.config.font.reset" :
                    ui.host.supportsFontDrop() ? "screen.areahint.config.font.drop" : "screen.areahint.config.font.path");
            case "replacesubtitlesize": return size(draft.getSubtitleSize());
            case "replacesoundevent": return draft.customTitleSound() ? t("screen.areahint.config.value.custom")
                    : "none".equals(draft.getSoundEvent()) ? t("commandui.common.none") : draft.getSoundEvent()+" ×"+draft.getSoundPitch();
            case "language": return language(draft.getLanguage());
            case "languageLocked": return on(draft.isLanguageLocked());
            case "bound": return on(draft.isBoundVizEnabled());
            case "mini": return on(draft.isXaeroMinimapOverlayEnabled());
            case "worldMap": return on(draft.isXaeroWorldMapOverlayEnabled());
            case "replacebutton": return ui.host.keyName(draft.getRecordKey());
            case "settp": return draft.getTeleportFormat();
            default: return draft.getHintRender();
        }
    }
    private String size(String value) { return value.startsWith("custom:") ? value.substring(7)+"×" : t("commandui.common.size."+value); }
    private String language(String locale) { int i=LANGS.indexOf(locale); return i<0 ? locale : LANGUAGE_NAMES.get(i); }
    private void finish() {
        if (form!=null) ui.returnTo(form);
        else if (save()) {
            if (standaloneParent==null) ui.host.close();
            else ui.returnTo(standaloneParent);
        }
    }
    private void choose(String op,String... values) {
        String[] args=new String[values.length+1]; args[0]=op;
        System.arraycopy(values,0,args,1,values.length);
        try {
            draft=ClassicClientSettings.change(draft,args);
            finish();
        } catch (IllegalArgumentException e) { ui.showError("vizedit.client.invalid_fields"); }
    }
    void dropFont(List<java.nio.file.Path> paths) {
        if (ui.page==null || ui.page!=form) return;
        if (fontDraft.drop(paths)) {
            draft.setTitleFontId("");
            draft.useLegacyTitleFont(true);
            ui.refresh();
            ui.status=t("screen.areahint.config.font.ready");
        } else ui.showError("screen.areahint.config.font.invalid");
    }

    private void select(String op) {
        switch (op) {
            case "font":
                if (draft.isCustomTitleFont()) {
                    openEditor(false);
                    ui.page.titleEditor.panel.openFonts();
                    return;
                }
                if (fontPreview()!=null) {
                    // 工程使用独立素材时只改引用，旧的公共字体仍留在原处。
                    if (draft.getTitleFontId().isEmpty()) fontDraft.reset();
                    else draft.setTitleFontId("minecraft");
                    ui.status="";
                    ui.refresh();
                } else {
                    ui.input(t("screen.areahint.config.font.path"),"",4096,path -> {
                        if (fontDraft.paste(path)) {
                            draft.setTitleFontId("");
                            finish();
                        }
                        else ui.showError("screen.areahint.config.font.invalid");
                    });
                }
                return;
            case "enabled": draft.setEnabled(!draft.isEnabled()); ui.refresh(); return;
            case "hideParentTitleOnReturn": draft.setHideParentTitleOnReturn(!draft.shouldHideParentTitleOnReturn()); ui.refresh(); return;
            case "bound": draft.setBoundVizEnabled(!draft.isBoundVizEnabled()); ui.refresh(); return;
            case "mini": draft.setXaeroMinimapOverlayEnabled(!draft.isXaeroMinimapOverlayEnabled()); ui.refresh(); return;
            case "worldMap": draft.setXaeroWorldMapOverlayEnabled(!draft.isXaeroWorldMapOverlayEnabled()); ui.refresh(); return;
            case "languageLocked": draft.setLanguageLocked(!draft.isLanguageLocked()); ui.refresh(); return;
            case "replacebutton":
                ui.open(label(op),p -> {
                    p.info(t("screen.areahint.config.record_key.listening"));
                    p.key=key -> {
                        if (key==-1) return;
                        Runnable accept=() -> { draft.setRecordKey(key); finish(); };
                        if (form==null) {
                            ui.confirm(label(op),ui.host.keyName(key),accept);
                            keyConfirmation=ui.page;
                            confirmKey=accept;
                        }
                        else accept.run();
                    };
                });
                return;
            case "frequency":
                ui.input(label(op),ConfigData.formatFrequency(draft.getFrequency()),16,s -> choose(op,s)); return;
            case "soundlevel":
                ui.input(label(op),ConfigData.formatSoundLevel(draft.getSoundLevel()),16,s -> choose(op,s)); return;
            case "replacesoundevent": sounds(); return;
            default: choices(op);
        }
    }
    private void choices(String op) {
        ui.open(label(op),p -> {
            p.info(t("commandui.common.current")+"   "+value(op));
            if ("language".equals(op)) {
                p.action(t("commandui.common.size.auto"),() -> choose(op,"auto"));
                for (String locale : ClassicLanguage.clientLocales()) p.action(language(locale),() -> choose(op,locale));
            } else if ("titlesize".equals(op) || "replacesubtitlesize".equals(op)) {
                if ("replacesubtitlesize".equals(op)) p.action(size("auto"),() -> choose(op,"auto"));
                for (String v:Arrays.asList("extra_small","small","medium_small","medium","medium_large","large","extra_large"))
                    p.action(size(v),() -> choose(op,v));
                p.action(t("commandui.common.size.custom"),() -> ui.input(t("commandui.common.size.custom"),"",12,s -> {
                    try {
                        float scale=Float.parseFloat(s);
                        if (!(scale>=ConfigData.CUSTOM_SIZE_MIN && scale<=ConfigData.CUSTOM_SIZE_MAX)) throw new NumberFormatException();
                        choose(op,ConfigData.formatCustomSize(scale));
                    } catch (NumberFormatException bad) { ui.showError("vizedit.client.invalid_fields"); }
                }));
            } else {
                List<String> values="hintrender".equals(op) ? Arrays.asList("CPU","OpenGL") : "titlestyle".equals(op)
                        ? Arrays.asList("full","simple","mixed") : Arrays.asList("tp","minecraft:tp","teleport","minecraft:teleport");
                if ("titlestyle".equals(op)) {
                    TitleProject project = draft.getTitleProject();
                    if (project != null && project.hasCustomLayout())
                        p.action(t("screen.areahint.config.value.custom"),() -> openEditor(true));
                }
                for (String v:values) p.action("titlestyle".equals(op)?t("commandui.titlestyle."+v):v,() -> choose(op,v));
            }
        });
    }
    private void sounds() {
        SortedSet<String> ids=new TreeSet<>();
        for (String id:ui.host.soundIds()) ids.add(id);
        ui.open(label("replacesoundevent"),p -> {
            p.searchable=true;
            p.info(t("commandui.common.current")+"   "+value("replacesoundevent"));
            TitleProject project=draft.getTitleProject();
            if (project!=null && project.hasCustomSound()) {
                p.action(t("screen.areahint.config.value.custom"),() -> {
                    openEditor(false);
                    ui.page.titleEditor.panel.openAudio();
                });
            }
            p.action(t("commandui.common.none"),() -> choose("replacesoundevent","none"));
            for (String id:ids) p.action(id,() -> sound(id));
        });
    }
    private void sound(String id) {
        ui.host.previewSound(id,1);
        ui.open(id,p -> {
            if (ClassicSounds.instrument(id)) {
                for (int i=0;i<=24;i++) {
                    final float pitch=ClassicSounds.pitch(i);
                    p.action((i+1)+"   ×"+String.format(Locale.ROOT,"%.3f",pitch),() -> {
                        ui.host.previewSound(id,pitch);
                        ui.confirm(id,"×"+pitch,() -> choose("replacesoundevent","select",id,Float.toString(pitch)));
                    });
                }
            } else p.action(t("commandui.button.confirm"),() -> choose("replacesoundevent","select",id));
        });
    }
}
