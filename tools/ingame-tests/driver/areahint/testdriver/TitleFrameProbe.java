package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/** 仅在跳字图册测试实例注册一次，统计整个游戏的 HUD 回调间隔，包含限帧、场景绘制及 GC。 */
final class TitleFrameProbe {
    private static final long[] intervals = new long[2048];
    private static long previous;
    private static int count;
    private static boolean active;

    private TitleFrameProbe() {}

    private static Object callback(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(self);
                    case "equals": return self == args[0];
                    default: return "AreaHintsTestFrame";
                }
            }
            frame(System.nanoTime());
            return null;
        });
    }

    static void install(String loader) throws ReflectiveOperationException {
        // 26.x 走各加载器已有的具名 HUD 注册接口，不替换任何正式绘制回调。
        Class<?> modern;
        try {
            modern = Reflect.type("areahint.render.HudRegistration");
        } catch (ClassNotFoundException olderClient) {
            boolean fabric = loader.equals("fabric");
            String pkg = fabric ? "net.fabricmc.fabric.api.client.rendering.v1." : "areahint." + loader + ".client.";
            Class<?> owner = Reflect.type(pkg + "HudRenderCallback");
            Class<?> event = Reflect.type(fabric ? "net.fabricmc.fabric.api.event.Event" : pkg + "Registration");
            event.getMethod("register", Object.class).invoke(Reflect.field(owner, "EVENT"), callback(owner));
            return;
        }
        for (Method method : modern.getMethods()) {
            Class<?>[] args = method.getParameterTypes();
            if (method.getName().equals("register") && args.length == 2 && args[0] == String.class) {
                method.invoke(null, "test_title_frames", callback(args[1]));
                return;
            }
        }
        throw new NoSuchMethodException(modern.getName() + ".register");
    }

    static synchronized void frame(long now) {
        if (!active) return;
        if (previous != 0 && now > previous && count < intervals.length) intervals[count++] = now - previous;
        previous = now;
    }

    // 只读取 HUD 已绑定的真实快照。禁止调用会推进或删除旧队列项的 frames、advance 等方法。
    static JsonObject sequence() throws ReflectiveOperationException {
        Object manager = Reflect.get(Reflect.type("areahint.AreashintClient"), "getRenderManager");
        Object renderer = Reflect.field(manager, "currentRender");
        Object sequence = Reflect.field(renderer, "sequence");
        JsonObject result = new JsonObject();
        result.addProperty("renderer", renderer.getClass().getSimpleName());
        result.addProperty("mode", String.valueOf(Reflect.field(sequence, "mode")));
        result.addProperty("now", System.nanoTime() / 1000000L);
        JsonArray entries = new JsonArray();
        for (Object clip : (List<?>)Reflect.field(sequence, "clips")) {
            JsonObject state = new JsonObject();
            for (String key : new String[]{"start", "duration", "fadeAt", "fadeMs"})
                state.addProperty(key, (Number)Reflect.field(clip, key));
            for (Object row : (List<?>)Reflect.field(clip, "rows")) {
                Object layer = Reflect.field(row, "layer");
                if (!"CURRENT".equals(String.valueOf(Reflect.field(layer, "source")))) continue;
                StringBuilder text = new StringBuilder();
                for (Object part : (List<?>)Reflect.field(row, "parts")) text.append(Reflect.field(part, "text"));
                state.addProperty("current", text.toString());
            }
            entries.add(state);
        }
        result.add("entries", entries);
        return result;
    }

    // 只统计槽内实际存活的纹理包装对象，不据此推断显卡驱动回收显存的时间。
    static JsonObject atlas(Object[] slots) {
        int n = slots.length / 2;
        int hud = 0, preview = 0;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) continue;
            for (int j = 0; j < i; j++) {
                if (slots[j] == slots[i]) throw new IllegalStateException("图集混用槽位 " + i + " / " + j);
            }
            if (i < n) hud++;
            else preview++;
        }
        JsonObject result = new JsonObject();
        result.addProperty("capacityPerCanvas", n);
        result.addProperty("hud", hud);
        result.addProperty("preview", preview);
        return result;
    }

    static synchronized JsonObject sample(boolean start) {
        // 不触发 GC。堆快照是此时整个客户端的已用字节数，并非某一套工程的独占量。
        Runtime runtime = Runtime.getRuntime();
        JsonObject values = new JsonObject();
        values.addProperty("usedBytes", runtime.totalMemory() - runtime.freeMemory());
        values.addProperty("committedBytes", runtime.totalMemory());
        values.addProperty("maxBytes", runtime.maxMemory());
        if (!start) {
            JsonArray samples = new JsonArray();
            for (int i = 0; i < count; i++) samples.add(new JsonPrimitive(intervals[i]));
            values.add("intervalsNs", samples);
            values.addProperty("atCapacity", count == intervals.length);
        }
        count = 0;
        previous = 0;
        active = start;
        return values;
    }
}
