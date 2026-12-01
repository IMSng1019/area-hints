package areahint.classic.fml;

import areahint.classic.ClassicEditor;
import areahint.classic.ClassicMenu;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.text.TranslationTextComponent;
import java.util.List;

/** 长按统一绑定键后按页选择命令；修改操作先填入聊天栏供玩家检查。 */
public final class CommandMenu extends Screen {
    private String command;
    private int page;
    public CommandMenu() { super(new TranslationTextComponent("command.title.general")); }

    @Override protected void init() {
        List<String> entries = command == null ? ClassicMenu.commands("") : ClassicMenu.options(command,ClassicEditor.CLIENT);
        int rows = Math.max(1,(height-38)/21), pageSize = rows*2;
        page = Math.max(0,Math.min(page,Math.max(0,(entries.size()-1)/pageSize)));
        int w = (width-12)/2;
        for (int i=0; i<pageSize && page*pageSize+i<entries.size(); i++) {
            String entry = entries.get(page*pageSize+i);
            String title = command == null ? ClientPresentation.label(ClassicMenu.label(entry)) : entry;
            addButton(ClientPlatform.menuButton(4+(i%2)*(w+4),4+(i/2)*21,w,font.trimStringToWidth(title,w-6),() -> select(entry)));
        }
        addButton(ClientPlatform.menuButton(4,height-25,40,"<",() -> { page--; refresh(); }));
        addButton(ClientPlatform.menuButton(width-44,height-25,40,">",() -> { page++; refresh(); }));
        addButton(ClientPlatform.menuButton(width/2-40,height-25,80,ClientPresentation.label("gui.back"),() -> {
            if (command==null) onClose(); else { command=null; page=0; refresh(); }
        }));
    }
    private void refresh() { init(minecraft,width,height); }
    private void select(String entry) {
        if (command == null) {
            if ("approval".equals(entry)) {
                minecraft.displayGuiScreen(null);
                minecraft.player.sendChatMessage("/areahint approval list");
            } else { command=entry; page=0; refresh(); }
        } else minecraft.displayGuiScreen(new ChatScreen(entry));
    }
    @Override public boolean isPauseScreen() { return false; }
}
