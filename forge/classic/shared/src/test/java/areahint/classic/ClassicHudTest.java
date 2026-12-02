package areahint.classic;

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
    }

    private static class Trace implements ClassicHud.Painter {
        final List<String> calls = new ArrayList<>();
        int boxes;
        public int width(String text) { return text.length()*6; }
        public int fontHeight() { return 9; }
        public void text(String text,float x,float y,float scale,int color) {
            calls.add(text + ":" + (int)y + ":" + Integer.toHexString(color & 0xffffff));
        }
        public void box(float x,float y,float w,float h,int color) { boxes++; }
    }
}
