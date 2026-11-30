package areahint.gui.legacy;

import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

/** 1.16.5 的列表仅通过 addChild 接收输入，需在原版按钮之前单独绘制。 */
public abstract class LegacyListScreen extends Screen {
    protected LegacyListScreen(Text title) {
        super(title);
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        for (Element child : children()) {
            if (child instanceof EntryListWidget<?> list) {
                list.render(matrices, mouseX, mouseY, delta);
            }
        }
        super.render(matrices, mouseX, mouseY, delta);
    }
}
