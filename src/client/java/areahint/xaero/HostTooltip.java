package areahint.xaero;

import java.lang.reflect.Constructor;
import net.minecraft.text.Text;

/** 根据当前 Xaero 世界地图 API 的真实返回类型创建 CursorBox 或 Tooltip。 */
public final class HostTooltip {
    private static final Constructor<?> CONSTRUCTOR = findConstructor();

    private HostTooltip() {}

    public interface Reader<E, C> {
        Object createTooltip(E area, C context, boolean overMenu);
    }

    private static Constructor<?> findConstructor() {
        try {
            // 仅在显示域名提示时解析当前地图实际使用的提示框类型。
            Class<?> reader = Class.forName("xaero.map.element.render.ElementReader");
            Class<?> type = reader.getMethod("getTooltip", Object.class, Object.class, boolean.class).getReturnType();
            return type.getConstructor(Text.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法读取 Xaero 地图的提示框类型", e);
        }
    }

    public static Object create(Text text) {
        try {
            return CONSTRUCTOR.newInstance(text);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法构造 Xaero 地图的提示框", e);
        }
    }
}
