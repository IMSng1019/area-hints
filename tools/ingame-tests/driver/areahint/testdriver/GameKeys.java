package areahint.testdriver;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** 测试输入送到当前客户端的按键绑定或当前屏幕，按需模拟键盘自动连发。 */
final class GameKeys {
    private static final Map<Integer, Boolean> legacyHeld = new HashMap<>();
    private static final Map<String, HeldKey> held = new HashMap<>();

    private static final class HeldKey {
        final Object binding;
        final Object key;
        final int code;
        boolean repeat;
        int heldTicks;
        int repeats;

        HeldKey(Object binding) throws ReflectiveOperationException {
            this.binding = binding;
            Object configured;
            try {
                configured = Reflect.field(binding, "boundKey", "key", "field_1655", "f_90816_", "field_74512_d");
            } catch (NoSuchFieldException old) {
                configured = Reflect.get(binding, "getKeyCode", "func_151463_i");
            }
            key = configured;
            code = key instanceof Number ? ((Number) key).intValue()
                    : ((Number) Reflect.get(key, "getCode", "getValue", "method_1444", "m_84873_", "func_197937_c")).intValue();
        }

        void queuePress() throws ReflectiveOperationException {
            Reflect.call(binding.getClass(), new String[]{"onKeyPressed", "click", "onTick", "method_1420", "m_90835_", "func_197981_a", "func_74507_a"}, key);
        }

        void setDown(boolean down) throws ReflectiveOperationException {
            // 经典 Forge 同时读取 LWJGL2 的进程内键盘缓冲，保留到对应的松开事件。
            if (key instanceof Number) {
                legacyHeld.put(code, down);
                pollClassic();
            }
            try {
                Reflect.call(binding, new String[]{"setPressed", "setDown", "method_23481", "m_7249_", "func_225593_a_"}, down);
            } catch (NoSuchMethodException classic) {
                // 1.14 的静态分派接收 InputMappings.Input，LWJGL2 各版使用整数键码。
                Reflect.call(binding.getClass(), new String[]{"setKeyBindState", "func_197980_a", "func_74510_a"}, key, down);
                if (!down) Reflect.set(binding, false, "pressed", "field_74513_e");
            }
        }
    }

    private GameKeys() {}

    private static Object mapping(Object mc, String name) throws ReflectiveOperationException {
        if ("bound".equals(name)) {
            try {
                return Reflect.get(Reflect.type("areahint.keyhandler.UnifiedKeyHandler"), "getRecordKeyBinding");
            } catch (ClassNotFoundException classic) {
                return Reflect.field(Reflect.type("areahint.classic.LegacyClientEvents", "areahint.classic.fml.ClientEditor"), "RECORD");
            }
        }
        Object options = Reflect.field(mc, "options", "gameSettings", "field_1690", "f_91066_", "field_71474_y");
        switch (name) {
            case "forward": return Reflect.field(options, "forwardKey", "keyUp", "keyBindForward", "field_1894", "f_92085_", "field_74351_w");
            case "back": return Reflect.field(options, "backKey", "keyDown", "keyBindBack", "field_1881", "f_92087_", "field_74368_y");
            case "left": return Reflect.field(options, "leftKey", "keyLeft", "keyBindLeft", "field_1913", "f_92086_", "field_74370_x");
            case "right": return Reflect.field(options, "rightKey", "keyRight", "keyBindRight", "field_1849", "f_92088_", "field_74366_z");
            case "jump": return Reflect.field(options, "jumpKey", "keyJump", "keyBindJump", "field_1903", "f_92089_", "field_74314_A");
            case "sprint": return Reflect.field(options, "sprintKey", "keySprint", "keyBindSprint", "field_1867", "f_92091_", "field_151444_V");
            default: throw new IllegalArgumentException("未知测试键 " + name);
        }
    }

