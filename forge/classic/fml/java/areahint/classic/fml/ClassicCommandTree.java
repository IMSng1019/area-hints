package areahint.classic.fml;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 1.14/1.16 将每条可执行分支写进同步给客户端的原版指令树。 */
final class ClassicCommandTree<S> {
    interface Handler<S> {
        boolean allowed(S source,String command);
        int execute(S source,String[] words) throws CommandSyntaxException;
        List<String> suggest(S source,String[] words);
    }

    private final Handler<S> handler;
    private final ArgumentType<?> resource;
    private final CommandDispatcher<S> dispatcher;
    ClassicCommandTree(CommandDispatcher<S> dispatcher,Handler<S> handler,ArgumentType<?> resource) {
        this.dispatcher=dispatcher; this.handler=handler; this.resource=resource;
    }

    void register() {
        declare("check udp","|<area>");
        declare("tcp","|<area>|approval <id>|approval <id> <index>");
        declare("firstdimname","<name>");
        declare("firstdimname_skip description","");
        declare("debug","|on|off|status");
        declare("frequency hintrender soundlevel settp","|<value>");
        declare("titlestyle titlesize replacesubtitlesize language","|select <value>|cancel|<value>");
        declare("replacebutton","|confirm|cancel");
        declare("replacesoundevent","|category <category>|category <category> <page>|instrument <sound>|instrument <sound> <page>|select <sound>|select <sound> <pitch>|none|cancel");
        declare("rename","|select <area>|name <name>|surface <surface>|confirm|cancel");
        declare("delete deletesubtitle","|select <area>|confirm|cancel");
        declare("dimensionalityname","|select <area>|name <name>|confirm|cancel");
        declare("dimensionalitycolor recolor replacesubtitlecolor","|select <area>|color <color>|confirm|cancel");
        declare("addsubtitle replacesubtitle","|select <area>|text <text>|color <color>|confirm|cancel");
        declare("addsignature","|select <area>|name <name>|confirm|cancel");
        declare("deletesignature","|select <area>|name <name>|confirm|confirm2|cancel");
        declare("adddescription replacedescription adddimensionalitydescription replacedimensionalitydescription",
                "|search|search <query>|select <area>|text|text <text>|confirm|cancel");
        declare("deletedescription deletedimensionalitydescription","|search|search <query>|select <area>|confirm|confirm2|cancel");
        declare("easyadd addarea crosshairadd","|name <name>|surface <surface>|level <level>|base <area>|continue|undo|finish|"
                +"altitude auto|altitude unlimited|altitude custom|altitude custom <min> <max>|color <color>|save|cancel");
        declare("expandarea shrinkarea","|<area>|select <area>|point <x> <z>|continue|save|cancel");
        declare("dividearea","|select <area>|continue|point <x> <z>|name <name>|surface <surface>|level <value>|base <area>|color <color>|save|cancel");
        declare("addhint","|select <area>|continue|point <x> <z>|submit|cancel|approval <id>|approval <id> <index>");
        declare("deletehint","|select <area>|toggle <index>|submit|cancel|approval <id>|approval <id> <index>");
        declare("sethigh","|<area>|select <area>|custom <area>|custom <min> <max>|unlimited|unlimited <area>|confirm|cancel");
        declare("approval","|list|show <id>|approve <id> <revision>|approve <id> <revision> <comment>|"
                +"return <id> <revision>|return <id> <revision> <comment>|reject <id> <revision>|reject <id> <revision> <comment>|"
                +"edit <id> <revision>|resubmit <id> <revision>|resubmit <id> <revision> <comment>|cancel");
        declare("replaceareagamemode","|select <dimension> <area>|mode <dimension> <mode> <area>|gui|gui select <dimension> <area>|gui mode <dimension> <mode> <area>");
        declare("applyurbanarea","|select <dimension> <area>|gui|gui select <dimension> <area>");
    }

    private void declare(String names,String tails) {
        for (String name : names.split(" ")) {
            LiteralArgumentBuilder<S> node=LiteralArgumentBuilder.<S>literal(name).requires(s -> handler.allowed(s,name));
            for (String tail : tails.split("\\|",-1)) {
                if (tail.isEmpty()) node.executes(ctx -> handler.execute(ctx.getSource(),new String[]{name}));
                else append(node,name,tail.split(" "),0);
            }
            dispatcher.register(LiteralArgumentBuilder.<S>literal("areahint").then(node));
        }
    }

    private void append(ArgumentBuilder<S,?> parent,String name,String[] path,int index) {
        String token=path[index];
        if (!token.startsWith("<")) {
            attach(parent,LiteralArgumentBuilder.<S>literal(token),name,path,index);
            return;
        }
        String key=token.substring(1,token.length()-1);
        if ("dimension".equals(key) || "sound".equals(key)) {
            // 两个参数均使用原版已注册的序列化器，带引号或含冒号、斜杠的标识符都可发送给服务端。
            attach(parent,argument(key,resource,name),name,path,index);
            attach(parent,argument(key+"Quoted",StringArgumentType.string(),name),name,path,index);
            return;
        }
        ArgumentType<?> type;
        switch (key) {
            case "x": case "z": case "min": case "max": case "pitch": type=DoubleArgumentType.doubleArg(); break;
            case "level": type=IntegerArgumentType.integer(1); break;
            case "index": case "revision": case "page": type=IntegerArgumentType.integer(0); break;
            case "mode": case "category": case "id": type=StringArgumentType.word(); break;
            default: type=StringArgumentType.greedyString();
        }
        attach(parent,argument(key,type,name),name,path,index);
    }

    private <T> RequiredArgumentBuilder<S,T> argument(String key,ArgumentType<T> type,String command) {
        return RequiredArgumentBuilder.<S,T>argument(key,type).suggests((ctx,builder) -> {
            // 补全只替换最后一个词，服务端仍接收完整的贪婪名称参数。
            List<String> prefix=new ArrayList<>(Arrays.asList(words(ctx,command,builder.getStart())));
            String tail=builder.getRemaining();
            prefix.addAll(Arrays.asList(tail.split(" ",-1)));
            SuggestionsBuilder part=builder.createOffset(builder.getStart()+tail.lastIndexOf(' ')+1);
            for (String choice : handler.suggest(ctx.getSource(),prefix.toArray(new String[0]))) part.suggest(choice);
            return part.buildFuture();
        });
    }


    private void attach(ArgumentBuilder<S,?> parent,ArgumentBuilder<S,?> child,String name,String[] path,int index) {
        if (index+1==path.length) child.executes(ctx -> handler.execute(ctx.getSource(),words(ctx,name,Integer.MAX_VALUE)));
        else append(child,name,path,index+1);
        parent.then(child);
    }

    private static <S> String[] words(CommandContext<S> ctx,String name,int stop) {
        List<String> result=new ArrayList<>();
        boolean matched=false;
        for (ParsedCommandNode<S> part : ctx.getNodes()) {
            if (part.getRange().getStart()>=stop) break;
            if (!matched) {
                if (!(part.getNode() instanceof LiteralCommandNode) || !part.getNode().getName().equals(name)) continue;
                matched=true;
            }
            result.add(part.getRange().get(ctx.getInput()));
        }
        if (result.isEmpty()) result.add(name);
        return result.toArray(new String[0]);
    }
}
