package areahint.commandui;

import areahint.i18n.I18nManager;
import areahint.keyhandler.UnifiedKeyHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * 指令可视化界面基类，统一返回、关闭和绑定键关闭行为。
 */
public abstract class CommandUiScreen extends Screen {
    protected static final int BUTTON_HEIGHT = 20;
    protected static final int FOOTER_Y_OFFSET = 26;
    protected static final int BRIGHT_YELLOW = 0xFFFFFF00;
    protected static final int BRIGHT_GREEN = 0xFF00FF00;
    private static final int IN_GAME_BACKGROUND = 0x55000000;
    private static final int TOOLTIP_MAX_WIDTH = 260;
    protected final Screen parent;

    protected CommandUiScreen(String titleKey, Screen parent) {
        super(Text.literal(t(titleKey)));
        this.parent = parent;
    }

    public static boolean closeIfCommandUiOpen() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.currentScreen instanceof CommandUiScreen screen) {
            screen.closeToGameFromBoundKey();
            return true;
        }
        return false;
    }

    protected static String t(String key) {
        return I18nManager.translate(key);
    }

    protected void onDiscard() {
        // 子界面可在这里丢弃自己的临时流程状态。
    }

    protected boolean closesOnBoundKey() { return true; }

    protected void closeToGameFromBoundKey() {
        onDiscard();
        UnifiedKeyHandler.suppressRecordKeyUntilRelease();
        if (this.client != null) {
            this.client.setScreen(null);
        }
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    //? if >=1.21.9 {
    /*public boolean keyPressed(net.minecraft.client.input.KeyInput inputEvent) {
        int keyCode = inputEvent.key(), scanCode = inputEvent.scancode(), modifiers = inputEvent.modifiers();*/
    //?} else {
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
    //?}
        if (closesOnBoundKey() && UnifiedKeyHandler.matchesRecordKey(keyCode, scanCode)) {
            if (UnifiedKeyHandler.isRecordKeySuppressedUntilRelease()) {
                return true;
            }
            closeToGameFromBoundKey();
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
    /*public boolean keyReleased(net.minecraft.client.input.KeyInput inputEvent) {
        int keyCode = inputEvent.key(), scanCode = inputEvent.scancode(), modifiers = inputEvent.modifiers();*/
    //?} else {
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
    //?}
        if (UnifiedKeyHandler.releaseSuppressedRecordKeyIfMatches(keyCode, scanCode)) {
            return true;
        }
        //? if >=1.21.9 {
        /*return super.keyReleased(inputEvent);*/
        //?} else {
        return super.keyReleased(keyCode, scanCode, modifiers);
        //?}
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // 1.20.2 起原版渲染流程负责调用背景绘制方法。
        //? if <1.20.2 {
        /*this.renderBackground(context);*/
        //?}
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFFFF);
    }

    protected void drawTrimmed(DrawContext context, Text text, int x, int y, int maxWidth, int color) {
        String value = text.getString();
        String trimmed = this.textRenderer.trimToWidth(value, Math.max(0, maxWidth));
        // 向导历史调用传入 RGB，补全不透明 alpha；显式 ARGB 保留原透明度，兼容新版文字渲染。
        if ((color & 0xFF000000) == 0) color |= 0xFF000000;
        context.drawTextWithShadow(this.textRenderer, Text.literal(trimmed), x, y, color);
    }

    protected void drawWrappedTooltip(DrawContext context, Text text, int mouseX, int mouseY) {
        int maxWidth = Math.max(80, Math.min(TOOLTIP_MAX_WIDTH, this.width - 32));
        context.drawOrderedTooltip(this.textRenderer, this.textRenderer.wrapLines(text, maxWidth), mouseX, mouseY);
    }

    @Override
    //? if >=1.20.2 {
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    //?} else {
    /*public void renderBackground(DrawContext context) {*/
    //?}
        if (this.client != null && this.client.world != null) {
            // 降低图形面板遮罩的不透明度，保留游戏画面作为背景参照。
            context.fill(0, 0, this.width, this.height, IN_GAME_BACKGROUND);
            return;
        }
        //? if >=1.20.2 {
        super.renderBackground(context, mouseX, mouseY, delta);
        //?} else {
        /*super.renderBackground(context);*/
        //?}
    }
}
