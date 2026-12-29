package areahint.classic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/** 1.7–1.12 的原生录点向导，GUI 内处理输入，不向公共聊天发送域名或坐标。 */
final class LegacyEasyAddScreen extends GuiScreen implements ClassicEasyAddPage.Widgets {
    private final ClassicEasyAddPage page = new ClassicEasyAddPage(ClassicEditor.CLIENT);
    private final List<Runnable> labels = new ArrayList<>(), actions = new ArrayList<>();
    private final List<GuiTextField> fields = new ArrayList<>();
    String error = "";

    @Override public void initGui() {
        buttonList.clear();
        fields.clear();
        labels.clear();
        actions.clear();
        page.build(this,width,height);
    }
    @Override public void refresh() { initGui(); }
    @Override public String tr(String key) { return LegacyPersonal.tr(key); }
    @Override public void text(String value,int x,int y,int w) {
        labels.add(() -> LegacyClientEvents.font().drawStringWithShadow(LegacyClientEvents.font().trimStringToWidth(value,w),x,y,0xffeeeeee));
    }
    @Override public void sample(String color,int x,int y) {
        labels.add(() -> ClassicEasyAddPage.drawSample(color,x,y,System.currentTimeMillis(),LegacyClientEvents.font()::drawStringWithShadow));
    }
    @Override public Supplier<String> input(String initial,int x,int y,int w,boolean focus) {
        GuiTextField field = LegacyClientEvents.field(fields.size(),x,y,w);
        field.setMaxStringLength(256);
        field.setText(initial);
        field.setFocused(focus);
        fields.add(field);
        return field::getText;
    }
    @Override public void button(String label,int x,int y,int w,boolean enabled,Runnable action) {
        GuiButton button = new GuiButton(actions.size(),x,y,w,20,LegacyClientEvents.font().trimStringToWidth(label,w-6));
        button.enabled = enabled;
        actions.add(action);
        buttonList.add(button);
    }
    @Override public void execute(String... args) {
        if (LegacyEditorClient.busy) return;
        if ("cancel".equals(args[0]) && !LegacyPersonal.local()) LegacyClientEvents.command(ClassicEasyAdd.isCrosshair() ? "/areahint crosshairadd cancel" : "/areahint easyadd cancel");
        LegacyEditorClient.easy(args);
    }
    @Override protected void mouseClicked(int x,int y,int button) {
        for (GuiTextField field : fields) field.mouseClicked(x,y,button);
        if (button != 0) return;
        for (Object element : buttonList) {
            GuiButton choice = (GuiButton) element;
            if (choice.mousePressed(mc,x,y)) { actions.get(choice.id).run(); return; }
        }
    }
    @Override protected void keyTyped(char c,int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            execute(ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD ? "continue" : "cancel");
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) page.submitInput();
        else for (GuiTextField field : fields) field.textboxKeyTyped(c,key);
    }
    @Override public void drawScreen(int mx,int my,float ticks) {
        drawDefaultBackground();
        for (Runnable label : labels) label.run();
        for (GuiTextField field : fields) field.drawTextBox();
        String status = LegacyEditorClient.busy ? "vizedit.ui.busy" : error;
        if (!status.isEmpty()) LegacyClientEvents.font().drawStringWithShadow(tr(status),12,height-38,0xffffad63);
        super.drawScreen(mx,my,ticks);
    }
    @Override public boolean doesGuiPauseGame() { return false; }
}
