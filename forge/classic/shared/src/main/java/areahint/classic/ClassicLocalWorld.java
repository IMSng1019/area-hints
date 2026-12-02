package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 未安装模组的服务器沿用主版的“地址_TempWorld”只读客户端数据，不触发服务端编辑或写入。 */
public final class ClassicLocalWorld {
    private String title, color;
    private Path folder;
    private String filename;

    public void load(ClassicEditor editor, File gameDir, String address, String dim) throws IOException {
        Path root = gameDir.toPath().resolve("areas-hint");
        folder = root.resolve(ClassicWorldCache.server(address)+"_TempWorld");
        filename = ClassicWorldCache.geometry(dim);
        title = dim;
        color = null;
        for (JsonElement entry : read(folder.resolve("dimensional_names.json"))) {
            JsonObject record = entry.getAsJsonObject();
            if (dim.equals(ClassicArea.string(record,"dimensionId"))) {
                String name = ClassicArea.string(record,"displayName");
                if (name!=null) title=name;
                color=ClassicArea.string(record,"color");
                break;
            }
        }
        editor.load(dim,filename==null ? "[]" : read(folder.resolve(filename+".json")).toString());
    }

    /** 查看描述时才访问对应数据库文件，包括维度描述和联合域名共享的说明。 */
    public JsonObject book(ClassicEditor model,double x,double y,double z) throws IOException {
        String name=model.areaNameAt(x,y,z);
        String label=title;
        Path directory=folder.resolve("database");
        if (name!=null) {
            label=name;
            for (JsonObject area : model.areas()) if (name.equals(ClassicArea.string(area,"name"))) {
                String surface=ClassicArea.string(area,"surfacename");
                if (surface!=null) label=surface;
                break;
            }
            directory=directory.resolve(filename);
        }
        JsonObject book=new JsonObject();
        book.addProperty("title",label);
        Path file=directory.resolve(ClassicWorldCache.safe(label)+".json");
        String description="";
        if (Files.isRegularFile(file)) try (Reader reader=Files.newBufferedReader(file,StandardCharsets.UTF_8)) {
            description=ClassicArea.string(new JsonParser().parse(reader).getAsJsonObject(),"description");
        } catch (RuntimeException invalid) { throw new IOException(file.toString(),invalid); }
        book.addProperty("text",description==null ? "" : description);
        return book;
    }

    private static JsonArray read(Path file) throws IOException {
        if (Files.notExists(file)) return new JsonArray();
        try (Reader reader = Files.newBufferedReader(file,StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonArray();
        } catch (RuntimeException invalid) { throw new IOException(file.toString(),invalid); }
    }

    public String title() { return title; }
    public String color() { return color; }
}
