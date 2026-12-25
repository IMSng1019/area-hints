package areahint.classic;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAudio;
import areahint.titleeditor.TitleDraft;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSound;
import areahint.titleeditor.TitleTiming;
import areahint.titleeditor.TitleUnits;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 在三个逻辑分辨率下直接收集实际绘制调用，覆盖标题、分行、父域颜色与声音身份。 */
final class ClassicHudTest {
    static void run() throws IOException {
        ClassicEditor editor = new ClassicEditor();
        String vertices = "\"vertices\":[{\"x\":0,\"z\":0},{\"x\":30,\"z\":0},{\"x\":0,\"z\":30}]";
        String root = "{\"level\":1,\"name\":\"Root\",\"color\":\"#123456\"," + vertices + "}";
        String child = "{\"level\":2,\"name\":\"Child\",\"base-name\":\"Root\",\"color\":\"#654321\","
                + "\"surfacename\":\"Street\",\"subtitle\":\"North/nSouth\",\"subtitlecolor\":\"#aa00ff\"," + vertices + "}";
        editor.load("minecraft:overworld", "[" + root + "," + child + "]");
        ClassicHud hud = new ClassicHud();
        ClassicClientSettings.apply(new String[]{"titlestyle","full"});
        ClassicClientSettings.apply(new String[]{"titlesize","medium"});
        ClassicClientSettings.apply(new String[]{"replacesubtitlesize","small"});
        long now = 1_000_000_000L;
        if (!hud.update(editor,"Child","Wilderness","#abcdef",now)) throw new AssertionError("首次身份");
        if (hud.update(editor,"Child","Wilderness","#abcdef",now)) throw new AssertionError("同域反复播放");
        if (!"Root·Street".equals(hud.title())) throw new AssertionError("完整路径：" + hud.title());
        for (int height : new int[]{240,360,540}) {
            Trace trace = new Trace();
            hud.render(trace, height*2, height, now+1_000_000_000L, true);
            int y = height/4;
            if (!trace.calls.equals(Arrays.asList("Root:"+y+":123456","·:"+y+":ffffff","Street:"+y+":654321",
                    "North:"+(y+18)+":aa00ff","South:"+(y+29)+":aa00ff")))
                throw new AssertionError("标题位置、颜色或副字幕间距：" + trace.calls);
            if (trace.boxes!=3) throw new AssertionError("CPU 模式的每一行都有背景");
            trace.calls.clear();
            hud.render(trace,height*2,height,now+3_801_000_000L,false);
            if (!trace.calls.isEmpty()) throw new AssertionError("淡出后有残留");
        }
        ClassicClientSettings.apply(new String[]{"titlestyle","simple"});
        if (hud.update(editor,"Child","Wilderness","#abcdef",now) || !"Street".equals(hud.title()))
            throw new AssertionError("更改样式时重新排版且不重播音效");
        if (!hud.update(editor,null,"Wilderness","#abcdef",now) || !"Wilderness".equals(hud.title()))
            throw new AssertionError("离开域名");
        ClassicClientSettings.apply(new String[]{"titlesize","extra_small"});
        ClassicClientSettings.apply(new String[]{"replacesubtitlesize","auto"});
        if (ClassicClientSettings.scale(true)!=0.8f) throw new AssertionError("最小字号的自动副字幕");
        ClassicClientSettings.apply(new String[]{"titlesize","custom:2.2"});
        if (Math.abs(ClassicClientSettings.scale(true)-1.76f)>.001f) throw new AssertionError("自定义字号的自动副字幕");
        titleEditor(editor);
        parentReturnTitles(vertices, root, child);
        layeredVisits(vertices);
        continuousTitles(vertices);
        formattedText(vertices);
        timedSound(root,child);
    }

