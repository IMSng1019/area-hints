package areahint.testdriver;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** 在测试 JAR 内解析已知的 Mojang、intermediary 和 SRG 名称，避免引入游戏编译依赖。 */
public final class Reflect {
    private Reflect() {}

    public static Class<?> type(String... names) throws ClassNotFoundException {
        for (String name : names) {
            try {
                return Class.forName(name, false, Reflect.class.getClassLoader());
            } catch (ClassNotFoundException ignored) {
                // 下一个名字可能属于实际游戏的运行时命名空间。
            }
        }
        throw new ClassNotFoundException(Arrays.toString(names));
    }

    private static Class<?> owner(Object receiver) {
        if (receiver == null) throw new IllegalStateException("对象尚未就绪");
        return receiver instanceof Class ? (Class<?>) receiver : receiver.getClass();
    }

    private static Object instance(Object receiver) {
        return receiver instanceof Class ? null : receiver;
    }

    private static Field findField(Object receiver, String... names) throws NoSuchFieldException {
        Class<?> owner = owner(receiver);
        for (String name : names) {
            for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    if (Modifier.isStatic(f.getModifiers()) != (receiver instanceof Class)) continue;
                    if (!Modifier.isPublic(f.getModifiers()) || !Modifier.isPublic(c.getModifiers())) f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                    // 旧版会把同一项状态保存在父类中。
                }
            }
        }
        throw new NoSuchFieldException(owner.getName() + " " + Arrays.toString(names));
    }

    public static Object field(Object receiver, String... names) throws ReflectiveOperationException {
        return findField(receiver, names).get(instance(receiver));
    }

    public static void set(Object receiver, Object value, String... names) throws ReflectiveOperationException {
        findField(receiver, names).set(instance(receiver), value);
    }

    private static Class<?> boxed(Class<?> c) {
        if (c == int.class) return Integer.class;
        if (c == long.class) return Long.class;
        if (c == float.class) return Float.class;
        if (c == double.class) return Double.class;
        if (c == boolean.class) return Boolean.class;
        if (c == byte.class) return Byte.class;
        if (c == short.class) return Short.class;
        if (c == char.class) return Character.class;
        return c;
    }

    private static Method matching(Method[] methods, String name, boolean wantStatic, Object[] args) {
        for (Method method : methods) {
            if (!method.getName().equals(name) || Modifier.isStatic(method.getModifiers()) != wantStatic) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != args.length) continue;
            boolean match = true;
            for (int i = 0; i < params.length; i++) {
                if (args[i] == null ? params[i].isPrimitive() : !boxed(params[i]).isInstance(args[i])) {
                    match = false;
                    break;
                }
            }
            if (match) return method;
        }
        return null;
    }

    public static Object call(Object receiver, String[] names, Object... args) throws ReflectiveOperationException {
        Class<?> owner = owner(receiver);
        boolean wantStatic = receiver instanceof Class;
        for (String name : names) {
            Method method = matching(owner.getMethods(), name, wantStatic, args);
            for (Class<?> c = owner; method == null && c != null; c = c.getSuperclass()) {
                method = matching(c.getDeclaredMethods(), name, wantStatic, args);
            }
            if (method != null) {
                if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
                    method.setAccessible(true);
                }
                try {
                    return method.invoke(instance(receiver), args);
                } catch (InvocationTargetException error) {
                    Throwable cause = error.getCause();
                    if (cause instanceof RuntimeException) throw (RuntimeException) cause;
                    if (cause instanceof Error) throw (Error) cause;
                    throw error;
                }
            }
        }
        throw new NoSuchMethodException(owner.getName() + " " + Arrays.toString(names) + " (" + args.length + ")");
    }

    public static Object get(Object receiver, String... names) throws ReflectiveOperationException {
        return call(receiver, names);
    }

    public static Object forgeModList() throws ReflectiveOperationException {
        Class<?> type = type("net.neoforged.fml.ModList", "net.minecraftforge.fml.ModList");
        try {
            return get(type, "get");
        } catch (NoSuchMethodException staticModList) {
            // 现代 Forge 通过静态方法读取 ModList。
            return type;
        }
    }

    public static String text(Object value) throws ReflectiveOperationException {
        if (value == null) return null;
        if (value instanceof String) return (String) value;
        return String.valueOf(get(value, "getString", "getUnformattedText", "getUnformattedComponentText",
                "func_150260_c", "func_150261_e", "method_10851", "m_214077_"));
    }
}
