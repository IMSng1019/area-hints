package areahint.gui;

import areahint.AreashintClient;
import areahint.config.ClientConfig;
import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.font.TitleFontStore;
import areahint.i18n.I18nManager;
import areahint.render.TitleRenderHelper;
import areahint.render.VulkanModCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.ElementListWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

public class AreasHintConfigScreen extends Screen {
    private static final int BUTTON_WIDTH = 150;
    private static final int COMPACT_BUTTON_WIDTH = 96;
    private static final int INPUT_WIDTH = 58;
    private static final int INPUT_GAP = 6;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BOTTOM_BUTTON_WIDTH = 74;
    private static final int LIST_SCROLLBAR_GAP = 10;
    private static final int FREQUENCY_MIN = 1;
    private static final int FREQUENCY_MAX = 60;
    // 仅保留无符号、无额外前导零且最多两位小数的普通十进制输入状态。
    private static final Pattern PLAIN_SOUND_LEVEL_PATTERN = Pattern.compile(
            "(?:0(?:\\.\\d{0,2})?|1(?:\\.0{0,2})?|\\.\\d{1,2})");
    private static final String[] RENDER_MODES = {"CPU", "OpenGL", "Vulkan"};
    private static final String[] STYLE_MODES = {"full", "simple", "mixed"};
    private static final String[] SIZE_MODES = {"extra_large", "large", "medium_large", "medium", "medium_small", "small", "extra_small"};
    private static final String[] SUBTITLE_SIZE_MODES = {"auto", "extra_large", "large", "medium_large", "medium", "medium_small", "small", "extra_small"};
    private static final String[] TELEPORT_FORMATS = {"tp", "minecraft:tp", "teleport", "minecraft:teleport"};

    private final Screen parent;
    private final TitleFontStore.Draft fontDraft = ClientConfig.titleFonts().edit();
    private ButtonWidget fontButton;
    private String fontStatus;
    private long fontStatusUntil;
    private ConfigData draft;
    private ConfigListWidget list;
    private boolean listeningForKey;
    private boolean frequencyUsesCustomInput;
    private boolean syncingTextField;
    private FrequencySlider frequencySlider;
    private TextFieldWidget frequencyInput;
    private SoundLevelSlider soundLevelSlider;
    private TextFieldWidget soundLevelInput;
    private ButtonWidget titleSizeButton;
    private TextFieldWidget titleSizeInput;
    private ButtonWidget subtitleSizeButton;
    private TextFieldWidget subtitleSizeInput;

    public AreasHintConfigScreen(Screen parent) {
        super(Text.literal(t("screen.areahint.config.title")));
        this.parent = parent;
        this.draft = ClientConfig.copy();
    }

    @Override
    protected void init() {
        this.listeningForKey = false;
        this.list = new ConfigListWidget(this.client, this.width, this.height, 32, this.height - 32);
        this.addDrawableChild(this.list);
        rebuildList();
        addFooterButtons();
    }