    static void repeatHeld(Object mc) throws ReflectiveOperationException {
        for (HeldKey input : held.values()) {
            // 首次按下计为第 1 刻，从第 6 刻开始连发，面板打开后停止向游戏内排队。
            if (input.repeat && ++input.heldTicks >= 5 && GameClient.screen(mc) == null) {
                input.queuePress();
                input.repeats++;
            }
        }
    }

    static Object apply(Object mc, String name, boolean down, boolean repeat) throws ReflectiveOperationException {
        HeldKey input = held.get(name);
        if (input == null) input = new HeldKey(mapping(mc, name));
        Object binding = input.binding;
        int code = input.code;
        if (down) held.put(name, input);
        input.setDown(down);
        if (!down) held.remove(name);
        Object screen = GameClient.screen(mc);
        if (screen != null && down) {
            // 打开界面时，实际输入经屏幕处理，避免关掉屏幕后世界再消费同一个按键。
            sendToScreen(screen, code);
        } else if (screen == null && down) {
            input.queuePress();
            input.repeat = repeat;
        }
        Map<String, Object> receipt = new java.util.LinkedHashMap<>();
        receipt.put("code", code);
        receipt.put("down", down);
        receipt.put("repeats", input.repeats);
        receipt.put("screen", screen == null ? null : screen.getClass().getName());
        try {
            receipt.put("queued", Reflect.field(binding, "timesPressed", "clickCount", "pressTime", "field_1661", "f_90818_", "field_151474_i"));
        } catch (NoSuchFieldException missingCounter) { /* 保留实际输入，按业务结果验收。 */ }
        if (down && Integer.valueOf(0).equals(receipt.get("queued")) && screen == null) {
            try {
                Object registered = ((Map<?, ?>) Reflect.field(binding.getClass(), "KEY_TO_BINDINGS", "MAP", "field_1658", "f_90810_")).get(input.key);
                Object owner = registered == null ? null : Reflect.field(registered, "translationKey", "name", "field_1660", "f_90814_");
                receipt.put("keyOwner", owner);
            } catch (ReflectiveOperationException | ClassCastException legacyIndex) { /* 某些加载器允许多个绑定。 */ }
        }
        return receipt;
    }

    static void releaseAll() throws ReflectiveOperationException {
        ReflectiveOperationException firstFailure = null;
        for (String name : new ArrayList<>(held.keySet())) {
            try {
                held.get(name).setDown(false);
                held.remove(name);
            } catch (ReflectiveOperationException error) {
                if (firstFailure == null) firstFailure = error;
                else firstFailure.addSuppressed(error);
            }
        }
        if (firstFailure != null) throw firstFailure;
    }

    static void pollClassic() throws ReflectiveOperationException {
        if (legacyHeld.isEmpty()) return;
        ByteBuffer buffer = (ByteBuffer) Reflect.field(Reflect.type("org.lwjgl.input.Keyboard"), "keyDownBuffer");
        for (Map.Entry<Integer, Boolean> entry : legacyHeld.entrySet()) {
            int key = entry.getKey();
            if (key < 0 || key >= buffer.capacity()) throw new IllegalArgumentException("该绑定不是 LWJGL2 键盘键");
            buffer.put(key, entry.getValue() ? (byte) 1 : 0);
        }
        legacyHeld.values().removeIf(held -> !held);
    }

    static void sendToScreen(Object screen, int key) throws ReflectiveOperationException {
        try {
            Reflect.call(screen, new String[]{"keyPressed", "method_25404", "m_7933_", "func_231046_a_"}, key, 0, 0);
        } catch (NoSuchMethodException oldOrNew) {
            try {
                Reflect.call(screen, new String[]{"keyTyped", "func_73869_a"}, '\0', key);
            } catch (NoSuchMethodException newInput) {
                Class<?> event = Reflect.type("net.minecraft.client.input.KeyEvent", "net.minecraft.client.input.KeyInput", "net.minecraft.class_11908");
                Object input = event.getConstructor(int.class, int.class, int.class).newInstance(key, 0, 0);
                Reflect.call(screen, new String[]{"keyPressed", "method_25404", "m_7933_"}, input);
            }
        }
    }
}
