package areahint.easyadd;

import areahint.data.AreaData;
import areahint.data.AreaData.Vertex;
import areahint.file.JsonHelper;
import areahint.network.AreaDataChunkAssembler;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 快捷建域在个人存盘、服务端和审批时都用原录点与当前维度重新贴合。 */
public final class EasyAddSubmission {
    public static final String RECORDED_VERTICES = "easyadd-recorded-vertices";
    static final int CHUNK_SIZE = 8000;

    private EasyAddSubmission() { }

    public static List<String> packets(JsonObject submission, String dimension, boolean supportsChunks) {
        String document = submission.toString();
        if (fitsSinglePacket(document, dimension)) return List.of(document);
        if (!supportsChunks) {
            // 旧服只认识 vertices，可直接发送玩家核对的轮廓，不能用录点替代。
            JsonObject reviewed = new JsonObject();
            submission.entrySet().forEach(entry -> {
                if (!RECORDED_VERTICES.equals(entry.getKey())) reviewed.add(entry.getKey(), entry.getValue());
            });
            String legacy = reviewed.toString();
            if (fitsSinglePacket(legacy, dimension)) return List.of(legacy);
            throw new VizEditGeometry.GeometryException("vizedit.error.size");
        }
        if (document.length() > AreaDataChunkAssembler.MAX_DOCUMENT_LENGTH) {
            throw new VizEditGeometry.GeometryException("vizedit.error.size");
        }
        List<String> parts = new ArrayList<>();
        for (int start = 0; start < document.length();) {
            int end = Math.min(start + CHUNK_SIZE, document.length());
            // 分片按 UTF-16 长度预留多字节字符的空间，同一个表情的代理对必须一同编码。
            if (end < document.length() && Character.isHighSurrogate(document.charAt(end - 1))) end--;
            parts.add(document.substring(start, end));
            start = end;
        }
        return parts;
    }

    private static boolean fitsSinglePacket(String document, String dimension) {
        // 旧版 C2S 自定义包共 32767 字节，两个字符串的长度前缀分别占最多三字节。
        return document.length() <= 32767 && document.getBytes(StandardCharsets.UTF_8).length
            + dimension.getBytes(StandardCharsets.UTF_8).length + 6 <= 32767;
    }

    public static List<Vertex> apply(JsonObject payload, AreaData area, List<AreaData> current) {
        // 旧客户端仅发送录点；新客户端的 vertices 是玩家已经核对的边界。
        boolean reviewed = payload.has(RECORDED_VERTICES);
        List<Vertex> recorded = area.getVertices();
        if (reviewed) {
            try {
                recorded = JsonHelper.readVertices(payload.get(RECORDED_VERTICES));
            } catch (RuntimeException failure) {
                throw new VizEditGeometry.GeometryException("vizedit.error.geometry_coordinates");
            }
        }
        fit(area, recorded, current, reviewed);
        return recorded;
    }

    public static void fit(AreaData area, List<Vertex> recorded, List<AreaData> current, boolean requireReviewedShape) {
        List<Vertex> fitted = EasyAddBoundary.fit(recorded, area.getLevel(), area.getBaseName(), current);
        // 玩家核对后若边界变化，重新核对才能写入；环起点、绕序或共线点不影响轮廓比较。
        if (requireReviewedShape && !VizEditGeometry.fromVertices(fitted).equals(VizEditGeometry.fromVertices(area.getVertices()))) {
            throw new VizEditGeometry.GeometryException("vizedit.error.conflict");
        }
        area.setVertices(fitted);
        area.setSecondVertices(VizEditGeometry.bounds(fitted));
        area.computeCache();
    }
}
