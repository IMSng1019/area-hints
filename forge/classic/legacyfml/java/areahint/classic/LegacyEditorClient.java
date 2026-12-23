package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.network.NetworkManager;
import org.lwjgl.opengl.GL11;

/** 经典 FML 客户端从当前连接队列领取服务端快照，切世界时清理临时绘制与草稿。 */
final class LegacyEditorClient {
    static final ClassicEditor MODEL = ClassicEditor.CLIENT;
    static boolean recording;
    static boolean busy;
    static boolean bounds;
    private static String token = "";
    private static String currentDimension;
    private static NetworkManager connection;
    private static int retryTicks;
    private static long submitted;

    static void tick(NetworkManager current, Entity player) {
        LegacyPersonal.API.connection(current);
        String dim = player == null ? null : ClassicAreas.dimension(player.dimension);
        if (connection != current || !java.util.Objects.equals(dim, currentDimension)) {
            if (connection != current) {
                ClassicMenuFlow.clearPreview();
                LegacyPersonal.HUD.clear();
            } else LegacyPersonal.HUD.leaveDimension();
            MODEL.reset();
            ClassicEasyAdd.reset();
            ClassicRecording.end();
            LegacyPersonal.reset();
            recording = busy = false;
            bounds=ClassicClientSettings.get().isBoundVizEnabled();
            token = "";
            retryTicks = 0;
            currentDimension = dim;
            connection = current;
            if (isEditingScreen() || Minecraft.getMinecraft().currentScreen instanceof LegacyMenuScreen) close();
        }
        if (current == null || player == null) return;
        if (LegacyPersonal.local() && LegacyPeers.connected(current)) LegacyPersonal.leavePersonal();
        // 维度切换和通道建立各自异步到达，主动补取提前到达而未应用的快照。
        if (MODEL.dimension() == null && LegacyPeers.connected(current) && retryTicks-- <= 0) {
            LegacyChannel.submit("sync:" + dim);
            retryTicks = 100;
        }
        if (busy && System.nanoTime() - submitted > 30_000_000_000L) {
            busy = false;
            LegacyClientEvents.status("vizedit.client.invalid_session");
        }
        String incoming;
        while ((incoming = LegacyPeers.poll(current)) != null) {
            String[] parts = incoming.split("\n", 4);
            if (parts.length != 4 || !dim.equals(parts[1])) continue;
            String action = parts[0];
            if ("menu_text".equals(action)) {
                Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen(parts[3]));
                continue;
            }
            if ("menu_reply".equals(action)) {
                if (Minecraft.getMinecraft().currentScreen instanceof LegacyMenuScreen)
                    ((LegacyMenuScreen)Minecraft.getMinecraft().currentScreen).receive(parts[3]);
                continue;
            }
            if ("retry".equals(action)) {
                busy = false;
                adjustEasyAdd(parts[3]);
                continue;
            }
            try {
                if ("descriptions".equals(action)) {
                    MODEL.loadDescriptions(parts[3]);
                    LegacyPersonal.CACHE.descriptions(dim,parts[3]);
                    continue;
                }
                if (LegacyPersonal.message(action, parts[3])) continue;
                MODEL.load(dim, parts[3]);
                if ("sync".equals(action)) LegacyPersonal.CACHE.areas(dim,parts[3]);
            } catch (RuntimeException e) {
                LegacyClientEvents.status("vizedit.client.invalid_data");
                continue;
            }
            token = parts[2];
            switch (action) {
                case "new": case "crosshairadd":
                    recording = busy = false;
                    easy("crosshairadd".equals(action));
                    break;
                case "editor":
                    ClassicEasyAdd.reset();
                    ClassicRecording.end();
                    recording = busy = false;
                    MODEL.select(null);
                    open(!ClassicMenuFlow.restoreRevision(MODEL) && !MODEL.areas().isEmpty());
                    break;
                case "bounds":
                    LegacyPersonal.setBounds(!bounds);
                    LegacyClientEvents.status(bounds ? "boundviz.message.boundary.visualization_2" : "boundviz.message.boundary.visualization");
                    break;
                case "finish":
                    if (!token.isEmpty()) open(false);
                    break;
                case "continue":
                    if (!token.isEmpty()) recordOutside();
                    break;
                case "saved": case "cancel":
                    recording = busy = false;
                    MODEL.select(null);
                    ClassicEasyAdd.reset();
                    if (isEditingScreen()) close();
                    break;
                default: break;
            }
        }
    }

    private static boolean isEditingScreen() {
        net.minecraft.client.gui.GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        return screen instanceof LegacyEditorScreen || screen instanceof LegacyEasyAddScreen;
    }

    static void leavePersonal() {
        // 服务器开始提供域名数据时丢弃个人会话，下一次同步将加载服务端数据。
        MODEL.reset();
        ClassicEasyAdd.reset();
        ClassicRecording.end();
        recording=busy=false;
        token="";
        if (isEditingScreen() || Minecraft.getMinecraft().currentScreen instanceof LegacyMenuScreen) close();
    }

    static void recordingPanel() {
        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD) {
            Minecraft.getMinecraft().displayGuiScreen(new LegacyEasyAddScreen());
        } else open(false);
    }

    static void easy(String... args) { easy(false, args); }

    static void easy(boolean crosshair, String... args) {
        try {
            String next = ClassicEasyAdd.apply(MODEL,args,LegacyClientEvents.player().posY,crosshair);
            recording = "record".equals(next);
            if (recording) recordOutside();
            else if ("save".equals(next)) save(ClassicEasyAdd.request(MODEL));
            else if ("cancel".equals(next)) close();
            else Minecraft.getMinecraft().displayGuiScreen(new LegacyEasyAddScreen());
        } catch (IllegalArgumentException e) {
            if (Minecraft.getMinecraft().currentScreen instanceof LegacyEasyAddScreen)
                ((LegacyEasyAddScreen)Minecraft.getMinecraft().currentScreen).error = e.getMessage();
            LegacyClientEvents.status(e.getMessage());
            adjustEasyAdd(e.getMessage());
        }
    }

    private static void adjustEasyAdd(String key) {
        if (ClassicEasyAdd.reselectMissingParent(MODEL, key)) {
            recording = false;
            Minecraft.getMinecraft().displayGuiScreen(new LegacyEasyAddScreen());
            return;
        }
        if (!ClassicEasyAdd.needsAdjustment(key)) return;
        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.REVIEW) easy("continue");
        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD) LegacyClientEvents.status("easyadd.record.adjust");
    }

    static void open(boolean select) {
        recording = false;
        Minecraft.getMinecraft().displayGuiScreen(new LegacyEditorScreen(select));
    }

    static void close() { Minecraft.getMinecraft().displayGuiScreen(null); }

    static void recordOutside() {
        recording = true;
        close();
        if (ClassicEasyAdd.isCrosshair()) LegacyClientEvents.literal(LegacyPersonal.tr("crosshairadd.record").replace("{0}", LegacyClientEvents.keyName()));
        else LegacyClientEvents.status("easyadd.message.area.vertex.record", LegacyClientEvents.keyName());
    }

    static void recordHere(Entity player) {
        if (!recording || player == null || !java.util.Objects.equals(currentDimension, MODEL.dimension())) return;
        if (ClassicEasyAdd.isCrosshair()) {
            int[] point = ClassicClientSurface.crosshair();
            if (point == null) {
                LegacyClientEvents.status("crosshairadd.miss");
                return;
            }
            ClassicEasyAdd.recordBlock(MODEL,point[0],point[1],point[2]);
        } else if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD) ClassicEasyAdd.recordBlock(MODEL,player.posX,player.posY,player.posZ);
        else MODEL.record(player.posX, player.posZ);
        LegacyClientEvents.status("easyadd.message.coordinate.record", " " + MODEL.draft().getAsJsonArray("vertices").size());
    }

    static void recordingHud(int width,int height) {
        if (!recording && ClassicRecording.operation() == null) return;
        JsonObject geometry = recording ? MODEL.draft() : ClassicRecording.overlay();
        String count = LegacyPersonal.tr("commandui.easyadd.record.count").replace("{0}", String.valueOf(geometry.getAsJsonArray("vertices").size()));
        String hint = LegacyPersonal.tr(ClassicEasyAdd.hintKey()).replace("{0}",LegacyClientEvents.keyName());
        int y = height-70;
        for (String line : new String[]{count,hint}) {
            String clipped = LegacyClientEvents.font().trimStringToWidth(line,width-8);
            LegacyClientEvents.font().drawStringWithShadow(clipped,4,y,0xffffffff);
            y += 11;
        }
    }

    static void save() {
        save(MODEL.request());
    }

    static void save(String request) {
        if (busy) return;
        if (LegacyPersonal.local()) {
            net.minecraft.entity.player.EntityPlayer player=LegacyClientEvents.player();
            if (!canEditPersonal()) {
                LegacyPersonal.leavePersonal();
                LegacyClientEvents.status("vizedit.client.invalid_session");
                return;
            }
            try {
                String author=player.getGameProfile().getName();
                LegacyPersonal.LOCAL.save(MODEL,request,author,ClassicEasyAdd.step()==ClassicEasyAdd.Step.REVIEW);
                recording=false;
                MODEL.select(null);
                ClassicEasyAdd.reset();
                close();
                LegacyClientEvents.status("vizedit.message.saved");
            } catch (java.io.IOException | RuntimeException invalid) {
                String key = ClassicLocalWorld.error(invalid);
                LegacyClientEvents.status(key);
                adjustEasyAdd(key);
            }
            return;
        }
        if (token.isEmpty()) return;
        busy = LegacyChannel.submit(MODEL.dimension() + "\n" + token + "\n" + request);
        submitted = System.nanoTime();
        if (!busy) LegacyClientEvents.status("vizedit.error.size");
    }

    static boolean canEditPersonal() {
        Entity player=LegacyClientEvents.player();
        return player!=null && connection!=null && connection==LegacyClientEvents.connection(Minecraft.getMinecraft())
                && ClassicAreas.dimension(player.dimension).equals(currentDimension) && !LegacyPeers.connected(connection);
    }

    static void render(Entity camera, float partialTicks) {
        JsonObject preview=ClassicMenuFlow.previewAt(MODEL.dimension());
        if (camera == null || (!bounds && !recording && ClassicRecording.operation()==null && preview==null) || MODEL.dimension()==null) return;
        double x = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partialTicks;
        double y = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partialTicks;
        double z = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partialTicks;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(-x, -y, -z);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDepthMask(false);
            GL11.glLineWidth(2);
            if (bounds) for (JsonObject area : MODEL.areas()) outline(area, y, false);
            if (preview!=null) outline(preview,y,true);
            if (recording) outline(MODEL.draft(), y, true);
            if (ClassicRecording.operation() != null) outline(ClassicRecording.overlay(), y, true);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void outline(JsonObject area, double y, boolean draft) {
        JsonArray points = area.getAsJsonArray("vertices");
        if (points == null || points.size() == 0) return;
        String tint = ClassicArea.string(area, "color");
        int color = tint != null && tint.matches("#[a-fA-F0-9]{6}") ? Integer.parseInt(tint.substring(1), 16) : 0x52cfec;
        if (draft) color = 0xffcf55;
        GL11.glColor3f(((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f);
        JsonElement range = area.get("altitude");
        JsonObject altitude = range != null && range.isJsonObject() ? range.getAsJsonObject() : null;
        double low = limit(altitude, "min", 0), high = limit(altitude, "max", 256);
        ring(points, Math.max(low, Math.min(y + 0.15, high)), draft);
        if (draft) return;
        ring(points, low, false);
        ring(points, high, false);
        GL11.glBegin(GL11.GL_LINES);
        for (JsonElement element : points) {
            JsonObject p = element.getAsJsonObject();
            double px = p.get("x").getAsDouble(), pz = p.get("z").getAsDouble();
            GL11.glVertex3d(px, low, pz);
            GL11.glVertex3d(px, high, pz);
        }
        GL11.glEnd();
    }

    private static double limit(JsonObject range, String key, double fallback) {
        return range == null || !range.has(key) || range.get(key).isJsonNull() ? fallback : range.get(key).getAsDouble();
    }

    private static void ring(JsonArray points, double y, boolean draft) {
        GL11.glBegin(draft ? GL11.GL_LINE_STRIP : GL11.GL_LINE_LOOP);
        for (JsonElement element : points) {
            JsonObject p = element.getAsJsonObject();
            GL11.glVertex3d(p.get("x").getAsDouble(), y, p.get("z").getAsDouble());
        }
        GL11.glEnd();
    }
}
