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
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.client.util.SelectionManager;

/** 只在打开时获取当前域名和生效配置，调整预览不会改动外层设置草稿。 */
public final class TitleEditorScreen extends Screen {
    private final Screen parent;
    private final ConfigData settings;
    private final TitleEditorPanel panel;
    private final TitlePreview live = AreashintClient.previewTitle();
    private final boolean cpu = "CPU".equals(ClientConfig.getHintRender());

    TitleEditorScreen(Screen parent, ConfigData settings) {
        super(Text.literal(I18nManager.translate("areahint.title_editor.title")));
        this.parent = parent;
        this.settings = settings;
        TitleFont titleFont = ClientConfig.titleFont();
        panel = new TitleEditorPanel(ClientConfig.copy(), titleFont == null ? "Minecraft" : titleFont.name(),
                live != null, I18nManager::translate);
        panel.clipboard(SelectionManager.makeClipboardGetter(net.minecraft.client.MinecraftClient.getInstance()),
                SelectionManager.makeClipboardSetter(net.minecraft.client.MinecraftClient.getInstance()));
        panel.fonts(ClientConfig.titleFonts().names());
        areahint.soundevent.TitleAudioClient.attach(panel);
        panel.projects(AreashintClient.getConfigDir(), () -> panel.fonts(ClientConfig.titleFonts().names()));
        if (live != null) panel.liveContext(live.context());
    }

    public static TitleEditorScreen audio(Screen parent, ConfigData settings) {
        TitleEditorScreen screen = new TitleEditorScreen(parent, settings);
        screen.panel.openAudio();
        return screen;
    }

    @Override
    public void removed() {
        panel.closeAudio();
        TitlePreviewRenderer.releaseTextures(true);
        super.removed();
    }

    @Override
    //? if >=1.21.4 {
    /*public void onFilesDropped(java.util.List<java.nio.file.Path> paths) {*/
    //?} else {
    public void filesDragged(java.util.List<java.nio.file.Path> paths) {
    //?}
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

    //? if >=1.20.2 {
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return panel.scroll((int) x, (int) y, vertical == 0 ? horizontal : vertical,
                GuiInputCompat.isControlPressed(), vertical == 0 || GuiInputCompat.isShiftPressed());
    }
    //?} else {
    /*@Override public boolean mouseScrolled(double x, double y, double vertical) {
        return panel.scroll((int) x, (int) y, vertical, GuiInputCompat.isControlPressed(), GuiInputCompat.isShiftPressed());
    }*/
    //?}

    private static long now() { return System.nanoTime() / 1_000_000L; }

    @Override
    public void close() {
        ClientConfig.titleFonts().releaseLayers();
        client.setScreen(parent);
    }

    // 新版会在 render 前单独绘制背景，须在背景入口保留实时画面。
    //? if >=1.21.6 {
    /*@Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        if (!panel.showsGameScene()) super.renderBackground(context, mouseX, mouseY, delta);
    }*/
    //?}

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // 仅在即时绘制的 OpenGL 宿主读取一帧。延迟提交和 Vulkan 使用实时透视或本地截图。
        //? if >=1.21.6 {
        /*panel.sceneSource(client.world != null, null);*/
        //?} else {
        panel.sceneSource(client.world != null, areahint.render.VulkanModCompat.isLoaded() ? null : () -> {
            int w = client.getWindow().getFramebufferWidth(), h = client.getWindow().getFramebufferHeight();
            return areahint.titleeditor.TitleScene.read(w, h, data -> org.lwjgl.opengl.GL11.glReadPixels(
                    0, 0, w, h, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, data));
        });
        //?}
        if (!panel.showsGameScene()) super.render(context, mouseX, mouseY, delta);
        panel.draw(new TitleEditorPanel.Canvas() {
            @Override public void box(int l, int t, int r, int b, int color) {
                context.fill(l, t, r, b, color);
            }

            @Override public void text(String s, int x, int y, int color) {
                context.drawTextWithShadow(textRenderer, Text.literal(s), x, y, color);
            }

            @Override public int width(String s) { return textRenderer.getWidth(s); }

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
        if (action != TitleEditorPanel.Action.NONE) close();
        return true;
    }

    //? if >=1.21.9 {
    /*@Override public boolean mouseClicked(net.minecraft.client.gui.Click event, boolean doubled) {
        return press(event.x(), event.y(), event.button());
    }

    @Override public boolean mouseDragged(net.minecraft.client.gui.Click event, double dx, double dy) {
        panel.drag((int) event.x(), (int) event.y(), event.button(), GuiInputCompat.isControlPressed(),
                GuiInputCompat.isShiftPressed(), GuiInputCompat.isAltPressed());
        return true;
    }

    @Override public boolean mouseReleased(net.minecraft.client.gui.Click event) {
        panel.release(event.button());
        return true;
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput event) {
        return panel.key(event.key(), now(), GuiInputCompat.hasControl(event.key(), event.scancode(), event.modifiers()),
                GuiInputCompat.hasShift(event.modifiers()), GuiInputCompat.isAltPressed()) || super.keyPressed(event);
    }

    @Override public boolean charTyped(net.minecraft.client.input.CharInput event) {
        return panel.type(event.codepoint()) || super.charTyped(event);
    }*/
    //?} else {
    @Override public boolean mouseClicked(double x, double y, int button) {
        return press(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        panel.drag((int) x, (int) y, button, GuiInputCompat.isControlPressed(),
                GuiInputCompat.isShiftPressed(), GuiInputCompat.isAltPressed());
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        panel.release(button);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        return panel.key(key, now(), GuiInputCompat.hasControl(key, scan, modifiers),
                GuiInputCompat.hasShift(modifiers), GuiInputCompat.isAltPressed()) || super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char chr, int modifiers) {
        return panel.type(chr) || super.charTyped(chr, modifiers);
    }
    //?}
}
