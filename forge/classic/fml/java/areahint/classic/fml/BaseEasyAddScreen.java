package areahint.classic.fml;

import areahint.classic.ClassicEasyAdd;
import areahint.classic.ClassicEasyAddPage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.TranslationTextComponent;
import org.lwjgl.glfw.GLFW;

/** 同一向导映射到 1.14 和 1.16 的原生文本框和按钮事件。 */
abstract class BaseEasyAddScreen extends Screen implements ClassicEasyAddPage.Widgets {
    private final ClassicEasyAddPage page = new ClassicEasyAddPage(ClientEditor.EDITOR);
    private final List<Runnable> labels = new ArrayList<>();
    BaseEasyAddScreen() { super(new TranslationTextComponent(ClassicEasyAdd.step().key+".title")); }
    abstract TextFieldWidget field(int x,int y,int w);
    abstract void focus(TextFieldWidget widget);
    abstract void label(String value,int x,int y,int color);
    @Override protected void init() { labels.clear(); page.build(this,width,height); }
    @Override public void refresh() { init(minecraft,width,height); }
    @Override public String tr(String key) { return ClientPresentation.label(key); }
    @Override public Supplier<String> input(String initial,int x,int y,int w,boolean focus) {
        TextFieldWidget field = addButton(field(x,y,w));
        field.setMaxStringLength(256);
        field.setText(initial);
        if (focus) {
            focus(field);
            field.setFocused2(true);
        }
        return field::getText;
    }
    @Override public void button(String value,int x,int y,int w,boolean enabled,Runnable action) {
        Button button = addButton(ClientPlatform.menuButton(x,y,w,font.trimStringToWidth(value,w-6),action));
        button.active = enabled;
    }
    @Override public void text(String value,int x,int y,int w) {
        labels.add(() -> label(font.trimStringToWidth(value,w),x,y,0xffeeeeee));
    }
    @Override public void sample(String color,int x,int y) {
        labels.add(() -> ClassicEasyAddPage.drawSample(color,x,y,System.currentTimeMillis(),this::label));
    }
    @Override public void execute(String... args) { ClientEditor.easy(args); }
    void drawLabels() {
        for (Runnable label : labels) label.run();
        if (!ClientEditor.message.isEmpty()) label(tr(ClientEditor.message),12,height-38,0xffffad63);
    }
    @Override public boolean keyPressed(int key,int scan,int flags) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            page.submitInput();
            return true;
        }
        return super.keyPressed(key,scan,flags);
    }
    // 仅在玩家按 Esc 时取消或继续录点，替换向导界面时保留当前步骤。
    final void requestClose() { execute(ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD ? "continue" : "cancel"); }
    @Override public boolean isPauseScreen() { return false; }
}