    // 用原生事件回调记录触发和停止，测试不依赖声卡、游戏资源或墙上时间。
    private static void timedSound(String root,String child) throws IOException {
        ConfigData original=ClassicClientSettings.get().copy();
        ClassicHud hud=new ClassicHud();
        List<Float> plays=new ArrayList<>();
        int[] stops={0};
        TitleSound sound=new TitleSound(java.nio.file.Paths.get("."),(namespace,path) -> null,(id,level,pitch) -> {
            plays.add(level);
            return () -> stops[0]++;
        });
        hud.audio(sound,() -> 1);
        try {
            ClassicSounds.catalog(sound,Arrays.asList("minecraft:note.harp","minecraft:block.note.harp",
                    "minecraft:block.note_block.harp","minecraft:ui.button.click"));
            long notes=sound.assets().stream().filter(item -> item.note>=0).count();
            if (notes!=75 || sound.assets().get(0).pitch!=.5f || sound.assets().get(24).pitch!=2)
                throw new AssertionError("三种事件名未映射为完整音阶");
            ClassicEditor editor=new ClassicEditor();
            editor.load("minecraft:overworld","["+root+","+child+"]");
            ConfigData active=original.copy();
            active.setSoundLevel(1);
            active.setSoundEvent("minecraft:ui.button.click");
            active.setTitleProjectId(java.util.UUID.randomUUID().toString());
            active.setTitleProjectName("未命名方案");
            active.setTitleFontId("公共.ttf");
            active.setTitleImages(Arrays.asList("花饰.png"));
            TitleProject project=new TitleProject(TitleTiming.DEFAULT);
            TitleAudio.Track track=new TitleAudio.Track();
            project.styles.get(0).audio.add(track);
            track.volume=.5f;
            TitleAudio.Clip clip=new TitleAudio.Clip("minecraft:note.harp",1000);
            clip.volume=.5f;
            track.clips.add(clip);
            TitleAudio.Clip second=clip.copy();
            second.time.offsetMs=500;
            track.clips.add(second);
            active.setTitleProject(project);
            ClassicClientSettings.save(active);
            long now=1_000_000_000L;
            if (!hud.update(editor,"Root","Wilderness","#ffffff",now) || !hud.customSound()
                    || hud.update(editor,"Root","Wilderness","#ffffff",now+1)) throw new AssertionError("提示音接管错误");
            hud.render(new Trace(),640,360,now+20_000_000L,false);
            hud.pause(true,now+200_000_000L);
            hud.due(now+2_000_000_000L);
            if (!plays.equals(Arrays.asList(.25f)) || stops[0]!=1) throw new AssertionError("暂停时仍有声音");
            ClassicClientSettings.apply(new String[]{"soundlevel","0.5"});
            hud.pause(false,now+3_000_000_000L);
            hud.due(now+3_300_000_000L);
            if (!plays.equals(Arrays.asList(.25f,.125f))) throw new AssertionError("恢复后的时钟或相对音量失配 "+plays);
            ClassicClientSettings.apply(new String[]{"replacesoundevent","none"});
            hud.due(now+3_400_000_000L);
            if (stops[0]!=2 || ClassicClientSettings.get().customTitleSound()
                    || !ClassicClientSettings.get().getTitleProject().hasCustomSound()) throw new AssertionError("旧指令破坏工程");
            ConfigData changed=ClassicClientSettings.get();
            if (!active.getTitleProjectId().equals(changed.getTitleProjectId())
                    || !active.getTitleProjectName().equals(changed.getTitleProjectName())
                    || !active.getTitleFontId().equals(changed.getTitleFontId())
                    || !active.getTitleImages().equals(changed.getTitleImages())) throw new AssertionError("旧指令丢失工程引用");
            if (!hud.update(editor,"Child","Wilderness","#ffffff",now+4_000_000_000L) || hud.customSound())
                throw new AssertionError("切回原提示音后仍使用多轨");
            ClassicClientSettings.save(active);
            hud.clear();
            hud.update(editor,"Root","Wilderness","#ffffff",now+5_000_000_000L);
            hud.clear();
            if (plays.size()!=3 || stops[0]!=3) throw new AssertionError("断线未释放声音");
            hud.update(editor,"Root","Wilderness","#ffffff",now+6_000_000_000L);
            hud.projectApplied();
            if (hud.update(editor,"Root","Wilderness","#ffffff",now+6_100_000_000L)
                    || plays.size()!=4 || stops[0]!=4) throw new AssertionError("切换工程重复触发或遗留音轨");

            // 只有完整工程接管旧提示，宿主收到 customSound 后不得在入队瞬间额外响一次。
            hud.clear();
            project.legacySound=true;
            project.mode=TitleProject.Mode.QUEUE;
            active.setTitleProject(project);
            ClassicClientSettings.save(active);
            long first=now+7_000_000_000L;
            if (!hud.update(editor,"Root","Wilderness","#ffffff",first) || !hud.customSound()
                    || !hud.update(editor,"Child","Wilderness","#ffffff",first+100_000_000L) || !hud.customSound())
                throw new AssertionError("旧提示未接管");
            hud.due(first+3_799_000_000L);
            if (plays.size()!=5 || plays.get(4)!=1 || stops[0]!=5) throw new AssertionError("旧提示提前响起");
            hud.due(first+3_800_000_000L);
            hud.due(first+3_801_000_000L);
            hud.clear();
            if (plays.size()!=6 || stops[0]!=6) throw new AssertionError("旧提示出队未响或重播");
        } finally {
            hud.clear();
            ClassicClientSettings.save(original);
            if (!original.getTitleProjectId().equals(ClassicClientSettings.get().getTitleProjectId())
                    || !original.getTitleProjectName().equals(ClassicClientSettings.get().getTitleProjectName())
                    || !original.getTitleFontId().equals(ClassicClientSettings.get().getTitleFontId())
                    || !original.getTitleImages().equals(ClassicClientSettings.get().getTitleImages()))
                throw new AssertionError("恢复旧方案残留工程引用");
        }
    }

