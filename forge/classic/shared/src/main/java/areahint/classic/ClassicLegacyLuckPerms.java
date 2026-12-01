package areahint.classic;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/** 旧 LuckPerms 4.x 从服务端宿主的服务注册表提供 API，再按在线玩家上下文查询。 */
final class ClassicLegacyLuckPerms implements ClassicIntegrations.Permissions {
    private final Class<?> api;
    private final Method manager, service, getUser, context, cache, data, check;
    private boolean warned;

    ClassicLegacyLuckPerms(ClassLoader loader) throws ReflectiveOperationException {
        api = Class.forName("me.lucko.luckperms.api.LuckPermsApi", false, loader);
        Class<?> user = Class.forName("me.lucko.luckperms.api.User", false, loader);
        Class<?> contexts = Class.forName("me.lucko.luckperms.api.Contexts", false, loader);
        getUser = api.getMethod("getUser", UUID.class);
        context = api.getMethod("getContextForUser", user);
        cache = user.getMethod("getCachedData");
        data = Class.forName("me.lucko.luckperms.api.caching.CachedData", false, loader)
                .getMethod("getPermissionData", contexts);
        check = Class.forName("me.lucko.luckperms.api.caching.PermissionData", false, loader)
                .getMethod("getPermissionValue", String.class);
        Method host, lookup;
        try {
            host = Class.forName("org.spongepowered.api.Sponge", false, loader).getMethod("getServiceManager");
            lookup = host.getReturnType().getMethod("provide", Class.class);
        } catch (ClassNotFoundException | NoSuchMethodException noSpongeService) {
            host = Class.forName("org.bukkit.Bukkit", false, loader).getMethod("getServicesManager");
            lookup = host.getReturnType().getMethod("load", Class.class);
        }
        manager = host;
        service = lookup;
    }

    @Override
    public boolean allowed(UUID id, String node, boolean fallback) {
        try {
            Object found = service.invoke(manager.invoke(null), api);
            Object bridge = found instanceof Optional ? ((Optional<?>)found).orElse(null) : found;
            if (bridge == null) return fallback;
            Object user = getUser.invoke(bridge, id);
            if (user == null) return fallback;
            Object contexts = ((Optional<?>)context.invoke(bridge, user)).orElse(null);
            if (contexts == null) return fallback;
            Enum<?> result = (Enum<?>)check.invoke(data.invoke(cache.invoke(user), contexts), node);
            return "TRUE".equals(result.name()) || (!"FALSE".equals(result.name()) && fallback);
        } catch (ReflectiveOperationException | LinkageError failure) {
            if (!warned) ClassicIntegrations.LOG.warning("LuckPerms 4 check: " + failure);
            warned = true;
            return fallback;
        }
    }
}