    private void rebuildList() {
        this.list.clearConfigEntries();
        this.list.addGroup("screen.areahint.config.group.general");
        this.list.addButton("screen.areahint.config.enabled", onOffButton(draft.isEnabled(), button -> {
            draft.setEnabled(!draft.isEnabled());
            button.setMessage(onOffText(draft.isEnabled()));
        }));
        this.frequencySlider = new FrequencySlider(0, 0, COMPACT_BUTTON_WIDTH, BUTTON_HEIGHT);
        this.frequencyInput = createFrequencyInput();
        this.list.addButton("screen.areahint.config.frequency", List.of(this.frequencySlider, this.frequencyInput));
        this.list.addButton("screen.areahint.config.group.title", cycleButton(Text.literal(t("areahint.title_editor.title")),
                button -> this.client.setScreen(new TitleEditorScreen(this, draft))));

        this.list.addGroup("screen.areahint.config.group.singleplayer_dimension_names");
        ConfigData.DEFAULT_DIMENSION_NAMES.forEach((dimensionId, defaultName) -> {
            String key = "screen.areahint.config.dimension." + dimensionId.substring(dimensionId.indexOf(':') + 1);
            TextFieldWidget input = new TextFieldWidget(this.textRenderer, 0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, Text.literal(t(key)));
            input.setMaxLength(ConfigData.DIMENSION_NAME_MAX_LENGTH);
            input.setText(draft.getSingleplayerDimensionName(dimensionId));
            input.setPlaceholder(Text.literal(defaultName));
            input.setChangedListener(value -> draft.setSingleplayerDimensionName(dimensionId, value));
            this.list.addButton(key, input);
        });

        this.list.addGroup("screen.areahint.config.group.sound");
        // 重建控件前先把草稿量化到界面的 0.01 精度，避免显示值与最终保存值不一致。
        this.draft.setSoundLevel(ConfigData.normalizeSoundLevel(this.draft.getSoundLevel()));
        this.list.addButton("screen.areahint.config.sound_event", cycleButton(soundEventText(), button -> {
            if (draft.customTitleSound()) {
                this.client.setScreen(TitleEditorScreen.audio(this, draft));
                return;
            }
            areahint.soundevent.SoundEventVisualController.openForConfig(
                    this, this.draft, () -> button.setMessage(soundEventText()));
        }));
        this.soundLevelSlider = new SoundLevelSlider(0, 0, COMPACT_BUTTON_WIDTH, BUTTON_HEIGHT);
        this.soundLevelInput = createSoundLevelInput();
        this.list.addButton("screen.areahint.config.sound_level", List.of(this.soundLevelSlider, this.soundLevelInput));

        this.list.addGroup("screen.areahint.config.group.title");
        this.fontButton = cycleButton(fontButtonText(), button -> changeFont());
        this.list.addButton("screen.areahint.config.font", this.fontButton);
        this.list.addButton("screen.areahint.config.hint_render", cycleButton(renderText(draft.getHintRender()), button -> {
            draft.setHintRender(nextRenderMode(draft.getHintRender()));
            button.setMessage(renderText(draft.getHintRender()));
        }));
        this.list.addButton("screen.areahint.config.title_style", cycleButton(draft.isCustomTitleStyle()
                ? Text.literal(t("screen.areahint.config.value.custom")) : styleText(draft.getTitleStyle()), button -> {
            if (draft.isCustomTitleStyle()) {
                this.client.setScreen(TitleEditorScreen.layers(this, draft));
                return;
            }
            draft.setTitleStyle(nextValue(draft.getTitleStyle(), STYLE_MODES));
            button.setMessage(styleText(draft.getTitleStyle()));
        }));
        ButtonWidget parentTitleToggle = onOffButton(draft.shouldHideParentTitleOnReturn(), button -> {
            draft.setHideParentTitleOnReturn(!draft.shouldHideParentTitleOnReturn());
            button.setMessage(onOffText(draft.shouldHideParentTitleOnReturn()));
        });
        parentTitleToggle.setWidth(COMPACT_BUTTON_WIDTH);
        this.list.addButton("screen.areahint.config.hide_parent_title_on_return", parentTitleToggle);
        this.titleSizeButton = cycleButton(sizeText(draft.getTitleSize()), button -> {
            draft.setTitleSize(nextValue(draft.getTitleSize(), SIZE_MODES));
            button.setMessage(sizeText(draft.getTitleSize()));
            if (titleSizeInput != null) {
                setTextFieldSilently(titleSizeInput, getTitleSizeInputText());
            }
            if ("auto".equals(draft.getSubtitleSize()) && subtitleSizeInput != null) {
                setTextFieldSilently(subtitleSizeInput, getSubtitleSizeInputText());
            }
        });
        this.titleSizeInput = createSizeInput(false);
        this.list.addButton("screen.areahint.config.title_size", List.of(this.titleSizeButton, this.titleSizeInput));
        this.subtitleSizeButton = cycleButton(subtitleSizeText(draft.getSubtitleSize()), button -> {
            draft.setSubtitleSize(nextValue(draft.getSubtitleSize(), SUBTITLE_SIZE_MODES));
            button.setMessage(subtitleSizeText(draft.getSubtitleSize()));
            if (subtitleSizeInput != null) {
                setTextFieldSilently(subtitleSizeInput, getSubtitleSizeInputText());
            }
        });
        this.subtitleSizeInput = createSizeInput(true);
        this.list.addButton("screen.areahint.config.subtitle_size", List.of(this.subtitleSizeButton, this.subtitleSizeInput));

        this.list.addGroup("screen.areahint.config.group.input");
        this.list.addButton("screen.areahint.config.record_key", cycleButton(recordKeyText(), button -> {
            listeningForKey = true;
            button.setMessage(Text.literal(t("screen.areahint.config.record_key.listening")));
        }));

        this.list.addGroup("screen.areahint.config.group.language");
        this.list.addButton("screen.areahint.config.language", cycleButton(languageText(draft.getLanguage()), button -> {
            List<String> languages = getLanguages();
            if (!languages.isEmpty()) {
                String current = draft.getLanguage();
                int index = languages.indexOf(current);
                draft.setLanguage(languages.get((index + 1 + languages.size()) % languages.size()));
                button.setMessage(languageText(draft.getLanguage()));
            }
        }));
        this.list.addButton("screen.areahint.config.language_locked", onOffButton(draft.isLanguageLocked(), button -> {
            draft.setLanguageLocked(!draft.isLanguageLocked());
            button.setMessage(onOffText(draft.isLanguageLocked()));
        }));

        this.list.addGroup("screen.areahint.config.group.advanced");
        this.list.addButton("screen.areahint.config.bound_viz", onOffButton(draft.isBoundVizEnabled(), button -> {
            draft.setBoundVizEnabled(!draft.isBoundVizEnabled());
            button.setMessage(onOffText(draft.isBoundVizEnabled()));
        }));
        this.list.addButton("screen.areahint.config.xaero_minimap_overlay", onOffButton(draft.isXaeroMinimapOverlayEnabled(), button -> {
            draft.setXaeroMinimapOverlayEnabled(!draft.isXaeroMinimapOverlayEnabled());
            button.setMessage(onOffText(draft.isXaeroMinimapOverlayEnabled()));
        }));
        this.list.addButton("screen.areahint.config.xaero_world_map_overlay", onOffButton(draft.isXaeroWorldMapOverlayEnabled(), button -> {
            draft.setXaeroWorldMapOverlayEnabled(!draft.isXaeroWorldMapOverlayEnabled());
            button.setMessage(onOffText(draft.isXaeroWorldMapOverlayEnabled()));
        }));
        this.list.addButton("screen.areahint.config.teleport_format", cycleButton(Text.literal(draft.getTeleportFormat()), button -> {
            draft.setTeleportFormat(nextValue(draft.getTeleportFormat(), TELEPORT_FORMATS));
            button.setMessage(Text.literal(draft.getTeleportFormat()));
        }));
    }

