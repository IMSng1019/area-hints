package areahint.classic.fml;

import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.button.Button;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.util.text.StringTextComponent;

/** 将共享坐标画布和属性表单绑定到本版本 Screen 的绘制接口。 */
public final class EditorScreen extends BaseEditorScreen {
    private MatrixStack matrices;

    @Override public void closeScreen() { requestClose(); }

    @Override void focusInput(TextFieldWidget widget) { setListener(widget); widget.setFocused2(true); }
    @Override void button(int x, int y, int w, String label, Runnable action) {
        addButton(new Button(x,y,w,18,new StringTextComponent(label),ignored -> action.run()));
    }

    @Override TextFieldWidget field(int x, int y, int w, String label) {
        return addButton(new TextFieldWidget(font,x,y,w,15,new StringTextComponent(label)));
    }

    @Override void box(int l,int t,int r,int b,int color) {
        fill(matrices, l,t,r,b,color);
    }

    @Override void label(String text,int x,int y,int color) {
        font.drawStringWithShadow(matrices, text,x,y,color);
    }

    @Override public void render(MatrixStack stack, int mx, int my, float delta) {
        this.matrices = stack;
        drawContent();
        super.render(stack, mx,my,delta);
    }
}
