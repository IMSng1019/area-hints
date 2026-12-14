package areahint.classic;

import com.google.gson.JsonObject;
import java.util.*;

/** 菜单只生成现有服务器命令，聊天和图形入口使用相同的权限与会话。 */
public final class ClassicMenu {
    private static final List<String> PERSONAL = Arrays.asList("help","on","off","debug","easyadd","crosshairadd","editviz","boundviz",
            "tcp","udp","settp","frequency","hintrender","titlestyle","titlesize","replacesubtitlesize","replacebutton",
            "replacesoundevent","soundlevel","language","serverlanguage","reload","add","addarea","description");
    private ClassicMenu() {}

    /** 传送、强制游戏模式及服务端语言均须由安装模组的服务器执行。 */
    public static boolean requiresServer(String command) {
        return "tcp".equals(command) || "udp".equals(command) || "serverlanguage".equals(command) || "replaceareagamemode".equals(command);
    }

    public static List<String> commands(String filter) {
        List<String> result = new ArrayList<>(PERSONAL);
        result.addAll(ClassicCommands.names());
        String query = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        result.removeIf(name -> !name.contains(query));
        return result;
    }
    public static String label(String command) {
        if ("approval".equals(command)) return "approval.ui.requests";
        if ("editviz".equals(command)) return "vizedit.ui.title";
        if ("description".equals(command)) return "key.areahint.description.query";
        return "commandui." + command + ".title";
    }
    public static List<String> options(String command, ClassicEditor editor) {
        if (!commands("").contains(command)) return Collections.emptyList();
        String root = "/areahint " + command;
        List<String> result = new ArrayList<>();
        switch (command) {
            case "approval": result.add(root + " list"); break;
            case "settp": add(result,root,"tp","teleport","minecraft:tp","minecraft:teleport"); break;
            case "debug": add(result,root,"on","off"); break;
            case "titlestyle": add(result,root,"select simple","select mixed","select full"); break;
            case "replacesubtitlesize": result.add(root+" select auto");
            case "titlesize":
                add(result,root,"select extra_small","select small","select medium_small","select medium","select medium_large",
                        "select large","select extra_large","select <scale>"); break;
            case "hintrender": add(result,root,"cpu","opengl"); break;
            case "soundlevel": add(result,root,"0","0.5","1","<volume>"); break;
            case "frequency": add(result,root,"1","5","10","20","60","<frequency>"); break;
            case "language": case "serverlanguage":
                if ("language".equals(command)) result.add(root+" select auto");
                for (String code : Arrays.asList("de_de","en_pt","en_us","es_es","fr_fr","ja_jp","ko_kr","ru_ru","zh_cn","zh_cn_neko","zh_tw"))
                    result.add(root + ("language".equals(command) ? " select " : " ") + code);
                break;
            case "add": result.add(root + " <json>"); break;
            case "firstdimname": result.add(root+" <name>"); break;
            case "replacesoundevent": add(result,root,"select <sound>","none"); break;
            default:
                result.add(root);
                if (editor == null || command.contains("dimensionality")) break;
                for (JsonObject area : editor.areas()) {
                    String name = ClassicArea.string(area,"name");
                    if ("check".equals(command)) {
                        String surface = ClassicArea.string(area,"surfacename");
                        String check = root + " " + (surface == null ? name : surface);
                        if (!result.contains(check)) result.add(check);
                    } else if ("tcp".equals(command) || "udp".equals(command)) result.add(root + " " + name);
                    else if ("replaceareagamemode".equals(command) || "applyurbanarea".equals(command))
                        result.add(root + " select " + editor.dimension() + " " + name);
                    else if (ClassicCommands.names().contains(command) && !command.startsWith("firstdimname"))
                        result.add(root + " select " + name);
                }
        }
        return result;
    }
    private static void add(List<String> result,String root,String... values) {
        for (String value : values) result.add(root + " " + value);
    }
}