    // 直接核验经典版渲染接口的字素、颜色与缺字回退，测试不依赖游戏或显卡。
    private static void formattedText(String vertices) throws IOException {
        ConfigData original = ClassicClientSettings.get().copy();
        try {
            ClassicEditor editor = new ClassicEditor();
            String accent = "e\u0301", emoji = new String(Character.toChars(0x1f44b));
            String path = "{\"level\":1,\"name\":\"Root\",\"surfacename\":\"§c" + accent + "§r" + emoji
                    + "\",\"color\":\"FLASH_RAINBOW_CHAR\",\"subtitle\":\"甲/n乙\",\"subtitlecolor\":\"#125634\","
                    + vertices + "}";
            editor.load("minecraft:overworld","[" + path + "]");
            TitleProject project = new TitleProject(TitleTiming.DEFAULT);
            Layer main = project.styles.get(0).layers.get(0);
            main.clips.get(0).animation.units.target = TitleUnits.Target.CHARACTER;
            main.format.font = "minecraft";
            main.format.shadow = false;
            project.styles.get(0).layers.get(1).format.font = "Missing.ttf";
            ConfigData active = original.copy();
            active.setTitleProject(project);
            ClassicClientSettings.save(active);
            ClassicHud hud = new ClassicHud();
            long now = 1_000_000_000L;
            hud.update(editor,"Root","Wilderness","#ffffff",now);
            TitleEditorPanel panel = new TitleEditorPanel(active,"Minecraft",true,key -> key);
            panel.liveContext(hud.context());
            for (int height : new int[]{240,360,540}) {
                Trace actual = new Trace(), preview = new Trace();
                hud.render(actual,height*2,height,now+1_000_000_000L,false);
                new ClassicHud().drawSequence(preview,height*2,height,active.getTitleSize(),
                        active.getSubtitleSize(),false,panel.frames(1000));
                if (!actual.calls.equals(preview.calls) || !actual.text.equals(Arrays.asList(accent,emoji,"甲","乙")))
                    throw new AssertionError("字素或预览与实播不符：" + actual.calls);
                String rainbow = Integer.toHexString(ClassicClientSettings.rgb("FLASH_RAINBOW_CHAR",1000,1));
                if (!actual.calls.get(0).endsWith(":ff5555") || !actual.calls.get(1).endsWith(":" + rainbow)
                        || !actual.calls.get(2).endsWith(":125634") || actual.plain != 2)
                    throw new AssertionError("格式码、闪烁色索引或阴影错误：" + actual.calls);
            }
        } finally {
            ClassicClientSettings.save(original);
        }
    }

