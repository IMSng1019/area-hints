package areahint.testdriver;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.imageio.ImageIO;

/** 只读当前描述书的页面模型和实际截图上的正文笔画。翻页、编辑和提交由玩家输入完成。 */
public final class BookPageProbe {
    private BookPageProbe() {}

    public static JsonObject inspect(Object mc, JsonObject request) throws Exception {
        JsonObject page = new JsonObject();
        if (request.has("session")) {
            Object manager = Reflect.get(Reflect.type("areahint.description.DescriptionManager"), "getInstance");
            page.addProperty("state", String.valueOf(Reflect.get(manager, "getState")));
            return page;
        }
        Object screen = GameClient.screen(mc);
        String type = screen.getClass().getName();
        if (type.equals("areahint.description.DescriptionBookEditScreen")) {
            List<?> pages = (List<?>) Reflect.field(screen, "pages");
            int index = ((Number) Reflect.field(screen, "currentPage")).intValue();
            page.addProperty("index", index);
            page.addProperty("text", (String) pages.get(index));
            page.addProperty("count", pages.size());
        } else if (type.endsWith("GuiScreenBook")) {
            Object pages = Reflect.field(screen, "bookPages", "field_146483_y");
            int index = ((Number) Reflect.field(screen, "currPage", "field_146484_x")).intValue();
            String raw = (String) Reflect.call(pages, new String[]{"getStringTagAt", "func_150307_f"}, index);
            // 1.7 保存纯文本，1.8 至 1.12 的成书保存文本组件。
            if (raw.startsWith("{") || raw.startsWith("\"")) {
                com.google.gson.JsonElement value = new com.google.gson.JsonParser().parse(raw);
                raw = value.isJsonObject() ? value.getAsJsonObject().get("text").getAsString() : value.getAsString();
            }
            page.addProperty("text", raw);
            page.addProperty("index", index);
            page.addProperty("count", (Number) Reflect.get(pages, "tagCount", "func_74745_c"));
        } else if (type.endsWith("DescriptionBookScreen") || type.endsWith("ReadBookScreen")) {
            Object access = Reflect.field(screen, "bookAccess", "contents", "bookInfo", "field_17418", "f_98099_", "field_214168_c");
            int index = ((Number) Reflect.field(screen, "currentPage", "pageIndex", "currPage", "field_17119", "f_98100_", "field_214169_d")).intValue();
            Object text = Reflect.call(access, new String[]{"getPage", "getPageRaw", "getPageUnchecked", "method_17563", "m_98290_",
                    "func_238806_b_", "func_230456_a_", "func_216916_b", "func_216915_a"}, index);
            page.addProperty("index", index);
            page.addProperty("text", Reflect.text(text));
            page.addProperty("count", (Number) Reflect.get(access, "getPageCount", "method_17560", "m_6930_", "func_216918_a"));
        } else {
            throw new IllegalStateException("当前界面不是描述书：" + type);
        }
        if (request.has("frame")) {
            BufferedImage image = ImageIO.read(FrameCapture.file(request.get("frame").getAsString()).toFile());
            int width = request.get("width").getAsInt(), scale = request.get("scale").getAsInt();
            int left = (width - 192) / 2 + 36;
            int ink = 0, rows = 0, columns = 0;
            boolean[] occupied = new boolean[114];
            // 只量取淡色纸面上的正文，排除页码、按钮和翻页箭头；单个光标达不到阈值。
            for (int y = 32; y < 154; y++) {
                int row = 0;
                for (int x = 0; x < occupied.length; x++) {
                    int rgb = image.getRGB((left + x) * scale + scale / 2, y * scale + scale / 2);
                    if ((rgb >> 16 & 255) < 80 && (rgb >> 8 & 255) < 80 && (rgb & 255) < 80) {
                        row++;
                        occupied[x] = true;
                    }
                }
                if (row > 1) rows++;
                ink += row;
            }
            for (boolean filled : occupied) if (filled) columns++;
            page.addProperty("inkPixels", ink);
            page.addProperty("inkRows", rows);
            page.addProperty("inkColumns", columns);
        }
        return page;
    }
}
