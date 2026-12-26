package areahint.gui;

import areahint.AreashintClient;
import areahint.AreashintClient.TitlePreview;
import areahint.config.ClientConfig;
import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.i18n.I18nManager;
import areahint.render.TitlePreviewRenderer;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleTiming;
import areahint.util.GuiInputCompat;
import areahint.util.GuiMatrixCompat;
import areahint.util.ClientScreenCompat;
import areahint.util.PlatformInputCompat;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.font.TextFieldHelper;

/** 只在打开时获取当前域名和生效配置，调整预览不会改动外层设置草稿。 */
public final class TitleEditorScreen extends Screen {
    private final Screen parent;
    private final ConfigData settings;
    private final TitleEditorPanel panel;
    private final TitlePreview live = AreashintClient.previewTitle();
    private final boolean cpu = "CPU".equals(ClientConfig.getHintRender());

    TitleEditorScreen(Screen parent, ConfigData settings) {
        super(Component.literal(I18nManager.translate("areahint.title_editor.title")));
        this.parent = parent;
        this.settings = settings;
        TitleFont titleFont = ClientConfig.titleFont();
        panel = new TitleEditorPanel(ClientConfig.copy(), titleFont == null ? "Minecraft" : titleFont.name(),
                live != null, I18nManager::translate);
        panel.clipboard(TextFieldHelper.createClipboardGetter(net.minecraft.client.Minecraft.getInstance()),
                TextFieldHelper.createClipboardSetter(net.minecraft.client.Minecraft.getInstance()));
        panel.fonts(ClientConfig.titleFonts().names());
        if (live != null) panel.liveContext(live.context());
    }

    private boolean attached, projectsReady;

    @Override
    protected void init() {
        if (attached) return;
        var session = areahint.soundevent.TitleAudioClient.attach(panel);
        attached = true;
        // 从粘贴路径页返回时只重建声音会话，保留工程名、草稿与未保存确认状态。
        if (!projectsReady) {
            panel.projects(AreashintClient.getConfigDir(), () -> panel.fonts(ClientConfig.titleFonts().names()));
            projectsReady = true;
        }
        //? if >=26.3 {
        /*// 26.3 移除了 TinyFD，返回原面板时重新关联声音会话，保留选择与剪辑历史。
        session.chooser(() -> {
            var field = new areahint.commandui.WizardTextInputScreen.FieldSpec(
                    "areahint.title_editor.asset_path", null, "", 4096);
            var input = new areahint.commandui.WizardTextInputScreen(this, "areahint.title_editor.import_audio",
                    java.util.List.of(field), null, null, null, values -> {
                        ClientScreenCompat.setScreen(minecraft, this);
                        try {
                            String path = values.get(0).trim();
                            if (path.startsWith("\"") && path.endsWith("\"") && path.length() >= 2)
                                path = path.substring(1, path.length() - 1);
                            panel.importFiles(java.util.List.of(java.nio.file.Path.of(path)));
                        } catch (java.nio.file.InvalidPathException invalid) {
                            panel.importFailed();
                        }
                    }, null);
            input.setReturnToParentOnCancel(true);
            ClientScreenCompat.setScreen(minecraft, input);
            return null;
        });
        *///?}
    }

    public static TitleEditorScreen audio(Screen parent, ConfigData settings) {
        TitleEditorScreen screen = new TitleEditorScreen(parent, settings);
        screen.panel.openAudio();
        return screen;
    }

    @Override
    public void removed() {
        attached = false;
        panel.closeAudio();
        TitlePreviewRenderer.releaseTextures(true);
        super.removed();
    }

    @Override
    public void onFilesDrop(java.util.List<java.nio.file.Path> paths) {
        panel.importFiles(paths);
    }

    public static TitleEditorScreen fonts(Screen parent, ConfigData settings) {
        TitleEditorScreen screen = new TitleEditorScreen(parent, settings);
        screen.panel.openFonts();
        return screen;
    }

    public static TitleEditorScreen layers(Screen parent, ConfigData settings) {
        TitleEditorScreen screen = new TitleEditorScreen(parent, settings);
        screen.panel.openLayers();
        return screen;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return panel.scroll((int) x, (int) y, vertical == 0 ? horizontal : vertical,
                GuiInputCompat.isControlPressed(), vertical == 0 || GuiInputCompat.isShiftPressed());
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }

    @Override
    public void onClose() {
        ClientConfig.titleFonts().releaseLayers();
        ClientScreenCompat.setScreen(minecraft, parent);
    }

