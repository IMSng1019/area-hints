package areahint.classic;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.input.Keyboard;

/** config.json 沿用 GLFW 键值；老客户端的原版键绑定使用 LWJGL2 扫描码。 */
final class LegacyKeys {
    private static final Map<Integer,Integer> nativeKeys = new HashMap<>(), configKeys = new HashMap<>();

    static {
        for (char c='A';c<='Z';c++) bind(c,String.valueOf(c));
        for (char c='0';c<='9';c++) bind(c,String.valueOf(c));
        bind(32,"SPACE"); bind(39,"APOSTROPHE"); bind(44,"COMMA"); bind(45,"MINUS"); bind(46,"PERIOD");
        bind(47,"SLASH"); bind(59,"SEMICOLON"); bind(61,"EQUALS"); bind(91,"LBRACKET"); bind(92,"BACKSLASH");
        bind(93,"RBRACKET"); bind(96,"GRAVE");
        group(256,"ESCAPE RETURN TAB BACK INSERT DELETE RIGHT LEFT DOWN UP PRIOR NEXT HOME END");
        group(280,"CAPITAL SCROLL NUMLOCK SYSRQ PAUSE");
        for (int n=1;n<=19;n++) bind(289+n,"F"+n);
        for (int n=0;n<=9;n++) bind(320+n,"NUMPAD"+n);
        group(330,"DECIMAL DIVIDE MULTIPLY SUBTRACT ADD NUMPADENTER NUMPADEQUALS");
        group(340,"LSHIFT LCONTROL LMENU LMETA RSHIFT RCONTROL RMENU RMETA APPS");
    }

    private static void group(int first,String names) {
        for (String key : names.split(" ")) bind(first++,key);
    }

    private static void bind(int code,String name) {
        int nativeCode=Keyboard.getKeyIndex(name);
        if (nativeCode!=Keyboard.KEY_NONE) {
            nativeKeys.put(code,nativeCode);
            configKeys.put(nativeCode,code);
        }
    }

    static int fromConfig(int key) { return key>=-100 && key<=-2 ? key : nativeKeys.getOrDefault(key,Keyboard.KEY_NONE); }
    static int toConfig(int key) { return key>=-100 && key<=-2 ? key : configKeys.getOrDefault(key,-1); }
}
