package areahint.classic;

import com.google.gson.JsonObject;
import java.io.File;
import java.nio.file.Path;
import java.util.UUID;

/** 客户端跨世界或断开后结束上一段访问，下一次进服时重新打开日志。 */
public final class ClassicClientLog {
    private static final UUID LOCAL_PLAYER = new UUID(0,0);
    private static Path base;
    private static ClassicAreaLog log;

    private ClassicClientLog() {}

    public static void init(File gameDir) {
        reset();
        base = gameDir.toPath().resolve("areas-hint");
    }

    public static void transition(String dimension,String dimensionName,JsonObject area) {
        if (base == null) return;
        if (log == null) log = new ClassicAreaLog(base,false);
        log.transition(LOCAL_PLAYER,"",dimension,dimensionName,area);
    }

    public static void reset() {
        if (log != null) log.close();
        log = null;
    }
}
