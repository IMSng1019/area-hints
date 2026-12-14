package areahint.integration;

import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;

// 只接受本次加载器登记的实际容器，避免按模组名称冒领命名空间。
public final class ApiOwner {
    private ApiOwner() { }

    public static String id(Object owner) {
        if (!(owner instanceof ModContainer)) return null;
        String id = ((ModContainer)owner).getModId();
        return ModList.get().getModContainerById(id).orElse(null) == owner ? id : null;
    }
}