    private static void layeredVisits(String vertices) throws IOException {
        ConfigData original = ClassicClientSettings.get().copy();
        try {
            String areas = "[{\"level\":1,\"name\":\"望川郡\"," + vertices
                    + "},{\"level\":2,\"name\":\"白鹭渡\",\"base-name\":\"望川郡\"," + vertices
                    + "},{\"level\":3,\"name\":\"旧码头\",\"base-name\":\"白鹭渡\",\"subtitle\":\"不应借用\"," + vertices
                    + "},{\"level\":4,\"name\":\"门一\",\"surfacename\":\"北门\",\"base-name\":\"旧码头\","
                    + "\"subtitle\":\"往来皆是客\",\"subtitlecolor\":\"#aa77ff\"," + vertices
                    + "},{\"level\":4,\"name\":\"门二\",\"surfacename\":\"北门\",\"base-name\":\"旧码头\"," + vertices + "}]";
            ClassicEditor editor = new ClassicEditor();
            editor.load("minecraft:overworld",areas);
            TitleProject project = new TitleProject(TitleTiming.DEFAULT);
            TitleProject.Style first = new TitleProject.Style();
            first.layers.get(0).source = Source.CURRENT;
            first.layers.get(1).decoration = true;
            Layer up = new Layer(Source.UP);
            up.n = 2;
            first.layers.add(0,up);
            first.layers.add(new Layer(Source.LEVEL));
            project.styles.add(first);
            TitleProject.Rule rule = new TitleProject.Rule();
            rule.level = 4;
            rule.style = 1;
            rule.visit = TitleProject.Visit.FIRST;
            project.rules.add(rule);
            ConfigData active = original.copy();
            active.setTitleStyle("simple");
            active.setHideParentTitleOnReturn(true);
            active.setTitleProject(project);
            ClassicClientSettings.save(active);
            ClassicHud hud = new ClassicHud();
            long now = 1_000_000_000L;
            Trace entry = enter(hud,editor,"门一",now,"白鹭渡","北门","往来皆是客","望川郡");
            if (entry.boxes != 1 || !entry.calls.get(2).endsWith(":aa77ff")) throw new AssertionError("副字幕装饰与颜色");
            TitleEditorPanel panel = new TitleEditorPanel(active,"Minecraft",true,key -> key);
            panel.liveContext(hud.context());
            Trace preview = new Trace();
            new ClassicHud().drawSequence(preview,640,360,active.getTitleSize(),active.getSubtitleSize(),false,panel.frames(1000));
            if (!preview.calls.equals(entry.calls) || preview.boxes != entry.boxes) throw new AssertionError("四级首访预览不一致");
            editor.load("minecraft:overworld",areas);
            if (hud.update(editor,"门一","旷野","#123456",now+1)) throw new AssertionError("数据重载重复播音");
            if (enter(hud,editor,"门二",now+=2_000_000_000L,"白鹭渡","北门","望川郡").boxes != 0)
                throw new AssertionError("无副字幕时仍绘制装饰");
            enter(hud,editor,"旧码头",now+=2_000_000_000L);
            hud.clearDisplay();
            editor.load("minecraft:the_nether",areas);
            enter(hud,editor,"门一",now+=2_000_000_000L,"白鹭渡","北门","往来皆是客","望川郡");
            hud.clearDisplay();
            editor.load("minecraft:overworld",areas);
            enter(hud,editor,"门一",now+=2_000_000_000L,"北门","往来皆是客");
            hud.clearDisplay();
            if (hud.update(editor,"门一","旷野","#123456",now+1) || hud.started() != 0) throw new AssertionError("原地重载补播");
            hud.leaveDimension();
            hud.clearDisplay();
            enter(hud,editor,"门一",now+=2_000_000_000L,"北门","往来皆是客");
            hud.clear();
            enter(hud,editor,"门一",now+=2_000_000_000L,"白鹭渡","北门","往来皆是客","望川郡");

            ClassicClientSettings.apply(new String[]{"titlesize","large"});
            if (!ClassicClientSettings.get().isCustomTitleStyle()) throw new AssertionError("字号指令覆盖自定义排版");
            ClassicClientSettings.apply(new String[]{"titlestyle","full"});
            ConfigData legacy = ClassicClientSettings.get();
            if (legacy.isCustomTitleStyle() || !legacy.getTitleProject().hasCustomLayout()) throw new AssertionError("旧指令未保留方案");
            hud.clear();
            enter(hud,editor,"门一",now+2_000_000_000L,"望川郡","·","白鹭渡","·","旧码头","·","北门","往来皆是客");
        } finally {
            ClassicClientSettings.save(original);
        }
    }

