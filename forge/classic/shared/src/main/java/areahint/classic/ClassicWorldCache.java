package areahint.classic;

import com.google.gson.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** 仅镜像当前远程连接的完整快照；集成服务端已持有同一份真实文件，客户端禁止回写。 */
public final class ClassicWorldCache {
    private Path root, folder;
    private String dimension, geometry;
    private final Set<String> priorLabels=new HashSet<>();

    public void reset() {
        root=folder=null;
        dimension=geometry=null;
        priorLabels.clear();
    }

    static String geometry(String dim) {
        switch (dim) {
            case "minecraft:overworld": return "overworld";
            case "minecraft:the_nether": return "the_nether";
            case "minecraft:the_end": return "the_end";
            default: return null;
        }
    }

    static String safe(String text) {
        String clean=text.replaceAll("[<>:\"|?*\\\\/\\p{Cntrl}]","_").trim().replaceAll("^[.\\s]+|[.\\s]+$","");
        if (clean.isEmpty()) clean="Unknown";
        if (clean.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")) clean+="_";
        return clean;
    }

    static String server(String address) {
        String host=address==null ? "unknown" : address.trim().toLowerCase(Locale.ROOT);
        int split=host.startsWith("[") ? host.indexOf("]:")+1 : host.indexOf(':')==host.lastIndexOf(':') ? host.indexOf(':') : -1;
        String port="";
        if (split>0 && host.charAt(split)==':' && host.substring(split+1).matches("[0-9]{1,5}")) {
            port=host.substring(split+1);
            host=host.substring(0,split);
        }
        // 保留非默认端口；用远程专名隔离单人世界 localhost_* 的真实存档。
        host=safe(host.replace("%","%25").replace("_","%5f").replace("!","%21"));
        if (host.equals("localhost")) host="!localhost";
        return port.isEmpty() || "25565".equals(port) ? host : host+"!"+port;
    }

    public void policy(File game,String address,boolean integrated,String dim,JsonObject policy) {
        if (integrated || address==null || !policy.has("world") || !policy.has("dimensions")) { reset(); return; }
        try {
            Path base=game.toPath().toAbsolutePath().normalize().resolve("areas-hint");
            String server=server(address);
            String world=safe(policy.get("world").getAsString());
            if (server.length()>160 || world.length()>70) throw new IOException("域名镜像目录名称过长");
            Path next=base.resolve(server+"_"+world);
            if (!dim.equals(dimension) || !next.equals(folder)) {
                reset();
                root=base; folder=next;
                dimension=dim; geometry=geometry(dim);
                // 重连后仍识别上次服务器同步的联合域，删除描述或改名也能清掉旧副本。
                if (geometry!=null) collect(readCache(checked(folder.resolve(geometry+".json"))));
            }
            JsonArray dims=policy.getAsJsonArray("dimensions");
            Path names=checked(folder.resolve("dimensional_names.json"));
            JsonElement previous=readCache(names);
            write(names,dims);
            if (policy.has("config")) write(folder.resolve("server-config.json"),policy.getAsJsonObject("config"));
            if (policy.has("dimensionDocument")) {
                String label=displayName(dim,dims);
                if (previous.isJsonArray()) {
                    String prior=displayName(dim,previous.getAsJsonArray());
                    boolean stillUsed=false;
                    for (JsonElement e : dims) if (prior.equals(ClassicArea.string(e.getAsJsonObject(),"displayName"))) stillUsed=true;
                    if (!stillUsed && !prior.equals(label)) write(folder.resolve("database").resolve(safe(prior)+".json"),JsonNull.INSTANCE);
                }
                write(folder.resolve("database").resolve(safe(label)+".json"),policy.get("dimensionDocument"));
            }
        } catch (IOException | RuntimeException invalid) { failed(invalid); }
    }

    public void areas(String dim,String json) {
        if (!dim.equals(dimension) || geometry==null) return;
        try {
            JsonArray areas=new JsonParser().parse(json).getAsJsonArray();
            write(folder.resolve(geometry+".json"),areas);
            collect(areas);
        } catch (IOException | RuntimeException invalid) { failed(invalid); }
    }

    public void descriptions(String dim,String json) {
        if (!dim.equals(dimension) || geometry==null) return;
        try {
            JsonObject docs=new JsonParser().parse(json).getAsJsonObject();
            Path database=folder.resolve("database").resolve(geometry);
            Set<String> names=new HashSet<>();
            for (Map.Entry<String,JsonElement> doc : docs.entrySet()) {
                String label=safe(doc.getKey());
                names.add(label);
                write(database.resolve(label+".json"),doc.getValue().getAsJsonObject());
            }
            for (String label : priorLabels) if (!names.contains(label))
                write(database.resolve(label+".json"),JsonNull.INSTANCE);
            priorLabels.clear();
            priorLabels.addAll(names);
        } catch (IOException | RuntimeException invalid) { failed(invalid); }
    }

    private void collect(JsonElement areas) {
        if (!areas.isJsonArray()) return;
        for (JsonElement item : areas.getAsJsonArray()) {
            JsonObject area=item.getAsJsonObject();
            String label=ClassicArea.string(area,"surfacename");
            if (label==null) label=ClassicArea.string(area,"name");
            if (label!=null) priorLabels.add(safe(label));
        }
    }

    private static String displayName(String dim,JsonArray list) {
        for (JsonElement item : list) {
            JsonObject d=item.getAsJsonObject();
            if (dim.equals(ClassicArea.string(d,"dimensionId"))) {
                String value=ClassicArea.string(d,"displayName");
                if (value!=null) return value;
            }
        }
        return dim;
    }

    private Path checked(Path file) throws IOException {
        if (!file.normalize().equals(file) || !file.startsWith(folder) || !folder.getParent().equals(root))
            throw new IOException("域名缓存路径无效");
        for (Path p=file;p!=null && p.startsWith(root);p=p.getParent())
            if (Files.isSymbolicLink(p)) throw new IOException("域名缓存路径是符号链接");
        return file;
    }

    private void write(Path path,JsonElement document) throws IOException {
        checked(path);
        if (!document.isJsonNull() && document.equals(readCache(path))) return;
        ClassicDocuments.write(path,document);
    }

    private static JsonElement readCache(Path file) throws IOException {
        try { return ClassicDocuments.read(file); }
        catch (IOException invalid) {
            // 服务端有效快照能修复之前中断的客户端副本；真实磁盘错误继续上报。
            if (invalid.getCause() instanceof RuntimeException) return JsonNull.INSTANCE;
            throw invalid;
        }
    }

    private void failed(Exception e) {
        ClassicIntegrations.LOG.warning("无法同步客户端域名文件："+e);
        reset();
    }
}
