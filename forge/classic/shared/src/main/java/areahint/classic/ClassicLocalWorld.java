package areahint.classic;

import areahint.world.PersonalWorldFolder;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.Consumer;

/** 远端没有域名模组时，在当前服务器和账号的个人目录处理域名读写。 */
public final class ClassicLocalWorld {
    private Path folder;
    private ClassicAreas areas;
    private String dimension;
    private UUID owner;

    public void reset() {
        folder = null;
        areas = null;
        dimension = null;
        owner = null;
    }

    public void load(ClassicEditor editor, File gameDir, String address, UUID player, String dim) throws IOException {
        reset();
        Path root = gameDir.toPath().toAbsolutePath().normalize().resolve("areas-hint");
        Path personal = PersonalWorldFolder.resolve(root,address,player);
        Path previous = root.resolve(ClassicWorldCache.server(address) + "_TempWorld");
        PersonalWorldFolder.initialize(personal,previous);
        withLock(personal,() -> {
            areas = ClassicAreas.openPersonal(personal);
            folder = personal;
            owner = player;
            dimension = dim;
            refresh(editor);
            return null;
        });
    }

    private interface FileAction<T> { T run() throws IOException; }

    private static synchronized <T> T withLock(Path directory, FileAction<T> action) throws IOException {
        // 进程内避免重复锁定；和新版客户端共用文件锁，进程中断后由操作系统释放。
        try (FileChannel channel=FileChannel.open(directory.resolve(".personal-edit.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
             FileLock lock=channel.lock()) {
            return action.run();
        }
    }

    private void refresh(ClassicEditor editor) {
        editor.load(dimension,areas.snapshot(dimension));
        editor.loadDescriptions(areas.descriptionSnapshot(dimension));
    }

    private void verify(ClassicEditor editor) throws IOException {
        if (areas == null || !dimension.equals(editor.dimension())) throw new IOException("vizedit.client.invalid_session");
    }

    private <T> T access(ClassicEditor editor, FileAction<T> action) throws IOException {
        verify(editor);
        return withLock(folder,() -> {
            // 在锁内恢复事务并读取其他客户端的修改，现有编辑草稿仍按其原始内容检查冲突。
            areas.documents.recover();
            areas.reload();
            try {
                return action.run();
            } finally { refresh(editor); }
        });
    }

    public void save(ClassicEditor editor, String request, String author, boolean createOnly) throws IOException {
        access(editor,() -> areas.submitEdit(dimension,request,null,author,true,createOnly));
    }

    public void add(ClassicEditor editor, String json, String author) throws IOException {
        access(editor,() -> areas.submitAdd(dimension,json,null,author,true));
    }

    public boolean command(ClassicEditor editor, String[] args, String author, Consumer<String> reply) throws IOException {
        if (args.length==0 || !ClassicCommands.names().contains(args[0])) return false;
        access(editor,() -> {
            ClassicCommands.execute(areas,dimension,owner,author,true,args,reply);
            return null;
        });
        return true;
    }

    public String menu(ClassicEditor editor, String body, String author) throws IOException {
        return access(editor,() -> ClassicMenuServer.handle(areas,dimension,owner,author,true,body));
    }

    public boolean chat(ClassicEditor editor, String message, String author, Consumer<String> reply) throws IOException {
        verify(editor);
        String[] args=ClassicCommands.chatInput(areas,dimension,owner,message);
        if (args==null) return false;
        if (args.length==0) reply.accept(ClassicClientSettings.translate("command.prompt.altitude_2"));
        else {
            command(editor,args,author,reply);
            if ("sethigh".equals(args[0]) && "custom".equals(args[1])) command(editor,new String[]{"sethigh","confirm"},author,reply);
        }
        return true;
    }

    public boolean record(double x, double z) {
        if (areas==null || !ClassicCommands.record(areas,dimension,owner,x,z)) return false;
        ClassicRecording.point(x,z);
        return true;
    }

    public JsonObject book(ClassicEditor editor, double x, double y, double z) throws IOException {
        return access(editor,() -> {
            String name = areas.areaNameAt(dimension,x,y,z);
            JsonObject book = new JsonObject();
            book.addProperty("title",areas.bookTitle(dimension,name));
            String body = areas.description(dimension,name,name == null);
            book.addProperty("text",body == null ? "" : body);
            return book;
        });
    }

    public String title() { return areas.dimensionName(dimension); }
    public String signature() { return areas.dimensionSignature(dimension); }
    public String color() { return areas.dimensionColor(dimension); }

    /** 校验错误沿用编辑器翻译键，磁盘错误统一用存储提示。 */
    public static String error(Exception failure) {
        if (failure.getCause() instanceof ShrinkAreaBoundary.DetachedChildException) return failure.getMessage();
        String message=failure.getMessage();
        return message!=null && message.matches("[a-z]+\\.[a-z0-9_.]+") ? message : "vizedit.error.storage";
    }
}
