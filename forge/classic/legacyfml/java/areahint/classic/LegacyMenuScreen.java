package areahint.classic;

import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 早期 FML 的原生文本框与缩放坐标，三个版本使用同一个可操作的面板。 */
class LegacyMenuScreen extends GuiScreen implements ClassicMenuFlow.Host, ClassicMenuLayout.Paint {
    private final GuiScreen parent;
    private final String opening;
    private final List<String> hits;
    private List<String> presets;
    private final ClassicMenuFlow ui=new ClassicMenuFlow(this);
    private final ClassicMenuLayout layout=new ClassicMenuLayout(ui,this);
    private GuiTextField input;
    private ClassicMenuFlow.Page shown;
    private boolean started;
    void keyDecision(String decision) { ui.keyDecision(decision); }

    LegacyMenuScreen() { this(null,null,null); }
    LegacyMenuScreen(String command) { this(null,command,null); }
    LegacyMenuScreen(List<String> choices) { this(null,null,null); presets=choices; }
    LegacyMenuScreen(GuiScreen parent,List<String> hits) { this(parent,null,hits); }
    LegacyMenuScreen(GuiScreen parent,String command,List<String> hits) {
        this.parent=parent; this.opening=command; this.hits=hits;
    }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (!started) {
            started=true;
            if (presets!=null) ui.choices(presets);
            else ui.start(opening,hits);
        }
        field();
    }
    private void field() {
        shown=ui.page;
        input=layout.hasField() ? LegacyClientEvents.field(0,layout.fieldLeft(width),25,layout.fieldWidth(width)) : null;
        if (input!=null) {
            input.setMaxStringLength(shown.limit);
            input.setText(shown.text);
            input.setFocused(true);
        }
    }
    void receive(String data) { ui.receive(data); }
    @Override public void updateScreen() {
        ui.tick();
        if (shown!=ui.page) field();
        if (input!=null) input.updateCursorCounter();
    }
    @Override public void onGuiClosed() {
        ui.closeTitleEditor();
        Keyboard.enableRepeatEvents(false);
    }
    @Override public void drawScreen(int mx,int my,float delta) {
        if (shown!=ui.page) field();
        int wheel=Integer.signum(Mouse.getDWheel());
        if (layout.titleEditor()!=null) {
            if (wheel!=0) layout.titleEditor().scroll(mx,my,wheel,isCtrlKeyDown(),isShiftKeyDown());
        } else layout.scroll(-wheel*2);
        layout.draw(width,height,mx,my);
        if (input!=null) input.drawTextBox();
    }
    private static boolean alt() { return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU); }
    @Override protected void mouseClicked(int x,int y,int button) {
        if (ui.page!=null && ui.page.key!=null) {
            ui.page.key.accept(LegacyClientEvents.toConfigKey(-100+button)); return;
        }
        if (layout.click(x,y,button,isCtrlKeyDown(),isShiftKeyDown(),alt())) return;
        if (input!=null) input.mouseClicked(x,y,button);
    }
    @Override protected void mouseClickMove(int x,int y,int button,long elapsed) {
        if (layout.titleEditor()!=null) layout.titleEditor().drag(x,y,button,isCtrlKeyDown(),isShiftKeyDown(),alt());
        else super.mouseClickMove(x,y,button,elapsed);
    }
    @Override protected void mouseReleased(int x,int y,int button) {
        if (layout.titleEditor()!=null) layout.titleEditor().release(button);
        else super.mouseReleased(x,y,button);
    }
    @Override protected void keyTyped(char c,int key) {
        if (key==Keyboard.KEY_ESCAPE) {
            if (layout.titleEditor()==null || !layout.titleEditor().key(256,System.nanoTime()/1_000_000L)) ui.back();
            return;
        }
        if (layout.titleEditor()!=null) {
            // 旧版在同一回调里交付字符和按键，先给名称输入框，避免文件页拦截按键时吞字。
            if (!isCtrlKeyDown() && c>=32 && c!=127 && layout.titleEditor().type(c)) return;
            layout.titleEditor().key(LegacyClientEvents.toConfigKey(key),System.nanoTime()/1_000_000L,
                    isCtrlKeyDown(),isShiftKeyDown(),alt());
            return;
        }
        if (ui.page!=null && ui.page.key!=null) { ui.page.key.accept(LegacyClientEvents.toConfigKey(key)); return; }
        if (layout.multiline()) {
            if (!layout.editor.key(LegacyClientEvents.toConfigKey(key),isCtrlKeyDown(),isShiftKeyDown(),
                    GuiScreen::getClipboardString,GuiScreen::setClipboardString) && !isCtrlKeyDown() && c>=32 && c!=127)
                layout.editor.insert(String.valueOf(c));
            return;
        }
        if (key==Keyboard.KEY_RETURN || key==Keyboard.KEY_NUMPADENTER) { layout.enter(); return; }
        if (key==Keyboard.KEY_UP || key==Keyboard.KEY_DOWN) { layout.arrow(key==Keyboard.KEY_UP?-1:1); return; }
        if (input!=null && input.textboxKeyTyped(c,key) && ui.page!=null) {
            ui.page.text=input.getText(); ui.page.offset=0;
        }
    }
    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void clipboard(areahint.titleeditor.TitleEditorPanel panel) {
        panel.clipboard(GuiScreen::getClipboardString,GuiScreen::setClipboardString);
    }
    @Override public boolean inWorld() { return LegacyClientEvents.player()!=null && ClassicClientSurface.world()!=null; }
    @Override public ClassicHud hud() { return LegacyPersonal.HUD; }
    @Override public int fontHeight() { return LegacyClientEvents.font().FONT_HEIGHT; }
    @Override public int framebufferWidth() { return mc.displayWidth; }
    @Override public int framebufferHeight() { return mc.displayHeight; }
    @Override public boolean personal() { return LegacyPersonal.local(); }
    public void box(int l,int t,int r,int b,int color) { drawRect(l,t,r,b,color); }
    public void text(String value,int x,int y,int color) { LegacyClientEvents.font().drawStringWithShadow(value,x,y,color); }
    public void plain(String value,int x,int y,int color) { LegacyClientEvents.font().drawString(value,x,y,color); }
    public int width(String value) { return LegacyClientEvents.font().getStringWidth(value); }
    public String trim(String value,int w) { return LegacyClientEvents.font().trimStringToWidth(value,w); }
    public String translate(String key) { return LegacyPersonal.tr(key); }
    public boolean request(String body) {
        if (LegacyPersonal.local()) {
            if (!LegacyEditorClient.canEditPersonal()) return false;
            try { receive(LegacyPersonal.LOCAL.menu(ClassicEditor.CLIENT,body,LegacyClientEvents.player().getGameProfile().getName())); }
            catch (java.io.IOException invalid) { return false; }
            return true;
        }
        return ClassicEditor.CLIENT.dimension()!=null && LegacyChannel.submit("menu\n"+ClassicEditor.CLIENT.dimension()+"\n"+body);
    }
    public void command(String value) { LegacyClientEvents.command(value); }
    public void close() { mc.displayGuiScreen(parent); }
    public void applySettings() { LegacyPersonal.applySettings(); }
    public Iterable<String> soundIds() { return LegacyClientEvents.soundIds(); }
    public void previewSound(String id,float pitch) { LegacyClientEvents.sound(id,ClassicClientSettings.get().getSoundLevel(),pitch); }
    public String keyName(int configKey) { return GameSettings.getKeyDisplayString(LegacyClientEvents.fromConfigKey(configKey)); }
}
