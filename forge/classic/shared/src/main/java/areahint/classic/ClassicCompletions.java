package areahint.classic;

import areahint.util.ColorUtil;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** 两代 Forge 聊天框共用补全内容；只替换最后一个词，保留已输入的带空格域名。 */
public final class ClassicCompletions {
    private ClassicCompletions() {}

    public static String node(String command) {
        switch (command) {
            case "tcp": case "udp": return "teleport";
            case "editviz": return "vizedit";
            case "addarea": case "crosshairadd": return "easyadd";
            case "replacesubtitle": return "addsubtitle";
            case "replacedescription": return "adddescription";
            case "replacedimensionalitydescription": return "adddimensionalitydescription";
            default: return command;
        }
    }

    public static int level(String command) {
        switch (node(command)) {
            case "serverlanguage": return 4;
            case "api": case "add": case "debug": case "dimensionalityname": case "dimensionalitycolor":
            case "adddimensionalitydescription": case "deletedimensionalitydescription":
            case "replaceareagamemode": return 2;
            default: return 0;
        }
    }

    public static List<String> suggest(ClassicAreas areas, String dimension, String[] args, Predicate<String> allowed) {
        if (args.length <= 1) {
            Collection<String> commands = new LinkedHashSet<>(ClassicMenu.commands(""));
            Collections.addAll(commands,"api","addarea","vizedit","description");
            commands.removeIf(allowed.negate());
            return matches(commands,args,0);
        }
        String command = args[0], step = args[1];
        if (!allowed.test(command)) return Collections.emptyList();
        Collection<String> records = areas == null ? Collections.emptyList() : areas.recordNames(dimension);
        if ("check".equals(command)) return matches(areas == null ? Collections.emptyList() : areas.names(dimension),args,1);
        if ("tcp".equals(command) || "udp".equals(command)) {
            List<String> targets = new ArrayList<>(records);
            if ("tcp".equals(command)) targets.add("approval");
            return matches(targets,args,1);
        }
        if (args.length == 2) {
            List<String> choices = new ArrayList<>(Arrays.asList(steps(command)));
            if ("expandarea".equals(command) || "shrinkarea".equals(command) || "sethigh".equals(command)) choices.addAll(records);
            return matches(choices,args,1);
        }
        if (step.equals("gui") && (command.equals("applyurbanarea") || command.equals("replaceareagamemode"))) {
            String[] inner = Arrays.copyOfRange(args,1,args.length);
            inner[0] = command;
            return suggest(areas,dimension,inner,allowed);
        }
        if ("mode".equals(step) || "select".equals(step) && ("replaceareagamemode".equals(command) || "applyurbanarea".equals(command))) {
            if (args.length == 3) return matches(Collections.singletonList(dimension),args,2);
            if ("mode".equals(step) && args.length == 4) {
                List<String> modes = new ArrayList<>(Arrays.asList("survival","adventure","creative","spectator"));
                if (areas != null) modes.removeIf(mode -> !mode.equals(areas.nativeGamemode(mode)));
                return matches(modes,args,3);
            }
            return matches(records,args,"mode".equals(step) ? 4 : 3);
        }
        if ("select".equals(step)) {
            if ("titlestyle".equals(command)) return matches(words("simple mixed full"),args,2);
            if ("titlesize".equals(command) || "replacesubtitlesize".equals(command))
                return matches(words(("titlesize".equals(command) ? "" : "auto ") + "extra_small small medium_small medium medium_large large extra_large"),args,2);
            if ("language".equals(command)) return matches(words(LANGUAGES + " auto"),args,2);
            if (command.contains("dimensionality")) return matches(areas == null ? Collections.emptyList() : areas.dimensionIds(),args,2);
            return matches(records,args,2);
        }
        if ("altitude".equals(step)) return matches(words("auto custom unlimited"),args,2);
        if ("color".equals(step)) {
            // 分割域名可在色号前指定第 1 或第 2 块，其余流程直接输入色号。
            boolean numbered = "dividearea".equals(command) && args.length>3 && ("1".equals(args[2]) || "2".equals(args[2]));
            List<String> colors = new ArrayList<>();
            for (ColorUtil.Preset preset : ColorUtil.PRESETS) colors.add(preset.value());
            return matches(colors,args,numbered ? 3 : 2);
        }
        if ("base".equals(step) || ("sethigh".equals(command) && ("custom".equals(step) || "unlimited".equals(step))))
            return matches(records,args,2);
        return Collections.emptyList();
    }

    private static final String LANGUAGES = "de_de en_pt en_us es_es fr_fr ja_jp ko_kr ru_ru zh_cn zh_cn_neko zh_tw";
    private static List<String> words(String text) { return Arrays.asList(text.split(" ")); }

    private static String[] steps(String command) {
        String options;
        switch (command) {
            case "approval": options = "list show approve return reject edit resubmit cancel"; break;
            case "debug": options = "on off status"; break;
            case "easyadd": case "addarea": case "crosshairadd": options = "name surface level base continue undo finish altitude color save cancel"; break;
            case "addhint": options = "select point continue submit approval cancel"; break;
            case "deletehint": options = "select toggle submit approval cancel"; break;
            case "dividearea": options = "select continue point name surface level base color save cancel"; break;
            case "expandarea": case "shrinkarea": options = "select continue point save cancel"; break;
            case "sethigh": options = "select custom unlimited confirm cancel"; break;
            case "applyurbanarea": options = "select gui"; break;
            case "replaceareagamemode": options = "select mode gui"; break;
            case "settp": options = "tp minecraft:tp teleport minecraft:teleport"; break;
            case "replacesoundevent": options = "category instrument select none cancel"; break;
            case "soundlevel": options = "0 0.5 1"; break;
            case "frequency": options = "1 5 10 20 60"; break;
            case "hintrender": options = "opengl cpu"; break;
            case "serverlanguage": options = LANGUAGES; break;
            case "titlestyle": case "titlesize": case "replacesubtitlesize": case "language": options = "select cancel"; break;
            case "replacebutton": options = "confirm cancel"; break;
            case "rename": options = "select name surface confirm cancel"; break;
            case "deletesignature": options = "select name confirm confirm2 cancel"; break;
            case "addsignature": case "dimensionalityname": options = "select name confirm cancel"; break;
            case "recolor": case "dimensionalitycolor": case "replacesubtitlecolor": options = "select color confirm cancel"; break;
            case "addsubtitle": case "replacesubtitle": options = "select text color confirm cancel"; break;
            case "delete": case "deletesubtitle": options = "select confirm cancel"; break;
            default:
                if (!command.endsWith("description") || "description".equals(command)) return new String[0];
                options = command.startsWith("delete") ? "search select confirm confirm2 cancel" : "search select text confirm cancel";
        }
        return options.split(" ");
    }

    private static List<String> matches(Collection<String> choices, String[] args, int start) {
        String typed = args.length <= start ? "" : String.join(" ",Arrays.copyOfRange(args,start,args.length));
        boolean quote = typed.startsWith("\"");
        int keep = typed.lastIndexOf(' ') + 1;
        List<String> result = new ArrayList<>();
        for (String choice : choices) {
            if (choice == null) continue;
            String value = quote ? "\"" + choice + "\"" : choice;
            if (value.regionMatches(true,0,typed,0,typed.length())) result.add(value.substring(keep));
        }
        return result;
    }
}
