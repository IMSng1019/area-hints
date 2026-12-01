package areahint.classic;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/** 保存本次服务端会话的可选服务；已关服的地图、玩家和权限上下文不会传给下一份存档。 */
public final class ClassicIntegrations {
    public interface MapBridge {
        void tick(ClassicAreas areas, File world, boolean changed);
        void close();
    }

    static final Logger LOG = Logger.getLogger("areas_hint/integrations");
    private static final AtomicBoolean dirty = new AtomicBoolean();
    private static ClassicAreas areas;
    private static File world;
    private static MapBridge map;
    interface Permissions { boolean allowed(UUID id, String node, boolean fallback); }
    private static Permissions permissions;

    private ClassicIntegrations() {}

    public static void start(ClassicAreas active, File worldRoot) {
        stop();
        areas = active;
        world = worldRoot;
        try {
            ClassLoader loader = permissionLoader();
            try {
                permissions = new LuckPerms(loader);
            } catch (ClassNotFoundException legacyApi) {
                permissions = new ClassicLegacyLuckPerms(loader);
            }
        } catch (ClassNotFoundException absent) {
            // 普通 Forge 沿用命令原有的默认权限。
        } catch (ReflectiveOperationException | LinkageError failure) {
            LOG.warning("LuckPerms API: " + failure);
        }
        try {
            Class.forName("de.bluecolored.bluemap.api.BlueMapAPI", false, ClassicIntegrations.class.getClassLoader());
            map = (MapBridge)Class.forName("areahint.classic.ClassicBlueMap").getDeclaredConstructor().newInstance();
            changed();
        } catch (ClassNotFoundException absent) {
            // 没有对应 API 或实现时，域名文件仍然正常加载。
        } catch (ReflectiveOperationException | LinkageError failure) {
            LOG.warning("BlueMap API: " + failure);
        }
    }

    private static ClassLoader permissionLoader() throws ReflectiveOperationException {
        ClassLoader local = ClassicIntegrations.class.getClassLoader();
        try {
            Class<?> bukkit = Class.forName("org.bukkit.Bukkit", false, local);
            Object manager = bukkit.getMethod("getPluginManager").invoke(null);
            if (manager == null) return local;
            Object plugin = Class.forName("org.bukkit.plugin.PluginManager", false, local)
                    .getMethod("getPlugin", String.class).invoke(manager, "LuckPerms");
            if (plugin != null) return plugin.getClass().getClassLoader();
        } catch (ClassNotFoundException standaloneForge) {
            // 原生 Forge 和 SpongeForge 通过模组加载器公开共享 API。
        }
        return local;
    }

    public static void stop() {
        if (map != null) {
            try {
                map.close();
            } catch (RuntimeException | LinkageError failure) {
                LOG.warning("BlueMap cleanup: " + failure);
            }
        }
        map = null;
        permissions = null;
        areas = null;
        world = null;
    }

    public static void changed() { dirty.set(true); }

    public static void tick() {
        if (map == null || areas == null || world == null) return;
        try {
            map.tick(areas, world, dirty.getAndSet(false));
        } catch (RuntimeException | LinkageError failure) {
            LOG.warning("BlueMap sync: " + failure);
            try {
                map.close();
            } finally {
                map = null;
            }
        }
    }

    public static boolean permission(UUID player, String command, boolean fallback) {
        if (permissions == null || player == null || command == null) return fallback;
        return permissions.allowed(player, "areahint.command." + command.toLowerCase(Locale.ROOT), fallback);
    }

    /** 查询 API 5 的公开接口，使用用户当前世界/服务器的 QueryOptions，保留 UNDEFINED 的回退语义。 */
    private static final class LuckPerms implements Permissions {
        final Method provider, users, user, cache, permissions, check;
        final ClassLoader loader;
        private boolean warned;

        LuckPerms(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            provider = api("LuckPermsProvider").getMethod("get");
            users = api("LuckPerms").getMethod("getUserManager");
            user = api("model.user.UserManager").getMethod("getUser", UUID.class);
            cache = api("model.PermissionHolder").getMethod("getCachedData");
            permissions = api("cacheddata.CachedDataManager").getMethod("getPermissionData");
            check = api("cacheddata.CachedPermissionData").getMethod("checkPermission", String.class);
        }

        private Class<?> api(String name) throws ClassNotFoundException {
            return Class.forName("net.luckperms.api." + name, false, loader);
        }

        public boolean allowed(UUID id, String node, boolean fallback) {
            try {
                Object player = user.invoke(users.invoke(provider.invoke(null)), id);
                if (player == null) return fallback;
                Enum<?> result = (Enum<?>)check.invoke(permissions.invoke(cache.invoke(player)), node);
                return "TRUE".equals(result.name()) || (!"FALSE".equals(result.name()) && fallback);
            } catch (InvocationTargetException pending) {
                // API 可以晚于世界注册或早于玩家退出卸载，下一次检查重新取得提供者。
                if (!(pending.getCause() instanceof IllegalStateException)) warn(pending.getCause());
            } catch (ReflectiveOperationException | LinkageError failure) {
                warn(failure);
            }
            return fallback;
        }

        private void warn(Throwable error) {
            if (!warned) LOG.warning("LuckPerms check: " + error);
            warned = true;
        }
    }
}
