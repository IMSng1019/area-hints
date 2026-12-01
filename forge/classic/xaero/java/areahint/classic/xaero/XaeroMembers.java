package areahint.classic.xaero;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/** 仅在客户端读取可选地图模组，缓存已解析的成员，避免在每帧重新扫描类。 */
final class XaeroMembers {
    private static final Map<String, Field> fields = new HashMap<>();
    private static final Map<String, Method> methods = new HashMap<>();
    private static final Map<String, Class<?>> classes = new HashMap<>();

    private XaeroMembers() {}

    static Class<?> type(String name) throws ClassNotFoundException {
        Class<?> type = classes.get(name);
        if (type == null) {
            type = Class.forName(name, false, XaeroMembers.class.getClassLoader());
            classes.put(name, type);
        }
        return type;
    }

    static Object field(Object target, String name) throws ReflectiveOperationException {
        Class<?> owner = target instanceof Class ? (Class<?>) target : target.getClass();
        String key = owner.getName() + "." + name;
        Field field = fields.get(key);
        if (field == null) {
            for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
                try {
                    field = current.getDeclaredField(name);
                    break;
                } catch (NoSuchFieldException ignored) {
                    // 部分客户端把字段存放在抽象基类。
                }
            }
            if (field == null) throw new NoSuchFieldException(key);
            field.setAccessible(true);
            fields.put(key, field);
        }
        return field.get(target instanceof Class ? null : target);
    }

    static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        Class<?> owner = target instanceof Class ? (Class<?>) target : target.getClass();
        String key = owner.getName() + "." + name + "/" + args.length;
        Method method = methods.get(key);
        if (method == null) {
            // 使用的 Xaero 方法在同一类和参数个数下具有唯一签名，配置接口接受共同的父类。
            for (Method candidate : owner.getMethods()) {
                if (candidate.getName().equals(name) && candidate.getParameterTypes().length == args.length) {
                    method = candidate;
                    break;
                }
            }
            if (method == null) throw new NoSuchMethodException(key);
            methods.put(key, method);
        }
        return method.invoke(target instanceof Class ? null : target, args);
    }

    static double number(Object value) {
        return ((Number) value).doubleValue();
    }
}