    // 编辑器先独立应用，返回设置时再保留未确认的字号、字体文件及其他公共参数。
    void mergeTitle(areahint.titleeditor.TitleDraft title) {
        title.mergeInto(draft, fontDraft);
    }

    private TitleFont fontPreview() {
        return ClientConfig.titleFonts().resolve(draft.getTitleFontId(), fontDraft.preview());
    }

    private Text fontButtonText() {
        if (draft.isCustomTitleFont()) return Text.literal(t("screen.areahint.config.value.custom"));
        return Text.literal(t(fontPreview() == null ? "screen.areahint.config.font.drop" : "screen.areahint.config.font.reset"));
    }

    private void changeFont() {
        if (draft.isCustomTitleFont()) {
            TitleEditorScreen editor = TitleEditorScreen.fonts(this, draft);
            this.client.setScreen(editor);
            return;
        }
        if (fontPreview() != null) {
            // 重置工程字体只切回原版，保留共享素材和旧的 title-font.ttf。
            if (draft.getTitleFontId().isEmpty()) fontDraft.reset();
            else draft.setTitleFontId("minecraft");
            fontStatus = null;
            fontButton.setMessage(fontButtonText());
            return;
        }
        // 全屏时也能点击按钮选择文件，和直接拖入共用验证、预览流程。
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*.ttf"));
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(
                    t("screen.areahint.config.font"), "", filters, "TrueType", false);
            if (path != null) importFont(List.of(Path.of(path)));
        } catch (RuntimeException | LinkageError unavailable) {
            showFontStatus("screen.areahint.config.font.drop");
        }
    }

    @Override
    //? if >=1.21.4 {
    /*public void onFilesDropped(List<Path> paths) {*/
    //?} else {
    public void filesDragged(List<Path> paths) {
    //?}
        importFont(paths);
    }

    private void importFont(List<Path> paths) {
        if (fontDraft.drop(paths)) {
            draft.setTitleFontId("");
            draft.useLegacyTitleFont(true);
            fontButton.setMessage(fontButtonText());
            showFontStatus("screen.areahint.config.font.ready");
        } else {
            showFontStatus("screen.areahint.config.font.invalid");
        }
    }

    private void showFontStatus(String key) {
        fontStatus = key;
        fontStatusUntil = System.currentTimeMillis() + 4000;
    }

    private void drawFontPreview(DrawContext context, int x, int y, int left) {
        // 像素箭头与托盘由界面绘制，不依赖字体是否包含图标字符。
        int color = fontPreview() == null ? 0xffdbedff : 0xffa0ffb3;
        context.fill(x + 10, y + 4, x + 12, y + 11, color);
        for (int i = 0; i < 4; i++) {
            context.fill(x + 7 + i, y + 8 + i, x + 15 - i, y + 9 + i, color);
        }
        context.fill(x + 5, y + 12, x + 7, y + 16, color);
        context.fill(x + 15, y + 12, x + 17, y + 16, color);
        context.fill(x + 7, y + 14, x + 15, y + 16, color);
        int space = x - left - this.textRenderer.getWidth(t("screen.areahint.config.font")) - 14;
        TitleRenderHelper.preview(context, this.textRenderer, fontPreview(),
                t("screen.areahint.config.font.sample"), x - 8, y + 10, space);
    }

    private void addFooterButtons() {
        int y = this.height - 26;
        int totalWidth = BOTTOM_BUTTON_WIDTH * 3 + 8;
        int x = (this.width - totalWidth) / 2;
        this.addDrawableChild(ButtonWidget.builder(Text.literal(t("screen.areahint.config.reset")), button -> {
            this.draft = new ConfigData();
            this.fontDraft.reset();
            this.fontStatus = null;
            this.frequencyUsesCustomInput = false;
            this.rebuildList();
        }).dimensions(x, y, BOTTOM_BUTTON_WIDTH, BUTTON_HEIGHT).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal(t("screen.areahint.config.cancel")), button -> this.close()).dimensions(x + BOTTOM_BUTTON_WIDTH + 4, y, BOTTOM_BUTTON_WIDTH, BUTTON_HEIGHT).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal(t("screen.areahint.config.done")), button -> {
            try {
                if (draft.getTitleFontId().isEmpty()) fontDraft.save(ClientConfig.copy(), draft);
            } catch (IOException | SecurityException error) {
                showFontStatus("screen.areahint.config.font.save_failed");
                return;
            }
            applyDraft();
            this.close();
        }).dimensions(x + (BOTTOM_BUTTON_WIDTH + 4) * 2, y, BOTTOM_BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private void applyDraft() {
        boolean recordKeyChanged = ClientConfig.getRecordKey() != draft.getRecordKey();
        AreashintClient.applyClientConfig(draft, recordKeyChanged);
        this.draft = ClientConfig.copy();
        this.listeningForKey = false;
        this.clearAndInit();
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    //? if >=1.21.9 {
    /*public boolean keyPressed(net.minecraft.client.input.KeyInput inputEvent) {
        int keyCode = inputEvent.key(), scanCode = inputEvent.scancode(), modifiers = inputEvent.modifiers();*/
    //?} else {
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
    //?}
        if (listeningForKey) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_UNKNOWN && keyCode > 0) {
                draft.setRecordKey(keyCode);
            }
            listeningForKey = false;
            rebuildList();
            return true;
        }
        // 文本输入期间允许输入绑定字符，包括默认的 X 键。
        if (parent instanceof areahint.commandui.CommandUiScreen
                && areahint.keyhandler.UnifiedKeyHandler.matchesRecordKey(keyCode, scanCode)
                && (list == null || !list.hasFocusedTextField())) {
            areahint.keyhandler.UnifiedKeyHandler.suppressRecordKeyUntilRelease();
            if (this.client != null) {
                this.client.setScreen(null);
            }
            return true;
        }
        //? if >=1.21.9 {
        /*if (list != null && list.keyPressed(inputEvent)) {*/
        //?} else {
        if (list != null && list.keyPressed(keyCode, scanCode, modifiers)) {
        //?}
            return true;
        }
        //? if >=1.21.9 {
        /*return super.keyPressed(inputEvent);*/
        //?} else {
        return super.keyPressed(keyCode, scanCode, modifiers);
        //?}
    }

    @Override
    //? if >=1.21.9 {
    /*public boolean charTyped(net.minecraft.client.input.CharInput inputEvent) {
        int chr = inputEvent.codepoint(), modifiers = inputEvent.modifiers();*/
    //?} else {
    public boolean charTyped(char chr, int modifiers) {
    //?}
        //? if >=1.21.9 {
        /*if (list != null && list.charTyped(inputEvent)) {*/
        //?} else {
        if (list != null && list.charTyped(chr, modifiers)) {
        //?}
            return true;
        }
        //? if >=1.21.9 {
        /*return super.charTyped(inputEvent);*/
        //?} else {
        return super.charTyped(chr, modifiers);
        //?}
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // 1.20.2 起原版渲染流程负责绘制背景。
        //? if <1.20.2 {
        /*this.renderBackground(context);*/
        //?}
        super.render(context, mouseX, mouseY, delta);
        boolean notice = fontStatus != null && System.currentTimeMillis() < fontStatusUntil;
        context.drawCenteredTextWithShadow(this.textRenderer, notice ? Text.literal(t(fontStatus)) : this.title,
                this.width / 2, 12, notice ? 0xFFFFDD77 : 0xFFFFFFFF);
    }

    private ButtonWidget cycleButton(Text message, ButtonWidget.PressAction action) {
        return ButtonWidget.builder(message, action).size(BUTTON_WIDTH, BUTTON_HEIGHT).build();
    }

    private ButtonWidget onOffButton(boolean value, ButtonWidget.PressAction action) {
        return cycleButton(onOffText(value), action);
    }

    private TextFieldWidget createFrequencyInput() {
        TextFieldWidget input = new TextFieldWidget(this.textRenderer, 0, 0, INPUT_WIDTH, BUTTON_HEIGHT, Text.empty());
        input.setMaxLength(5);
        input.setText(formatFrequency(draft.getFrequency()));
        input.setPlaceholder(Text.literal(t("screen.areahint.config.custom.placeholder")));
        input.setChangedListener(value -> applyFrequencyInput(input, value));
        return input;
    }

    private TextFieldWidget createSoundLevelInput() {
        TextFieldWidget input = new TextFieldWidget(this.textRenderer, 0, 0, INPUT_WIDTH, BUTTON_HEIGHT, Text.empty());
        input.setMaxLength(5);
        input.setText(ConfigData.formatSoundLevel(draft.getSoundLevel()));
        input.setPlaceholder(Text.literal(t("screen.areahint.config.custom.placeholder")));
        input.setChangedListener(value -> applySoundLevelInput(input, value));
        return input;
    }

    private TextFieldWidget createSizeInput(boolean subtitle) {
        TextFieldWidget input = new TextFieldWidget(this.textRenderer, 0, 0, INPUT_WIDTH, BUTTON_HEIGHT, Text.empty());
        input.setMaxLength(5);
        input.setText(subtitle ? getSubtitleSizeInputText() : getTitleSizeInputText());
        input.setPlaceholder(Text.literal(t("screen.areahint.config.custom.placeholder")));
        input.setChangedListener(value -> applySizeInput(input, value, subtitle));
        return input;
    }

    private void applyFrequencyInput(TextFieldWidget input, String value) {
        if (syncingTextField) {
            return;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        try {
            double parsedFrequency = Double.parseDouble(trimmed);
            if (!Double.isFinite(parsedFrequency)) {
                return;
            }
            double frequency = Math.max(FREQUENCY_MIN, Math.min(FREQUENCY_MAX, parsedFrequency));
            draft.setFrequency(frequency);
            frequencyUsesCustomInput = true;
            if (frequencySlider != null) {
                frequencySlider.setFrequency(frequency);
            }
            String formattedFrequency = formatFrequency(frequency);
            if (!trimmed.endsWith(".") && !formattedFrequency.equals(trimmed)) {
                setTextFieldSilently(input, formattedFrequency);
            }
        } catch (NumberFormatException ignored) {
            // 允许用户临时输入小数点等未完成内容，等内容成为合法数字后再同步草稿。
        }
    }

    private void applySoundLevelInput(TextFieldWidget input, String value) {
        if (syncingTextField) {
            return;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        try {
            double parsedSoundLevel = Double.parseDouble(trimmed);
            if (!Double.isFinite(parsedSoundLevel)
                    || parsedSoundLevel < ConfigData.SOUND_LEVEL_MIN
                    || parsedSoundLevel > ConfigData.SOUND_LEVEL_MAX) {
                // 非有限值和越界值仅保留在输入框供继续修改，不能钳制后写入配置草稿。
                return;
            }
            // 输入先按滑条的 0.01 精度规范化，确保草稿、滑条与文本显示始终对应同一个值。
            float soundLevel = ConfigData.normalizeSoundLevel(parsedSoundLevel);
            draft.setSoundLevel(soundLevel);
            if (soundLevelSlider != null) {
                soundLevelSlider.setSoundLevel(soundLevel);
            }
            String formattedSoundLevel = ConfigData.formatSoundLevel(soundLevel);
            // 普通十进制输入态暂时保留，其余合法写法立即同步为统一的 0.01 精度文本。
            if (!isPlainSoundLevelInput(value)) {
                setTextFieldSilently(input, formattedSoundLevel);
            }
        } catch (NumberFormatException ignored) {
            // 允许用户临时输入小数点等未完成内容，等内容成为合法数字后再同步草稿。
        }
    }

    private void applySizeInput(TextFieldWidget input, String value, boolean subtitle) {
        if (syncingTextField) {
            return;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        try {
            float scale = Float.parseFloat(trimmed);
            if (!Float.isFinite(scale) || scale < ConfigData.CUSTOM_SIZE_MIN || scale > ConfigData.CUSTOM_SIZE_MAX) {
                return;
            }
            String customSize = ConfigData.formatCustomSize(scale);
            if (subtitle) {
                draft.setSubtitleSize(customSize);
                if (subtitleSizeButton != null) {
                    subtitleSizeButton.setMessage(customText());
                }
            } else {
                draft.setTitleSize(customSize);
                if (titleSizeButton != null) {
                    titleSizeButton.setMessage(customText());
                }
                if ("auto".equals(draft.getSubtitleSize()) && subtitleSizeInput != null) {
                    setTextFieldSilently(subtitleSizeInput, getSubtitleSizeInputText());
                }
            }
        } catch (NumberFormatException ignored) {
            // 允许用户临时输入小数点等未完成内容，等内容成为合法数字后再同步草稿。
        }
    }

    private String getTitleSizeInputText() {
        return getSizeInputText(draft.getTitleSize());
    }

    private String getSubtitleSizeInputText() {
        if ("auto".equals(draft.getSubtitleSize())) {
            return ConfigData.formatCustomSize(getAutoSubtitleScale()).substring("custom:".length());
        }
        return getSizeInputText(draft.getSubtitleSize());
    }

    private String getSizeInputText(String size) {
        Float scale = ConfigData.getCustomSizeScale(size);
        if (scale != null) {
            return ConfigData.formatCustomSize(scale).substring("custom:".length());
        }

        Float presetScale = ConfigData.getPresetSizeScale(size);
        if (presetScale == null) {
            return "";
        }
        return ConfigData.formatCustomSize(presetScale).substring("custom:".length());
    }

    private float getAutoSubtitleScale() {
        return Math.max(ConfigData.CUSTOM_SIZE_MIN, ConfigData.getSizeScale(draft.getTitleSize()) * 0.8f);
    }

    private void setTextFieldSilently(TextFieldWidget input, String value) {
        syncingTextField = true;
        input.setText(value);
        syncingTextField = false;
    }

    private String formatFrequency(double frequency) {
        return ConfigData.formatFrequency(frequency);
    }

    private Text onOffText(boolean value) {
        return Text.literal(value ? t("screen.areahint.config.value.on") : t("screen.areahint.config.value.off"));
    }

    private Text renderText(String value) {
        if ("Vulkan".equals(value) && !VulkanModCompat.isLoaded()) {
            return Text.literal(value + " (" + t("screen.areahint.config.vulkan_unavailable") + ")");
        }
        return Text.literal(value);
    }

    private Text styleText(String value) {
        return Text.literal(t("screen.areahint.config.value.style." + value));
    }

    private Text sizeText(String value) {
        Float customScale = ConfigData.getCustomSizeScale(value);
        if (customScale != null) {
            return customText();
        }
        return Text.literal(t("screen.areahint.config.value.size." + value));
    }

    private Text subtitleSizeText(String value) {
        Float customScale = ConfigData.getCustomSizeScale(value);
        if (customScale != null) {
            return customText();
        }
        if (!"auto".equals(value)) {
            return sizeText(value);
        }
        return Text.literal(t("screen.areahint.config.value.subtitle_size." + value));
    }

    private Text customText() {
        return Text.literal(t("screen.areahint.config.value.custom"));
    }

    private Text languageText(String language) {
        return Text.literal(I18nManager.getLanguageDisplayName(language) + " (" + language + ")");
    }

    private Text recordKeyText() {
        return InputUtil.Type.KEYSYM.createFromCode(draft.getRecordKey()).getLocalizedText();
    }

    private Text soundEventText() {
        if (draft.customTitleSound()) return Text.literal(t("screen.areahint.config.value.custom"));
        areahint.soundevent.SoundEventSelection selection = areahint.soundevent.SoundEventCatalog.fromConfig(
                draft.getSoundEvent(), draft.getSoundPitch());
        return Text.literal(areahint.soundevent.SoundEventManager.getDisplayText(selection));
    }

    private String nextRenderMode(String current) {
        String next = current;
        do {
            next = nextValue(next, RENDER_MODES);
        } while ("Vulkan".equals(next) && !VulkanModCompat.isLoaded());
        return next;
    }

    private String nextValue(String current, String[] values) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                return values[(i + 1) % values.length];
            }
        }
        return values[0];
    }

    private List<String> getLanguages() {
        List<String> languages = new ArrayList<>(I18nManager.getAvailableLanguages());
        Collections.sort(languages);
        if (languages.isEmpty()) {
            languages.add(draft.getLanguage());
        }
        return languages;
    }

    private static String t(String key) {
        return I18nManager.translate(key);
    }

    private class FrequencySlider extends SliderWidget {
        FrequencySlider(int x, int y, int width, int height) {
            super(x, y, width, height, Text.empty(), AreasHintConfigScreen.this.toSliderValue(draft.getFrequency()));
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            String valueText = String.valueOf(getFrequencyValue());
            if (frequencyUsesCustomInput) {
                valueText = t("screen.areahint.config.value.custom");
            }
            this.setMessage(Text.literal(valueText));
        }

        @Override
        protected void applyValue() {
            frequencyUsesCustomInput = false;
            draft.setFrequency(getFrequencyValue());
            if (frequencyInput != null) {
                setTextFieldSilently(frequencyInput, formatFrequency(draft.getFrequency()));
            }
            updateMessage();
        }

        private int getFrequencyValue() {
            return FREQUENCY_MIN + (int) Math.round(this.value * (FREQUENCY_MAX - FREQUENCY_MIN));
        }

        private void setFrequency(double frequency) {
            this.value = AreasHintConfigScreen.this.toSliderValue(frequency);
            updateMessage();
        }

    }

    private double toSliderValue(double frequency) {
        double clamped = Math.max(FREQUENCY_MIN, Math.min(FREQUENCY_MAX, frequency));
        return (clamped - FREQUENCY_MIN) / (double) (FREQUENCY_MAX - FREQUENCY_MIN);
    }

    private static boolean isPlainSoundLevelInput(String value) {
        return PLAIN_SOUND_LEVEL_PATTERN.matcher(value).matches();
    }

    private double toSoundLevelSliderValue(float soundLevel) {
        float clamped = ConfigData.clampSoundLevel(soundLevel);
        return (clamped - ConfigData.SOUND_LEVEL_MIN)
                / (double) (ConfigData.SOUND_LEVEL_MAX - ConfigData.SOUND_LEVEL_MIN);
    }

    private class SoundLevelSlider extends SliderWidget {
        SoundLevelSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Text.empty(),
                    AreasHintConfigScreen.this.toSoundLevelSliderValue(draft.getSoundLevel()));
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Text.literal(ConfigData.formatSoundLevel(getSoundLevelValue())));
        }

        @Override
        protected void applyValue() {
            float soundLevel = getSoundLevelValue();
            this.value = AreasHintConfigScreen.this.toSoundLevelSliderValue(soundLevel);
            // 拖动仅同步配置草稿和输入框，试听与持久化仍由原有交互和完成按钮负责。
            draft.setSoundLevel(soundLevel);
            if (soundLevelInput != null) {
                setTextFieldSilently(soundLevelInput, ConfigData.formatSoundLevel(soundLevel));
            }
            updateMessage();
        }

        private float getSoundLevelValue() {
            double soundLevel = ConfigData.SOUND_LEVEL_MIN
                    + this.value * (ConfigData.SOUND_LEVEL_MAX - ConfigData.SOUND_LEVEL_MIN);
            return ConfigData.normalizeSoundLevel(soundLevel);
        }

        private void setSoundLevel(float soundLevel) {
            this.value = AreasHintConfigScreen.this.toSoundLevelSliderValue(
                    ConfigData.normalizeSoundLevel(soundLevel));
            updateMessage();
        }
    }

    private class ConfigListWidget extends CompatEntryListWidget<ConfigListWidget.Entry> {
        private ClickableWidget focusedConfigWidget;
        private TextFieldWidget focusedTextField;

        ConfigListWidget(MinecraftClient client, int width, int height, int top, int bottom) {
            super(client, width, bottom - top, top, 24);
            // 1.20.5 起列表控件不再自绘背景、setRenderBackground 被移除，故只在 1.20.4 及以前调用
            //? if <=1.20.4 {
            this.setRenderBackground(false);
            //?}
        }

        void addGroup(String key) {
            this.addEntry(new GroupEntry(key));
        }

        void addButton(String key, ClickableWidget widget) {
            this.addEntry(new ButtonEntry(key, List.of(widget)));
        }

        void addButton(String key, List<ClickableWidget> widgets) {
            this.addEntry(new ButtonEntry(key, widgets));
        }

        void clearConfigEntries() {
            setFocusedTextField(null);
            this.setFocused(null);
            this.focusedConfigWidget = null;
            super.clearEntries();
        }

        @Override
        public int getRowWidth() {
            return Math.min(420, AreasHintConfigScreen.this.width - 40);
        }

        @Override
        // 1.20.5 起 getScrollbarPositionX 改名为 getScrollbarX，方法体共用
        //? if <=1.20.4 {
        protected int getScrollbarPositionX() {
        //?} else {
        /*protected int getScrollbarX() {*/
        //?}
            // 原版列表会按默认宽度计算滚动条位置，宽屏下会压到右侧配置按钮中间。
            return Math.min(this.width - 6, this.getRowRight() + LIST_SCROLLBAR_GAP);
        }

        @Override
        //? if >=1.21.9 {
        /*public boolean mouseClicked(net.minecraft.client.gui.Click clickEvent, boolean doubled) {
            double mouseX = clickEvent.x(), mouseY = clickEvent.y(); int button = clickEvent.button();*/
        //?} else {
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
        //?}
            // 列表裁剪后的行可能仍有鼠标命中区域，底部按钮应收到列表之外的点击。
            //? if >=1.20.3 {
            int viewportBottom = this.getBottom();
            //?} else {
            /*int viewportBottom = this.bottom;*/
            //?}
            if (!this.isMouseOver(mouseX, mouseY) || mouseY >= viewportBottom) {
                setFocusedTextField(null);
                return false;
            }
            // 只命中当前可见行，避免滚动后屏幕外的旧控件占用相同坐标。
            var row = this.getEntryAtPosition(mouseX, mouseY);
            ClickableWidget widget = findConfigWidgetAt(row, mouseX, mouseY);
            //? if >=1.21.9 {
            /*if (widget != null && widget.mouseClicked(clickEvent, doubled)) {*/
            //?} else {
            if (widget != null && widget.mouseClicked(mouseX, mouseY, button)) {
            //?}
                // 原版列表的行命中只知道“点中了某一行”，这里再明确把点击交给行内按钮或滑块。
                this.focusedConfigWidget = widget;
                this.setFocused(row);
                row.setFocused(widget);
                setFocusedTextField(widget instanceof TextFieldWidget ? (TextFieldWidget) widget : null);
                return true;
            }

            setFocusedTextField(null);
            //? if >=1.21.9 {
            /*return super.mouseClicked(clickEvent, doubled);*/
            //?} else {
            return super.mouseClicked(mouseX, mouseY, button);
            //?}
        }

        @Override
        //? if >=1.21.9 {
        /*public boolean mouseReleased(net.minecraft.client.gui.Click clickEvent) {
            double mouseX = clickEvent.x(), mouseY = clickEvent.y(); int button = clickEvent.button();*/
        //?} else {
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
        //?}
            if (this.focusedConfigWidget != null) {
                ClickableWidget widget = this.focusedConfigWidget;
                this.focusedConfigWidget = null;
                //? if >=1.21.9 {
                /*if (widget.mouseReleased(clickEvent)) {*/
                //?} else {
                if (widget.mouseReleased(mouseX, mouseY, button)) {
                //?}
                    return true;
                }
            }

            //? if >=1.21.9 {
            /*return super.mouseReleased(clickEvent);*/
            //?} else {
            return super.mouseReleased(mouseX, mouseY, button);
            //?}
        }

        @Override
        //? if >=1.21.9 {
        /*public boolean mouseDragged(net.minecraft.client.gui.Click clickEvent, double deltaX, double deltaY) {
            double mouseX = clickEvent.x(), mouseY = clickEvent.y(); int button = clickEvent.button();*/
        //?} else {
        public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        //?}
            if (this.focusedConfigWidget != null
                    //? if >=1.21.9 {
                    /*&& this.focusedConfigWidget.mouseDragged(clickEvent, deltaX, deltaY)) {*/
                    //?} else {
                    && this.focusedConfigWidget.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)) {
                    //?}
                return true;
            }

            //? if >=1.21.9 {
            /*return super.mouseDragged(clickEvent, deltaX, deltaY);*/
            //?} else {
            return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
            //?}
        }

        @Override
        //? if >=1.21.9 {
        /*public boolean keyPressed(net.minecraft.client.input.KeyInput inputEvent) {
            int keyCode = inputEvent.key(), scanCode = inputEvent.scancode(), modifiers = inputEvent.modifiers();*/
        //?} else {
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        //?}
            //? if >=1.21.9 {
            /*if (this.focusedTextField != null && this.focusedTextField.keyPressed(inputEvent)) {*/
            //?} else {
            if (this.focusedTextField != null && this.focusedTextField.keyPressed(keyCode, scanCode, modifiers)) {
            //?}
                return true;
            }
            //? if >=1.21.9 {
            /*return super.keyPressed(inputEvent);*/
            //?} else {
            return super.keyPressed(keyCode, scanCode, modifiers);
            //?}
        }

        @Override
        //? if >=1.21.9 {
        /*public boolean charTyped(net.minecraft.client.input.CharInput inputEvent) {
            int chr = inputEvent.codepoint(), modifiers = inputEvent.modifiers();*/
        //?} else {
        public boolean charTyped(char chr, int modifiers) {
        //?}
            //? if >=1.21.9 {
            /*if (this.focusedTextField != null && this.focusedTextField.charTyped(inputEvent)) {*/
            //?} else {
            if (this.focusedTextField != null && this.focusedTextField.charTyped(chr, modifiers)) {
            //?}
                return true;
            }
            //? if >=1.21.9 {
            /*return super.charTyped(inputEvent);*/
            //?} else {
            return super.charTyped(chr, modifiers);
            //?}
        }

        private ClickableWidget findConfigWidgetAt(Entry entry, double mouseX, double mouseY) {
            if (entry == null) return null;
            for (ClickableWidget widget : entry.getConfigWidgets()) {
                if (widget.isMouseOver(mouseX, mouseY)) {
                    return widget;
                }
            }

            return null;
        }

        private boolean hasFocusedTextField() {
            var row = getFocused();
            return AreasHintConfigScreen.this.getFocused() == this
                    && row != null && row.getFocused() instanceof TextFieldWidget field && field.isFocused();
        }

        private void setFocusedTextField(TextFieldWidget textField) {
            // 父界面在点击后聚焦列表，列表保留行内焦点以继续接收输入。
            if (this.focusedTextField != null && this.focusedTextField != textField) {
                this.focusedTextField.setFocused(false);
            }
            this.focusedTextField = textField;
            if (this.focusedTextField != null) {
                this.focusedTextField.setFocused(true);
            }
        }

        abstract class Entry extends ElementListWidget.Entry<Entry> {
            List<ClickableWidget> getConfigWidgets() {
                return List.of();
            }
        }

        private class GroupEntry extends Entry {
            private final String key;

            private GroupEntry(String key) {
                this.key = key;
            }

            @Override
            //? if >=1.21.9 {
            /*public void render(DrawContext context, int mouseX, int mouseY, boolean hovered, float tickDelta) {
                int x = getContentX(), y = getContentY(), entryWidth = getWidth(), entryHeight = getContentHeight();*/
            //?} else {
            public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight, int mouseX, int mouseY, boolean hovered, float tickDelta) {
            //?}
                context.drawTextWithShadow(AreasHintConfigScreen.this.textRenderer, Text.literal(t(key)), x + 4, y + 7, 0xFFFFFF55);
            }

            @Override
            public List<? extends net.minecraft.client.gui.Element> children() {
                return List.of();
            }

            @Override
            public List<? extends net.minecraft.client.gui.Selectable> selectableChildren() {
                return List.of();
            }
        }

        private class ButtonEntry extends Entry {
            private final String key;
            private final List<ClickableWidget> widgets;

            private ButtonEntry(String key, List<ClickableWidget> widgets) {
                this.key = key;
                this.widgets = widgets;
            }

            @Override
            //? if >=1.21.9 {
            /*public void render(DrawContext context, int mouseX, int mouseY, boolean hovered, float tickDelta) {
                int x = getContentX(), y = getContentY(), entryWidth = getWidth(), entryHeight = getContentHeight();*/
            //?} else {
            public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight, int mouseX, int mouseY, boolean hovered, float tickDelta) {
            //?}
                context.drawTextWithShadow(AreasHintConfigScreen.this.textRenderer, Text.literal(t(key)), x + 4, y + 6, 0xFFFFFFFF);
                int widgetX = x + entryWidth - 4;
                for (int i = this.widgets.size() - 1; i >= 0; i--) {
                    ClickableWidget widget = this.widgets.get(i);
                    widgetX -= widget.getWidth();
                    widget.setPosition(widgetX, y + 2);
                    widget.render(context, mouseX, mouseY, tickDelta);
                    if (widget == fontButton) drawFontPreview(context, widgetX, y + 2, x + 4);
                    widgetX -= INPUT_GAP;
                }
            }

            @Override
            public List<? extends net.minecraft.client.gui.Element> children() {
                return this.widgets;
            }

            @Override
            public List<? extends net.minecraft.client.gui.Selectable> selectableChildren() {
                return this.widgets;
            }

            @Override
            List<ClickableWidget> getConfigWidgets() {
                return this.widgets;
            }
        }
    }
}
