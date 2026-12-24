package areahint.classic.fml;

import areahint.classic.ClassicMenuLayout;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.text.TranslationTextComponent;

/** 只桥接当前 Minecraft 版本特有的字体、文本框和绘制参数。 */
abstract class NativeMenuScreen extends Screen implements ClassicMenuLayout.Paint {
    NativeMenuScreen() { super(new TranslationTextComponent("commandui.title")); }
    abstract void drawMenu(int mx,int my);
    abstract void releaseMenu();
    @Override public void removed() { releaseMenu(); super.removed(); }
    void focus(TextFieldWidget field) { setFocused(field); }
    TextFieldWidget field(int x,int y,int width,String label) {
        return addButton(new TextFieldWidget(font,x,y,width,18,label));
    }
    public int width(String value) { return font.getStringWidth(value); }
    public String trim(String value,int width) { return font.trimStringToWidth(value,width); }
    public void text(String value,int x,int y,int color) { font.drawStringWithShadow(value,x,y,color); }
    public void plain(String value,int x,int y,int color) { font.drawString(value,x,y,color); }
    public void box(int l,int t,int r,int b,int color) { fill(l,t,r,b,color); }
    @Override public void render(int mx,int my,float delta) {
        drawMenu(mx,my);
        super.render(mx,my,delta);
    }
}
