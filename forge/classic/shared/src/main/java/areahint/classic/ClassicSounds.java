package areahint.classic;

import areahint.titleeditor.TitleSound;
import java.io.Closeable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/** 按当前客户端注册表分类；早期音符盒的 note.* 和后来的 block.note_block.* 归入同一目录。 */
public final class ClassicSounds {
    private static final String ROOT = "/areahint replacesoundevent ";
    private static final int PAGE = 8;
    private ClassicSounds() {}

    static boolean instrument(String id) {
        return "note_block".equals(category(id.substring(id.indexOf(':')+1)));
    }

    static float pitch(int note) { return (float)Math.pow(2,(note-12)/12d); }

    // 经典版取现有声音菜单的真实目录，命令、配置窗口与音轨使用同一音阶。
    static void catalog(TitleSound sound,Iterable<String> ids) {
        SortedSet<String> sorted=new TreeSet<>();
        for (String id : ids) sorted.add(id);
        for (String id : sorted) {
            String category=category(id.substring(id.indexOf(':')+1));
            if (!"note_block".equals(category)) sound.event(id,1,-1,category);
            else for (int note=0; note<=24; note++) sound.event(id,pitch(note),note,category);
        }
    }

    // 1.7、1.8 的资源只提供输入流，较新版还需一并关闭元数据流。
    public static InputStream stream(Object resource,InputStream input) {
        if (!(resource instanceof Closeable)) return input;
        return new FilterInputStream(input) {
            @Override public void close() throws IOException { ((Closeable)resource).close(); }
        };
    }

    public static List<String> browse(String[] args, Iterable<String> ids) {
        if (args.length==0 || !"replacesoundevent".equals(args[0])) return null;
        String step=args.length>1 ? args[1] : "";
        if (!step.isEmpty() && !"category".equals(step) && !"instrument".equals(step)) return null;
        Map<String,Set<String>> categories=new LinkedHashMap<>();
        for (String id : ids) {
            String path=id.substring(id.indexOf(':')+1);
            categories.computeIfAbsent(category(path),key -> new TreeSet<>()).add(id);
        }
        List<String> output=new ArrayList<>();
        if (step.isEmpty()) {
            output.add(ROOT+"none");
            for (String key : categories.keySet()) output.add(ROOT+"category "+key+" 0");
            return output;
        }
        if (args.length<3) return output;
        List<String> options=new ArrayList<>();
        if ("category".equals(step)) {
            boolean instrument="note_block".equals(args[2]);
            for (String id : categories.getOrDefault(args[2],Collections.emptySet()))
                options.add(ROOT+(instrument ? "instrument "+id+" 0" : "select "+id));
        } else if (categories.getOrDefault("note_block",Collections.emptySet()).contains(args[2])) {
            for (int note=0; note<=24; note++)
                options.add(ROOT+"select "+args[2]+" "+Float.toString(pitch(note)));
        }
        int last=Math.max(0,(options.size()-1)/PAGE);
        int page=args.length>3 ? Math.min(last,Math.max(0,Integer.parseInt(args[3]))) : 0;
        output.addAll(options.subList(page*PAGE,Math.min(options.size(),(page+1)*PAGE)));
        if (page>0) output.add(ROOT+step+" "+args[2]+" "+(page-1));
        if (page<last) output.add(ROOT+step+" "+args[2]+" "+(page+1));
        return output;
    }
    private static String category(String path) {
        if (path.startsWith("block.note_block.") || path.startsWith("block.note.") || path.startsWith("note.")) return "note_block";
        if (path.startsWith("ambient.") || path.startsWith("weather.") || path.startsWith("ambience.")) return "ambient_weather";
        if (path.startsWith("block.") || path.startsWith("dig.") || path.startsWith("step.")) return "block";
        if (path.startsWith("entity.") || path.startsWith("player.") || path.startsWith("mob.")) return "entity";
        if (path.startsWith("item.")) return "item";
        if (path.startsWith("music.") || path.startsWith("music_disc.") || path.startsWith("record.") || path.startsWith("records.")) return "music";
        if (path.startsWith("ui.") || path.startsWith("gui.")) return "ui";
        if (path.startsWith("event.") || path.startsWith("particle.")) return "event_particle";
        return "other";
    }
}
