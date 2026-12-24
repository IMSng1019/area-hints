package areahint.classic.fml;

import areahint.classic.ClassicMenuLayout;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.util.text.StringTextComponent;
import com.mojang.blaze3d.matrix.MatrixStack;

/** 只桥接当前 Minecraft 版本特有的字体、文本框和绘制参数。 */
abstract class NativeMenuScreen extends Screen implements ClassicMenuLayout.Paint {
    private MatrixStack matrices;
    NativeMenuScreen() { super(new TranslationTextComponent("commandui.title")); }
    public boolean supportsFontDrop() { return true; }
    public java.nio.file.Path pickAsset(Runnable pastePath) {
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            String file=org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(
                    ClientPresentation.label("areahint.title_editor.import_audio"),"",
                    stack.pointers(stack.UTF8("*.wav"),stack.UTF8("*.ttf"),stack.UTF8("*.png")),"WAV / TTF / PNG",false);
            return file==null ? null : java.nio.file.Paths.get(file);
        } catch (RuntimeException | LinkageError unavailable) {
            pastePath.run();
            return null;
        }
    }
    abstract void fontFiles(java.util.List<java.nio.file.Path> paths);
    @Override public void addPacks(java.util.List<java.nio.file.Path> paths) {
        fontFiles(paths);
    }
    abstract void drawMenu(int mx,int my);
    abstract void releaseMenu();
    @Override public void onClose() { releaseMenu(); super.onClose(); }
    void focus(TextFieldWidget field) { setListener(field); }
    TextFieldWidget field(int x,int y,int width,String label) {
        return addButton(new TextFieldWidget(font,x,y,width,18,new StringTextComponent(label)));
    }
    public int width(String value) { return font.getStringWidth(value); }
    public String trim(String value,int width) { return font.trimStringToWidth(value,width); }
    public void text(String value,int x,int y,int color) { font.drawStringWithShadow(matrices,value,x,y,color); }
    public void plain(String value,int x,int y,int color) { font.drawString(matrices,value,x,y,color); }
    public void box(int l,int t,int r,int b,int color) { fill(matrices,l,t,r,b,color); }
    @Override public void render(MatrixStack stack,int mx,int my,float delta) {
        matrices=stack; drawMenu(mx,my);
        super.render(stack,mx,my,delta);
    }
}
