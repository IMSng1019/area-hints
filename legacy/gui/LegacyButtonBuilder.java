package areahint.gui.legacy;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** 1.19.2 及之前在构造器中设置按钮的位置、大小和悬浮提示。 */
public final class LegacyButtonBuilder {
    private final Text message;
    private final ButtonWidget.PressAction action;
    private int x;
    private int y;
    private int width = 150;
    private int height = 20;
    private Text tooltip;

    private LegacyButtonBuilder(Text message, ButtonWidget.PressAction action) {
        this.message = message;
        this.action = action;
    }

    public static LegacyButtonBuilder builder(Text message, ButtonWidget.PressAction action) {
        return new LegacyButtonBuilder(message, action);
    }

    public LegacyButtonBuilder dimensions(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        return size(width, height);
    }

    public LegacyButtonBuilder size(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    public LegacyButtonBuilder tooltip(Text text) {
        this.tooltip = text;
        return this;
    }

    public ButtonWidget build() {
        if (tooltip == null) return new ButtonWidget(x, y, width, height, message, action);
        return new ButtonWidget(x, y, width, height, message, action, (button, matrices, mouseX, mouseY) -> {
            var screen = MinecraftClient.getInstance().currentScreen;
            if (screen != null) screen.renderTooltip(matrices, tooltip, mouseX, mouseY);
        });
    }
}
