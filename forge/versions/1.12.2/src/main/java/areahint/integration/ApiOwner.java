package areahint.integration;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

// 只接受本次加载器登记的实际容器，避免按模组名称冒领命名空间。
public final class ApiOwner {
    private ApiOwner() { }

    public static String id(Object owner) {
        if (!(owner instanceof ModContainer)) return null;
        String id = ((ModContainer)owner).getModId();
        return Loader.instance().getIndexedModList().get(id) == owner ? id : null;
    }
}