    // 在六级实际检测结果与另一分支间快速切换，用平台最终绘制调用核验五种模式。
    private static void continuousTitles(String vertices) throws IOException {
        ConfigData original = ClassicClientSettings.get().copy();
        try {
            StringBuilder data = new StringBuilder("[");
            for (int n=1; n<=6; n++) {
                data.append("{\"name\":\"层").append(n).append("\",\"level\":").append(n).append(',');
                if (n>1) data.append("\"base-name\":\"层").append(n-1).append("\",");
                else data.append("\"altitude\":{\"max\":70},");
                data.append(vertices).append("},");
            }
            data.append("{\"name\":\"另一区\",\"level\":1,\"altitude\":{\"min\":71},").append(vertices).append("}]");
            ClassicEditor editor = new ClassicEditor();
            editor.load("minecraft:overworld",data.toString());
            String leaf = editor.areaNameAt(3,70,3);
            String other = editor.areaNameAt(3,71,3);
            if (!"层6".equals(leaf)) throw new AssertionError("六级检测失败");
            for (TitleProject.Mode mode : TitleProject.Mode.values()) {
                TitleProject project = new TitleProject(TitleTiming.DEFAULT);
                project.mode = mode;
                List<Layer> layers = project.styles.get(0).layers;
                Layer up = new Layer(Source.UP), at = new Layer(Source.LEVEL);
                up.n = 4;
                at.n = 5;
                layers.add(0,up);
                layers.add(1,at);
                layers.get(2).source = Source.CURRENT;
                ConfigData next = original.copy();
                next.setTitleProject(project);
                ClassicClientSettings.save(next);
                ClassicHud hud = new ClassicHud();
                enter(hud,editor,leaf,1_000_000_000L,"层2","层5","层6");
                if (!hud.update(editor,other,"旷野","#123456",2_000_000_000L)) throw new AssertionError("切换失败");
                Trace trace = new Trace();
                hud.render(trace,640,360,2_100_000_000L,false);
                List<String> expected;
                if (mode == TitleProject.Mode.CROSSFADE || mode == TitleProject.Mode.PARALLEL) {
                    expected = Arrays.asList("层2","层5","层6","另一区");
                } else if (mode == TitleProject.Mode.QUEUE) {
                    expected = Arrays.asList("层2","层5","层6");
                    Trace queued = new Trace();
                    hud.render(queued,640,360,5_800_000_000L,false);
                    if (!queued.text.equals(Arrays.asList("另一区"))) throw new AssertionError("队列未衔接下一段");
                } else {
                    expected = Arrays.asList("另一区");
                    if ((trace.alpha == 255) != (mode == TitleProject.Mode.TEXT)) throw new AssertionError("替换模式时钟错误");
                }
                if (!expected.equals(trace.text)) throw new AssertionError(mode+" "+trace.calls);
                // 再次应用静音工程后，新到达的域名不应与修改前的队列或并行层混播。
                if (mode == TitleProject.Mode.PARALLEL) {
                    layers.remove(0);
                    next.setTitleProject(project);
                    ClassicClientSettings.save(next);
                    enter(hud,editor,leaf,2_200_000_000L,"层5","层6");
                    hud.due(7_000_000_000L);
                    if (cached(hud, "sequenceConfig") != null) throw new AssertionError("静音播放结束后仍持有设置快照");
                }
            }
        } finally {
            ClassicClientSettings.save(original);
        }
    }

    private static Trace enter(ClassicHud hud,ClassicEditor editor,String name,long now,String... expected) {
        if (!hud.update(editor,name,"旷野","#123456",now)) throw new AssertionError("漏掉真实切换 " + name);
        Trace trace = new Trace();
        hud.render(trace,640,360,now+1_000_000_000L,false);
        if (!trace.text.equals(Arrays.asList(expected))) throw new AssertionError("域名图层不符 " + trace.calls);
        return trace;
    }

