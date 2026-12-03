package areahint.classic.fml;

import net.minecraft.client.gui.widget.TextFieldWidget;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.util.text.StringTextComponent;

/** 绑定本版本文本框构造和界面渲染签名。 */
final class EasyAddScreen extends BaseEasyAddScreen {
    private MatrixStack matrices;
    @Override public void closeScreen() { requestClose(); }

    @Override void focus(TextFieldWidget widget) { setListener(widget); }
    @Override TextFieldWidget field(int x,int y,int w) {
        return new TextFieldWidget(font,x,y,w,18,new StringTextComponent(""));
    }
    @Override void label(String value,int x,int y,int color) {
        font.drawStringWithShadow(matrices,value,x,y,color);
    }
    @Override public void render(MatrixStack stack,int mx,int my,float ticks) {
        matrices = stack;
        renderBackground(stack);
        drawLabels();
        super.render(stack,mx,my,ticks);
    }
}
