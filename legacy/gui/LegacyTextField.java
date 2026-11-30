package areahint.gui.legacy;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

/** 旧版原生输入框能显示补全后缀，空值时借用该位置绘制占位提示。 */
public final class LegacyTextField extends TextFieldWidget {
    private String placeholder;

    public LegacyTextField(TextRenderer font, int x, int y, int w, int h, Text title) {
        super(font, x, y, w, h, title);
    }

    public void setPlaceholder(Text text) {
        placeholder = text.getString();
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        setSuggestion(getText().isEmpty() ? placeholder : null);
        super.renderButton(matrices, mouseX, mouseY, delta);
    }
}
