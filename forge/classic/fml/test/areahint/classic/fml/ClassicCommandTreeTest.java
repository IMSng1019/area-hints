package areahint.classic.fml;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.command.arguments.ResourceLocationArgument;

/** 使用本版本游戏自带的 Brigadier 和资源参数解析器枚举真正可执行的路径，不启动游戏。 */
public final class ClassicCommandTreeTest implements ClassicCommandTree.Handler<Boolean> {
    private String[] received;
    private final CommandDispatcher<Boolean> dispatcher=new CommandDispatcher<>();

    public static void main(String[] args) throws Exception { new ClassicCommandTreeTest().verify(args); }

    public boolean allowed(Boolean source,String command) { return source || !command.equals("approval"); }
    public int execute(Boolean source,String[] words) { received=words; return 1; }
    public List<String> suggest(Boolean source,String[] words) {
        if (Arrays.equals(words,new String[]{"rename","select","North","Ci"})) return Collections.singletonList("City");
        return Collections.emptyList();
    }

    private void verify(String[] args) throws Exception {
        new ClassicCommandTree<>(dispatcher,this,ResourceLocationArgument.resourceLocation()).register();
        Set<String> paths=new TreeSet<>();
        collect(dispatcher.getRoot().getChild("areahint"),"",paths);
        for (String expected : Arrays.asList("easyadd altitude custom <> <>","rename select <>","dividearea level <>",
                "replacedescription search <>","replaceareagamemode gui mode <> <> <>","tcp approval <> <>",
                "approval reject <> <> <>","deletehint toggle <>","replacesoundevent select <> <>")) {
            if (!paths.contains(expected)) throw new AssertionError("未导出可执行分支 "+expected);
        }
        if (paths.contains("approval <>") || paths.contains("easyadd <>") || paths.size()<200)
            throw new AssertionError("错误地退化到贪婪参数 "+paths.size());
        for (String cmd : areahint.classic.ClassicCommands.names())
            if (dispatcher.getRoot().getChild("areahint").getChild(cmd)==null) throw new AssertionError("缺少指令 "+cmd);
        call("rename select North  City","rename","select","North  City");
        call("replaceareagamemode gui mode \"minecraft:overworld\" creative 城 北","replaceareagamemode","gui","mode","\"minecraft:overworld\"","creative","城 北");
        call("applyurbanarea select custom:moon North Shore","applyurbanarea","select","custom:moon","North Shore");
        call("easyadd altitude custom -10.5 85","easyadd","altitude","custom","-10.5","85");
        call("easyadd undo","easyadd","undo");
        call("addarea undo","addarea","undo");
        call("crosshairadd","crosshairadd");
        call("crosshairadd undo","crosshairadd","undo");
        call("crosshairadd altitude auto","crosshairadd","altitude","auto");
        call("replacesoundevent select minecraft:block.note_block.harp 0.8","replacesoundevent","select","minecraft:block.note_block.harp","0.8");
        call("titlestyle select mixed","titlestyle","select","mixed");
        call("titlesize select custom:1.25","titlesize","select","custom:1.25");
        call("replacesubtitlesize select custom:1.25","replacesubtitlesize","select","custom:1.25");
        call("replacesubtitlesize select auto","replacesubtitlesize","select","auto");
        call("soundlevel 0.35","soundlevel","0.35");
        call("approval return request1 3 Please  review","approval","return","request1","3","Please  review");
        String input="areahint rename select North Ci";
        List<Suggestion> choices=dispatcher.getCompletionSuggestions(dispatcher.parse(input,true)).get().getList();
        if (choices.stream().noneMatch(s -> s.apply(input).equals("areahint rename select North City"))) throw new AssertionError(choices);
        if (dispatcher.parse("areahint approval list",false).getReader().getRemainingLength()==0) throw new AssertionError("隐藏审批权限");
        System.out.println("Checked "+paths.size()+" executable Brigadier paths");
        if (args.length>0 && "--paths".equals(args[0])) for (String path : paths) System.out.println(path);
    }

    private void call(String input,String... expected) throws Exception {
        received=null;
        dispatcher.execute("areahint "+input,true);
        if (!Arrays.equals(expected,received)) throw new AssertionError(input+" -> "+Arrays.toString(received));
    }

    private static void collect(CommandNode<Boolean> parent,String prefix,Set<String> paths) {
        for (CommandNode<Boolean> child : parent.getChildren()) {
            String name=child instanceof ArgumentCommandNode ? "<>" : child.getName();
            String path=prefix.isEmpty() ? name : prefix+" "+name;
            if (child.getCommand()!=null) paths.add(path);
            collect(child,path,paths);
        }
    }
}