    // 直接核验缓存引用，避免依赖垃圾回收时机。
    private static Object cached(ClassicHud hud, String name) {
        try {
            java.lang.reflect.Field field = ClassicHud.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(hud);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void titleEditor(ClassicEditor editor) throws IOException {
        ConfigData original = ClassicClientSettings.get().copy();
        try {
            ClassicHud hud = new ClassicHud();
            long now = 1_000_000_000L;
            hud.update(editor,"Root","Wilderness","#ffffff",now);
            TitleDraft draft = new TitleDraft(original);
            draft.size(false,"medium");
            draft.size(true,"small");
            draft.timing(new TitleTiming(500,5000,300));
            ConfigData applied = original.copy();
            draft.mergeInto(applied);
            ClassicClientSettings.save(applied);
            Trace before = new Trace();
            hud.render(before,480,240,now+4_000_000_000L,false);
            if (!before.calls.isEmpty()) throw new AssertionError("应用改变了上一次触发的时长");

            ClassicClientSettings.apply(new String[]{"titlesize","medium_large"});
            ConfigData active = ClassicClientSettings.get();
            TitleTiming timing = active.getTitleProject().timing();
            if (timing.totalMs()!=5800) throw new AssertionError("旧指令覆盖工程时长");
            now += 5_000_000_000L;
            if (!hud.update(editor,"Child","Wilderness","#ffffff",now)) throw new AssertionError("新触发丢失");
            ClassicHud preview = new ClassicHud();
            TitleEditorPanel panel = new TitleEditorPanel(active,"Minecraft",true,key -> key);
            panel.liveContext(hud.context());
            for (int tick : new int[]{70,110,113,116,70}) {
                Trace actual = new Trace(), expected = new Trace();
                hud.render(actual,480,240,now+tick*50_000_000L,false);
                preview.drawSequence(expected,480,240,active.getTitleSize(),active.getSubtitleSize(),
                        false,panel.frames(tick*50L));
                if (cached(preview, "wrapFont") == expected) throw new AssertionError("分行缓存持有编辑器画笔");
                if (!actual.calls.equals(expected.calls) || actual.alpha!=expected.alpha)
                    throw new AssertionError("第 "+tick+" 刻预览与实播不同");
                if (tick==116) {
                    if (!actual.calls.isEmpty()) throw new AssertionError("跳字退场后仍显示");
                } else if (actual.calls.size()!=3 || !actual.calls.get(1).startsWith(tick==113 ? "North:80:" : "North:82:")
                        || actual.alpha!=(tick==113 ? 223 : 255)) throw new AssertionError("跳字时长、位置或字号错误 "+actual.calls);
            }
            if (hud.started()!=now || hud.update(editor,"Child","Wilderness","#ffffff",now+7_000_000_000L))
                throw new AssertionError("预览重复触发真实跳字或提示音");
            hud.update(editor,null,"Wilderness","#ffffff",now+8_000_000_000L);
            Trace dimension = new Trace();
            panel.liveContext(hud.context());
            preview.drawSequence(dimension,480,240,"small","auto",false,panel.frames(1000));
            if (!dimension.calls.equals(Arrays.asList("Wilderness:60:ffffff"))) throw new AssertionError("维度预览补入了副字幕");
            hud.fromPacket("Town","#ffffff","　/n　","#123456",now);
            Trace blank = new Trace();
            hud.render(blank,480,240,now+1_000_000_000L,true);
            if (blank.boxes!=1 || blank.calls.size()!=1) throw new AssertionError("空白副字幕残留了背景或文字");
            draft.resetTiming();
            draft.mergeInto(applied);
            ClassicClientSettings.save(applied);
            if (ClassicClientSettings.get().getTitleProject()!=null) throw new AssertionError("重置后旧工程仍在");
        } finally {
            ClassicClientSettings.save(original);
        }
    }

    private static void parentReturnTitles(String vertices, String root, String child) throws IOException {
        ConfigData original = ClassicClientSettings.get().copy();
        try {
            ConfigData settings = original.copy();
            settings.setHideParentTitleOnReturn(true);
            ClassicClientSettings.save(settings);

            String leaf = "{\"level\":3,\"name\":\"Leaf\",\"base-name\":\"Child\"," + vertices + "}";
            String other = "{\"level\":1,\"name\":\"Other\",\"surfacename\":\"Street\"," + vertices + "}";
            String areas = "[" + root + "," + child + "," + leaf + "," + other + "]";
            ClassicEditor editor = new ClassicEditor();
            editor.load("minecraft:overworld", areas);
            ClassicHud hud = new ClassicHud();
            long now = 1_000_000_000L;
            expectTitle(hud, editor, null, "Wilderness", now++);
            expectTitle(hud, editor, "Child", "Street", now++);
            expectTitle(hud, editor, "Leaf", "Leaf", now++);
            expectTitle(hud, editor, "Child", "", now++);
            editor.load("minecraft:overworld", areas);
            if (hud.update(editor, "Child", "Wilderness", "#ffffff", now++) || hud.started() != 0)
                throw new AssertionError("重读同一域名时补播了已隐藏的标题");
            if (!"Street".equals(hud.title())) throw new AssertionError("调试信息应能读取当前域名");
            expectTitle(hud, editor, "Leaf", "Leaf", now++);
            expectTitle(hud, editor, "Root", "", now++);
            expectTitle(hud, editor, "Other", "Street", now++);
            expectTitle(hud, editor, null, "", now++);
            expectTitle(hud, editor, "Child", "Street", now++);
            expectTitle(hud, editor, "Other", "Street", now++);
            editor.load("minecraft:the_nether", areas);
            expectTitle(hud, editor, "Other", "Street", now);
            if (hud.started() != now) throw new AssertionError("跨维度的同名标题应重新播放");
            editor.load("minecraft:the_end", areas);
            expectTitle(hud, editor, null, "Wilderness", ++now);
            hud.clear();
            expectTitle(hud, editor, "Root", "Root", ++now);
            teleportAcrossBranches(vertices, root);
        } finally {
            ClassicClientSettings.save(original);
        }
    }

    private static void teleportAcrossBranches(String vertices, String root) throws IOException {
        String east = "{\"name\":\"East\",\"level\":2,\"base-name\":\"Root\",\"altitude\":{\"max\":69}," + vertices + "}";
        String west = "{\"name\":\"West\",\"level\":2,\"base-name\":\"Root\",\"altitude\":{\"min\":70},"
                + "\"surfacename\":\"Station\"," + vertices + "}";
        String platform = "{\"name\":\"Platform\",\"level\":3,\"base-name\":\"East\",\"altitude\":{\"max\":59},"
                + "\"surfacename\":\"Station\"," + vertices + "}";
        ClassicEditor editor = new ClassicEditor();
        editor.load("minecraft:overworld", "[" + root + "," + east + "," + west + "," + platform + "]");
        String origin = editor.areaNameAt(3, 55, 3);
        String parent = editor.areaNameAt(3, 65, 3);
        String otherBranch = editor.areaNameAt(3, 75, 3);

        ClassicHud hud = new ClassicHud();
        long start = 1_000_000_000L;
        long arrival = start + 5_000_000_000L;
        ClassicClientSettings.apply(new String[]{"titlestyle", "full"});
        expectTitle(hud, editor, origin, "Root·East·Station", start);
        expectTitle(hud, editor, otherBranch, "Root·Station", arrival);
        expectTitle(hud, editor, origin, "Root·East·Station", arrival + 1);
        expectTitle(hud, editor, parent, "", arrival + 2);

        // 简洁样式下两处的联合域名完全相同，跨分支到达后仍沿用原动画的起点。
        hud.clear();
        ClassicClientSettings.apply(new String[]{"titlestyle", "simple"});
        expectTitle(hud, editor, origin, "Station", start);
        if (!hud.update(editor, otherBranch, "Wilderness", "#ffffff", arrival) || hud.started() != start)
            throw new AssertionError("跨分支 TP 应记录域名切换，并沿用相同标题的去重行为");

        // 应用纯时长工程后，切换同名联合域名仍应触发一次。
        ConfigData timed = ClassicClientSettings.get().copy();
        timed.setTitleProject(new TitleProject(TitleTiming.DEFAULT));
        ClassicClientSettings.save(timed);
        hud.clear();
        expectTitle(hud,editor,origin,"Station",start);
        expectTitle(hud,editor,otherBranch,"Station",arrival);
        if (hud.started() != arrival) throw new AssertionError("纯时长工程吞掉同名跳字");
    }

    private static void expectTitle(ClassicHud hud, ClassicEditor editor, String area, String expected, long now) {
        if (!hud.update(editor, area, "Wilderness", "#ffffff", now))
            throw new AssertionError("域名切换应继续通知日志和音效：" + area);
        Trace trace = new Trace();
        hud.render(trace, 640, 360, now + 1_000_000_000L, false);
        if (expected.isEmpty() != trace.calls.isEmpty() || (!expected.isEmpty() && !expected.equals(hud.title())))
            throw new AssertionError("进入 " + area + " 时标题应为「" + expected + "」，实际为「" + hud.title() + "」");
    }

    private static class Trace implements ClassicHud.Painter {
        final List<String> calls = new ArrayList<>();
        final List<String> text = new ArrayList<>();
        int boxes, alpha, plain;
        public int width(String text) { return text.length()*6; }
        public int fontHeight() { return 9; }
        @Override public void glyph(String text,float x,float y,float scale,int argb,boolean shadow) {
            if (!shadow) plain++;
            text(text,x,y,scale,argb);
        }
        public void text(String text,float x,float y,float scale,int color) {
            this.text.add(text);
            alpha = color >>> 24;
            calls.add(text + ":" + (int)y + ":" + Integer.toHexString(color & 0xffffff));
        }
        public void box(float x,float y,float w,float h,int color) { boxes++; }
    }
}
