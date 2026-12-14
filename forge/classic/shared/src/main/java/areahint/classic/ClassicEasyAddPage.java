package areahint.classic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 快速建域向导共用同一套步骤和布局，各代 Minecraft 仅负责创建本版本的输入框和按钮。 */
public final class ClassicEasyAddPage {
    public interface Widgets {
        String tr(String key);
        void text(String value, int x, int y, int width);
        void button(String label, int x, int y, int width, boolean enabled, Runnable action);
        Supplier<String> input(String initial, int x, int y, int width, boolean focus);
        void execute(String... args);
        void refresh();
    }

    private static final String[][] PALETTE = {
        {"white","#FFFFFF"},{"gray","#808080"},{"dark_gray","#555555"},{"black","#000000"},
        {"dark_red","#AA0000"},{"red","#FF0000"},{"pink","#FF55FF"},{"gold","#FFAA00"},
        {"yellow","#FFFF00"},{"green","#00FF00"},{"dark_green","#00AA00"},{"aqua","#55FFFF"},
        {"dark_aqua","#00AAAA"},{"blue","#5555FF"},{"dark_blue","#0000AA"},{"purple","#AA00AA"},
        {"flash_bw_all","FLASH_BW_ALL"},{"flash_rainbow_all","FLASH_RAINBOW_ALL"},
        {"flash_bw_char","FLASH_BW_CHAR"},{"flash_rainbow_char","FLASH_RAINBOW_CHAR"},{"custom","custom"}
    };
    private final ClassicEditor model;
    private int page;
    private Runnable submit;

    public ClassicEasyAddPage(ClassicEditor model) { this.model = model; }
    public void submitInput() { if (submit != null) submit.run(); }

    public void build(Widgets gui, int width, int height) {
        ClassicEasyAdd.Step step = ClassicEasyAdd.step();
        if (step == null) return;
        int w = Math.min(346,width-24), x = (width-w)/2, y = height-26;
        String prefix = step.key;
        submit = null;
        String title = ClassicEasyAdd.isCrosshair() ? prefix.replace("easyadd", "crosshairadd") : prefix;
        gui.text(gui.tr(title + ".title"), x, 12, w);
        gui.text(gui.tr(prefix + ".prompt"), x, 31, w);
        gui.button(gui.tr("commandui.button.cancel"),x+w/2+2,y,w/2-2,true,() -> gui.execute("cancel"));
        List<String[]> options = new ArrayList<>();
        String command;
        switch (step) {
            case NAME: case SURFACE: case CUSTOM_COLOR:
                command = step == ClassicEasyAdd.Step.NAME ? "name" : step == ClassicEasyAdd.Step.SURFACE ? "surface" : "color";
                gui.text(gui.tr(prefix+".label"),x,53,w);
                Supplier<String> text = gui.input(step == ClassicEasyAdd.Step.CUSTOM_COLOR ? "#FFFFFF" : "",x,67,w,true);
                submit = () -> gui.execute(command, text.get());
                break;
            case HEIGHTS:
                command = "altitude";
                gui.text(gui.tr("commandui.easyadd.altitude.min"), x,53,w/2-4);
                gui.text(gui.tr("commandui.easyadd.altitude.max"), x+w/2+3,53,w/2-4);
                Supplier<String> min = gui.input("",x,67,w/2-4,true);
                Supplier<String> max = gui.input("",x+w/2+3,67,w/2-4,false);
                submit = () -> gui.execute("altitude","custom",min.get(),max.get());
                break;
            case RECORD:
                int count = model.draft().getAsJsonArray("vertices").size();
                gui.text(gui.tr("commandui.easyadd.record.count").replace("{0}",String.valueOf(count)), x, 55, w);
                gui.text(gui.tr(prefix+(count>=3 ? ".ready" : ".need_more")), x, 71, w);
                gui.button(gui.tr("commandui.button.finish"),x,y,w/2-2,count>=3,() -> gui.execute("finish"));
                gui.button(gui.tr("commandui.button.continue"),x,92,w/2-2,true,() -> gui.execute("continue"));
                gui.button(gui.tr("easyadd.record.undo"),x+w/2+2,92,w/2-2,count>0,() -> gui.execute("undo"));
                return;
            case REVIEW:
                int row = 49;
                for (String line : ClassicEasyAdd.summary(model)) {
                    if (row + 10 >= y) break;
                    gui.text(line,x,row,w);
                    row += 13;
                }
                gui.button(gui.tr("commandui.button.save"),x,y,w/2-2,true,() -> gui.execute("save"));
                return;
            case LEVEL:
                command = "level";
                for (int i=1;i<=3;i++) options.add(new String[]{gui.tr(prefix+"."+i),String.valueOf(i)});
                break;
            case BASE:
                command = "base";
                for (String name : ClassicEasyAdd.parents(model)) options.add(new String[]{name,name});
                if (options.isEmpty()) gui.text(gui.tr("commandui.common.no_areas"),x,55,w);
                break;
            case ALTITUDE:
                command = "altitude";
                for (String mode : new String[]{"auto","custom","unlimited"}) options.add(new String[]{gui.tr(prefix+"."+mode),mode});
                break;
            case COLOR:
                command = "color";
                for (String[] color : PALETTE) options.add(new String[]{gui.tr(prefix+"."+color[0]),color[1]});
                break;
            default: return;
        }
        if (submit != null) {
            gui.button(gui.tr("commandui.button.next"),x,y,w/2-2,true,submit);
            return;
        }
        int columns = step == ClassicEasyAdd.Step.COLOR && w >= 210 ? 2 : 1;
        int perPage = Math.max(1,(y-49)/22)*columns;
        page = Math.max(0,Math.min(Math.max(0,(options.size()-1)/perPage),page));
        for (int i=0;i<perPage && page*perPage+i<options.size();i++) {
            String[] option = options.get(page*perPage+i);
            int cell = w/columns;
            gui.button(option[0],x+(i%columns)*cell,49+(i/columns)*22,cell-2,true,() -> gui.execute(command,option[1]));
        }
        if (options.size()>perPage) {
            gui.button("<",x,y,w/4-2,page>0,() -> { page--; gui.refresh(); });
            gui.button(">",x+w/4,y,w/4-2,(page+1)*perPage<options.size(),() -> { page++; gui.refresh(); });
        }
    }
}
