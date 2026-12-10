package areahint.easyadd;

import areahint.data.AreaData;
import areahint.data.AreaData.Vertex;
import areahint.vizedit.geometry.VizEditGeometry;

import java.util.ArrayList;
import java.util.List;

/** 在当前维度的域名数据上计算 EasyAdd 的实际占地，供录点预览、保存和审批复用。 */
public final class EasyAddBoundary {
    private EasyAddBoundary() { }

    public static List<Vertex> fit(List<Vertex> recorded, int level, String baseName, List<AreaData> areas) {
        List<Vertex> parent = null;
        List<List<Vertex>> peers = new ArrayList<>();
        for (AreaData area : areas) {
            if (area.getLevel() == level) {
                // 同级按维度与等级判断，包括另一上级下的域名及高度范围不同的域名。
                peers.add(area.getVertices());
            } else if (level > 1 && area.getLevel() == level - 1 && baseName != null && baseName.equals(area.getName())) {
                parent = area.getVertices();
            }
        }
        if (level > 1 && parent == null) throw new VizEditGeometry.GeometryException("vizedit.error.parent");
        return VizEditGeometry.fitRecordedBoundary(recorded, parent, peers);
    }

}
