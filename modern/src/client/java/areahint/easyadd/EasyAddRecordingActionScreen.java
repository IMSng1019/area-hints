package areahint.easyadd;

import areahint.commandui.CommandUiScreen;
import areahint.i18n.I18nManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * EasyAdd录点阶段的长按操作面板，避免玩家手动输入完成或取消指令。
 */
public class EasyAddRecordingActionScreen extends CommandUiScreen {
    private boolean handled;

    public EasyAddRecordingActionScreen(Screen parent) {
        super(EasyAddManager.getInstance().titleKey("record.panel"), parent);
    }

    @Override
    protected void init() {
        int buttonWidth = Math.min(106, (this.width - 26) / 3);
        int totalWidth = buttonWidth * 3 + 16;
        int x = (this.width - totalWidth) / 2;
        int y = Math.min(this.height - FOOTER_Y_OFFSET, this.height / 2 + 22);

        Button finishButton = Button.builder(Component.literal(t("commandui.button.finish")), button -> {
            this.handled = true;
            EasyAddManager.getInstance().finishPointRecording();
        }).bounds(x, y, buttonWidth, BUTTON_HEIGHT).build();
        finishButton.active = EasyAddManager.getInstance().getRecordedPoints().size() >= 3;
        this.addRenderableWidget(finishButton);

        Button undoButton = Button.builder(Component.literal(t("easyadd.record.undo")), button -> {
            EasyAddManager manager = EasyAddManager.getInstance();
            manager.undoLastPoint();
            int remaining = manager.getRecordedPoints().size();
            finishButton.active = remaining >= 3;
            button.active = remaining > 0;
        }).bounds(x + buttonWidth + 8, y, buttonWidth, BUTTON_HEIGHT).build();
        undoButton.active = !EasyAddManager.getInstance().getRecordedPoints().isEmpty();
        this.addRenderableWidget(undoButton);

        this.addRenderableWidget(Button.builder(Component.literal(t("commandui.button.cancel")), button -> {
            this.handled = true;
            EasyAddManager.getInstance().cancelEasyAdd();
            if (this.minecraft != null) {
                areahint.util.ClientScreenCompat.setScreen(this.minecraft, null);
            }
        }).bounds(x + 2 * (buttonWidth + 8), y, buttonWidth, BUTTON_HEIGHT).build());
    }

    @Override
    protected void onDiscard() {
        if (!this.handled
                && EasyAddManager.getInstance().getCurrentState() == EasyAddManager.EasyAddState.RECORDING_POINTS) {
            EasyAddVisualController.showRecordingHud();
        }
    }

    @Override
    public void onClose() {
        onDiscard();
        if (this.minecraft != null) {
            areahint.util.ClientScreenCompat.setScreen(this.minecraft, null);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        int contentWidth = Math.min(300, this.width - 40);
        int x = (this.width - contentWidth) / 2;
        int y = Math.max(34, this.height / 2 - 28);
        EasyAddManager manager = EasyAddManager.getInstance();
        int count = manager.getRecordedPoints().size();
        drawTrimmed(context, Component.literal(t("commandui.easyadd.record.panel.prompt")),
            x, y, contentWidth, 0xFFFFFF);
        drawTrimmed(context, Component.literal(I18nManager.translate("commandui.easyadd.record.count", count)),
            x, y + 14, contentWidth, BRIGHT_YELLOW);
        String error = manager.getRecordingErrorKey();
        String status = error != null ? error : (count >= 3 ? "commandui.easyadd.record.panel.ready" : "commandui.easyadd.record.panel.need_more");
        drawTrimmed(context, Component.literal(t(status)), x, y + 28, contentWidth,
            error == null && count >= 3 ? BRIGHT_GREEN : 0xFFAA55);
    }
}
