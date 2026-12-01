package areahint.classic;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 面板复用各版本实际注册的 /areahint 指令，包括审批列表与逐项操作。 */
final class LegacyMenuScreen extends GuiScreen {
    private GuiTextField search;
    private String parent;
    private int offset;
    private List<String> entries = new ArrayList<>();
    private List<String> choices;

    LegacyMenuScreen() {}
    LegacyMenuScreen(List<String> choices) { this.choices=choices; this.parent=""; }

    @Override public void initGui() {
        search = LegacyClientEvents.field(0,8,7,width-16);
        search.setFocused(true);
    }

    @Override public void drawScreen(int mx,int my,float partial) {
        drawDefaultBackground();
        search.drawTextBox();
        String filter = search.getText().toLowerCase(java.util.Locale.ROOT);
        entries = parent == null ? ClassicMenu.commands(filter) : new ArrayList<>(choices==null ? ClassicMenu.options(parent, ClassicEditor.CLIENT) : choices);
        if (parent != null) entries.removeIf(s -> !s.toLowerCase(java.util.Locale.ROOT).contains(filter));
        int rows = Math.max(1,(height-34)/18);
        offset = Math.max(0,Math.min(Math.max(0,entries.size()-rows),offset-Integer.signum(Mouse.getDWheel())));
        for (int i=0;i<rows && i+offset<entries.size();i++) {
            int y=29+i*18;
            String entry=entries.get(i+offset);
            drawRect(7,y,width-7,y+16,my>=y && my<y+16 ? 0xff5d7379 : 0xff38484d);
            String label = parent == null ? LegacyPersonal.tr(ClassicMenu.label(entry)) : entry;
            if (label.equals(ClassicMenu.label(entry))) label="/areahint "+entry;
            LegacyClientEvents.font().drawStringWithShadow(LegacyClientEvents.font().trimStringToWidth(label,width-22),11,y+4,0xffffffff);
        }
    }

    @Override protected void mouseClicked(int x,int y,int button) {
        search.mouseClicked(x,y,button);
        int index = offset + (y-29)/18;
        if (button != 0 || y<29 || x<7 || x>=width-7 || index>=entries.size()) return;
        String selected = entries.get(index);
        if (parent == null) { parent = selected; search.setText(""); offset=0; return; }
        int slot=selected.indexOf('<');
        if (slot>=0) mc.displayGuiScreen(new GuiChat(selected.substring(0,slot)));
        else {
            mc.displayGuiScreen(null);
            LegacyClientEvents.command(selected);
        }
    }
    @Override protected void keyTyped(char c,int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (parent == null) mc.displayGuiScreen(null);
            else { parent=null; choices=null; offset=0; search.setText(""); }
        } else if (search.textboxKeyTyped(c,key)) offset=0;
    }
    @Override public boolean doesGuiPauseGame() { return false; }
}