    // 26.x 单独提交屏幕背景。实时模式保留原场景，其他页面继续使用宿主背景。
    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (!panel.showsGameScene()) super.extractBackground(context, mouseX, mouseY, delta);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        panel.sceneSource(minecraft.level != null, null);
        super.extractRenderState(context, mouseX, mouseY, delta);
        panel.draw(new TitleEditorPanel.Canvas() {
            @Override public void box(int l, int t, int r, int b, int color) {
                context.fill(l, t, r, b, color);
            }

            @Override public void text(String s, int x, int y, int color) {
                context.text(font, Component.literal(s), x, y, color);
            }

            @Override public int width(String s) { return font.width(s); }

            @Override
            public void preview(int x, int y, int w, int h, String titleSize, String subtitleSize,
                                TitleTiming.Frame frame, long elapsedMs) {
                context.enableScissor(x, y, x + w, y + h);
                GuiMatrixCompat.push(context);
                try {
                    GuiMatrixCompat.translate(context, x, y);
                    GuiMatrixCompat.scale(context, (float) w / width, (float) h / height);
                    if (panel.zoom() > 1) {
                        GuiMatrixCompat.scale(context, panel.zoom(), panel.zoom());
                        GuiMatrixCompat.translate(context, -panel.viewX(), -panel.viewY());
                    }
                    // 导入后仅预览草稿的字体，应用前 HUD 仍从当前配置取值。
                    TitleFont titleFont = ClientConfig.titleFonts().resolve(panel.draft().fontId(), ClientConfig.titleFonts().current());
                    if (live != null && panel.standardPreview()) {
                        var content = live.standard();
                        TitlePreviewRenderer.draw(context, width, height, content.text(), content.color(),
                                content.subtitle(), content.subtitleColor(), titleSize, subtitleSize, cpu,
                                frame, elapsedMs, titleFont);
                    } else {
                        TitlePreviewRenderer.drawSequence(context, width, height, panel.frames(elapsedMs),
                                titleSize, subtitleSize, cpu, titleFont, true, panel::bounds);
                    }
                } finally {
                    GuiMatrixCompat.pop(context);
                    context.disableScissor();
                }
            }
        }, width, height, mouseX, mouseY, now());
    }

    // SDL 的左、中、右键依次为 1、2、3，面板统一沿用 GLFW 的左 0、右 1、中 2。
    private static int button(int code) {
        if (code == InputConstants.MOUSE_BUTTON_LEFT) return 0;
        if (code == InputConstants.MOUSE_BUTTON_RIGHT) return 1;
        return code == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : -1;
    }

    private boolean press(double x, double y, int button) {
        TitleEditorPanel.Action action = panel.press((int) x, (int) y, button, now(),
                GuiInputCompat.isControlPressed(), GuiInputCompat.isShiftPressed(), GuiInputCompat.isAltPressed());
        if (action == TitleEditorPanel.Action.APPLY) {
            if (!ClientConfig.applyTitle(panel.draft())) {
                panel.failed();
                return true;
            }
            // 更新外层同名项，避免稍后点击“完成”把刚应用的工程改回旧值。
            if (parent instanceof AreasHintConfigScreen) ((AreasHintConfigScreen) parent).mergeTitle(panel.draft());
            else panel.mergeInto(settings);
        }
        if (action != TitleEditorPanel.Action.NONE) onClose();
        return true;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        return press(event.x(), event.y(), button(event.button()));
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        panel.drag((int) event.x(), (int) event.y(), button(event.button()), GuiInputCompat.isControlPressed(),
                GuiInputCompat.isShiftPressed(), GuiInputCompat.isAltPressed());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        panel.release(button(event.button()));
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int secondary = PlatformInputCompat.secondaryCode(event);
        boolean control = GuiInputCompat.hasControl(event.key(), secondary, event.modifiers());
        int key = PlatformInputCompat.toStoredCode(event.key());
        // SDL 区分物理位置和键盘布局，组合键优先用当前布局的逻辑字母。
        //? if >=26.3 {
        /*if (control && secondary >= 'a' && secondary <= 'z') key = Character.toUpperCase(secondary);*/
        //?}
        return panel.key(key, now(), control, GuiInputCompat.hasShift(event.modifiers()), GuiInputCompat.isAltPressed()) || super.keyPressed(event);
    }

    @Override public boolean charTyped(CharacterEvent event) {
        return panel.type(event.codepoint()) || super.charTyped(event);
    }
}
