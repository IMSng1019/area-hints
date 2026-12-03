package areahint.classic.fml;

import net.minecraft.client.gui.widget.TextFieldWidget;

/** 绑定本版本文本框构造和界面渲染签名。 */
final class EasyAddScreen extends BaseEasyAddScreen {
    @Override public void onClose() { requestClose(); }

    @Override void focus(TextFieldWidget widget) { setFocused(widget); }
    @Override TextFieldWidget field(int x,int y,int w) {
        return new TextFieldWidget(font,x,y,w,18,"");
    }
    @Override void label(String value,int x,int y,int color) {
        font.drawStringWithShadow(value,x,y,color);
    }
    @Override public void render(int mx,int my,float ticks) {
        renderBackground();
        drawLabels();
        super.render(mx,my,ticks);
    }
}
