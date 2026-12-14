package areahint.integration;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

// 字段注册只接受本加载器登记的容器实例，避免把自由填写的字符串误当成命名空间凭据。
public final class ApiOwner {
    private ApiOwner() { }

    public static String id(Object owner) {
        if (!(owner instanceof ModContainer container)) return null;
        String id = container.getMetadata().getId();
        return FabricLoader.getInstance().getModContainer(id).orElse(null) == owner ? id : null;
    }
}
