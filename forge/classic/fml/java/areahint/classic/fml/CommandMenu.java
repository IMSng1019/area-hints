package areahint.classic.fml;

import areahint.classic.ClassicClientSettings;
import areahint.classic.ClassicHud;
import areahint.classic.ClassicMenuFlow;
import areahint.classic.ClassicMenuLayout;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** 使用 1.14 和 1.16 的原生文本输入，操作和反馈直接保留在当前界面中。 */
public final class CommandMenu extends NativeMenuScreen implements ClassicMenuFlow.Host {
    private final Screen parent;
    private final String opening;
    private final List<String> hits;
    private final ClassicMenuFlow ui=new ClassicMenuFlow(this);
    void fontFiles(java.util.List<java.nio.file.Path> paths) { ui.dropFont(paths); }
    @Override void releaseMenu() { ui.closeTitleEditor(); }
    private final ClassicMenuLayout layout=new ClassicMenuLayout(ui,this);
    private boolean started;
    void keyDecision(String decision) { ui.keyDecision(decision); }
    private ClassicMenuFlow.Page shown;
    private TextFieldWidget input;

    public CommandMenu() { this(null,null,null); }
    public CommandMenu(String command) { this(null,command,null); }
    public CommandMenu(Screen parent,List<String> hits) { this(parent,null,hits); }
    CommandMenu(Screen parent,String opening,List<String> hits) {
        this.parent=parent; this.opening=opening; this.hits=hits;
    }
    @Override protected void init() {
        if (!started) { started=true; ui.start(opening,hits); }
        shown=ui.page;
        input=layout.hasField() ? field(layout.fieldLeft(width),25,layout.fieldWidth(width),shown.title) : null;
        if (input!=null) {
            input.setMaxStringLength(shown.limit);
            input.setText(shown.text);
            focus(input);
            input.setFocused2(true);
        }
    }
    @Override public void tick() {
        ui.tick();
        if (shown!=ui.page) init(minecraft,width,height);
        if (input!=null) input.tick();
    }
    void receive(String data) { ui.receive(data); }
    @Override void drawMenu(int mx,int my) {
        if (shown!=ui.page) init(minecraft,width,height);
        if (input!=null && !shown.text.equals(input.getText())) {
            shown.text=input.getText(); shown.offset=0;
        }
        layout.draw(width,height,mx,my);
    }
    @Override public boolean mouseClicked(double x,double y,int btn) {
        if (ui.page!=null && ui.page.key!=null) { ui.page.key.accept(-100+btn); return true; }
        if (layout.click((int)x,(int)y,btn,hasControlDown(),hasShiftDown(),hasAltDown())) return true;
        return super.mouseClicked(x,y,btn);
    }
    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy) {
        if (layout.titleEditor()==null) return super.mouseDragged(x,y,btn,dx,dy);
        layout.titleEditor().drag((int)x,(int)y,btn,hasControlDown(),hasShiftDown(),hasAltDown());
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int btn) {
        if (layout.titleEditor()==null) return super.mouseReleased(x,y,btn);
        layout.titleEditor().release(btn);
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double amount) {
        if (layout.titleEditor()!=null) return layout.titleEditor().scroll((int)x,(int)y,amount,hasControlDown(),hasShiftDown());
        layout.scroll(-(int)Math.signum(amount)*2); return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key==GLFW.GLFW_KEY_ESCAPE) {
            if (layout.titleEditor()==null || !layout.titleEditor().key(256,System.nanoTime()/1_000_000L)) ui.back();
            return true;
        }
        if (layout.titleEditor()!=null)
            return layout.titleEditor().key(key,System.nanoTime()/1_000_000L,hasControlDown(),hasShiftDown(),hasAltDown());
        if (ui.page!=null && ui.page.key!=null) { ui.page.key.accept(key); return true; }
        if (layout.multiline()) return layout.editor.key(key,hasControlDown(),hasShiftDown(),
                minecraft.keyboardListener::getClipboardString,minecraft.keyboardListener::setClipboardString);
        if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) {
            if (input!=null && shown==ui.page) shown.text=input.getText();
            layout.enter(); return true;
        }
        if (key==GLFW.GLFW_KEY_DOWN || key==GLFW.GLFW_KEY_UP) { layout.arrow(key==GLFW.GLFW_KEY_UP?-1:1); return true; }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char c,int mods) {
        if (layout.titleEditor()!=null) return layout.titleEditor().type(c);
        if (layout.multiline() && !hasControlDown() && c>=32 && c!=127) { layout.editor.insert(String.valueOf(c)); return true; }
        return super.charTyped(c,mods);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void clipboard(areahint.titleeditor.TitleEditorPanel panel) {
        panel.clipboard(minecraft.keyboardListener::getClipboardString,minecraft.keyboardListener::setClipboardString);
    }
    @Override public boolean inWorld() { return minecraft.player!=null && minecraft.world!=null; }
    @Override public ClassicHud hud() { return ClientPresentation.HUD; }
    @Override public int fontHeight() { return minecraft.fontRenderer.FONT_HEIGHT; }
    @Override public int framebufferWidth() { return ClientPlatform.window(minecraft).getFramebufferWidth(); }
    @Override public int framebufferHeight() { return ClientPlatform.window(minecraft).getFramebufferHeight(); }
    @Override public boolean personal() { return ClientPresentation.local(); }
    public String translate(String key) { return ClientPresentation.label(key); }
    public boolean request(String body) {
        if (ClientPresentation.local()) {
            if (!ClientEditor.canEditPersonal(minecraft)) return false;
            try { receive(ClientPresentation.LOCAL.menu(ClientEditor.EDITOR,body,minecraft.player.getGameProfile().getName())); }
            catch (java.io.IOException invalid) { return false; }
            return true;
        }
        return minecraft.player!=null && ClientEditor.EDITOR.dimension()!=null &&
                EditorChannel.toServer("menu",ClientEditor.EDITOR.dimension(),body);
    }
    public void command(String value) {
        if (minecraft.player!=null && !ClientPresentation.localCommand(value)) minecraft.player.sendChatMessage(value);
    }
    public void close() { minecraft.displayGuiScreen(parent); }
    public void applySettings() { ClientPresentation.applySettings(); }
    public Iterable<String> soundIds() {
        List<String> result=new ArrayList<>();
        for (ResourceLocation id:ForgeRegistries.SOUND_EVENTS.getKeys()) result.add(id.toString());
        return result;
    }
    public void previewSound(String id,float pitch) {
        SoundEvent event=ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(id));
        if (minecraft.player!=null && event!=null) minecraft.player.playSound(event,ClassicClientSettings.get().getSoundLevel(),pitch);
    }
    public String keyName(int key) {
        String name=GLFW.glfwGetKeyName(key,0);
        return name==null ? key==ClassicClientSettings.get().getRecordKey() ? ClientPlatform.recordName() : Integer.toString(key) : name;
    }
}
