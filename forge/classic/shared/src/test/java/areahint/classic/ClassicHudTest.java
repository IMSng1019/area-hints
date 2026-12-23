package areahint.classic;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleDraft;
import areahint.titleeditor.TitleTiming;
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
            ClassicHud preview = hud.snapshot();
            for (int tick : new int[]{70,110,113,116,70}) {
                Trace actual = new Trace(), expected = new Trace();
                hud.render(actual,480,240,now+tick*50_000_000L,false);
                preview.draw(expected,480,240,active.getTitleSize(),active.getSubtitleSize(),
                        false,timing.at(tick*50L),tick*50L);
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
            hud.snapshot().draw(dimension,480,240,"small","auto",false,timing.at(1000),1000);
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
        int boxes, alpha;
        public int width(String text) { return text.length()*6; }
        public int fontHeight() { return 9; }
        public void text(String text,float x,float y,float scale,int color) {
            alpha = color >>> 24;
            calls.add(text + ":" + (int)y + ":" + Integer.toHexString(color & 0xffffff));
        }
        public void box(float x,float y,float w,float h,int color) { boxes++; }
    }
}
