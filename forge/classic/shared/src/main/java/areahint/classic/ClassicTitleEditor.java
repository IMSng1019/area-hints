package areahint.classic;

import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleTiming;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

/** 桥接经典版菜单与共用编辑器，预览画布按真实游戏窗口排版，再缩放至面板。 */
final class ClassicTitleEditor implements TitleEditorPanel.Canvas, ClassicHud.Painter {
    final TitleEditorPanel panel;
    private final ClassicMenuFlow ui;
    private final ConfigData outerDraft;
    private final TitleFontStore.Draft pendingFont;
    private final ClassicHud preview;
    private final boolean cpu;
    private ClassicMenuLayout.Paint paint;
    private int width, height;

    ClassicTitleEditor(ClassicMenuFlow ui,ConfigData outerDraft,TitleFontStore.Draft pendingFont) {
        this.ui = ui;
        this.outerDraft = outerDraft;
        this.pendingFont = pendingFont;
        ClassicHud hud = ui.host.hud();
        // 只借用客户端画笔和素材库，预览帧及播放头仍取自编辑器。
        preview = hud == null ? new ClassicHud() : hud;
        boolean live = ui.host.inWorld() && hud != null && hud.context() != null;
        TitleFont font = ClassicClientSettings.titleFont();
        ConfigData active = ClassicClientSettings.get();
        cpu = "CPU".equals(active.getHintRender());
        panel = new TitleEditorPanel(active,font == null ? "Minecraft" : font.name(),live,ui::t);
        ui.host.clipboard(panel);
        panel.fonts(ClassicClientSettings.titleFonts.names());
        if (hud != null) hud.attach(panel,ui.host,this::pastePath);
        panel.projects(ClassicClientSettings.configDir(),() -> panel.fonts(ClassicClientSettings.titleFonts.names()));
        if (live) panel.liveContext(hud.context());
    }

    // 无原生文件选择器的旧版复用游戏文本框，取消后原样返回当前工程。
    private void pastePath() {
        ui.input(ui.t("areahint.title_editor.asset_path"),"",4096,value -> {
            String name=value.trim();
            if (name.length()>=2 && name.startsWith("\"") && name.endsWith("\"")) name=name.substring(1,name.length()-1);
            try {
                Path path=Paths.get(name);
                if (!path.isAbsolute()) { ui.showError("areahint.title_editor.asset_path"); return; }
                ui.back();
                panel.importFiles(Collections.singletonList(path));
            } catch (InvalidPathException badPath) {
                ui.showError("areahint.title_editor.asset_path");
            }
        });
    }

    void draw(ClassicMenuLayout.Paint paint,int width,int height,int mx,int my) {
        this.paint = paint;
        this.width = width;
        this.height = height;
        // 主菜单也持有 HUD，逐帧检查实际世界，断线时让面板立即清除临时背景。
        panel.sceneSource(ui.host.inWorld(), () -> {
            int w = paint.framebufferWidth(), h = paint.framebufferHeight();
            return areahint.titleeditor.TitleScene.read(w, h, data -> GL11.glReadPixels(
                    0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, data));
        });
        panel.draw(this,width,height,mx,my,System.nanoTime()/1_000_000L);
    }

    void press(int x,int y,int button,boolean ctrl,boolean shift,boolean alt) {
        TitleEditorPanel.Action action = panel.press(x,y,button,System.nanoTime()/1_000_000L,ctrl,shift,alt);
        if (action == TitleEditorPanel.Action.CANCEL) ui.back();
        if (action != TitleEditorPanel.Action.APPLY) return;
        // 只提交编辑器负责的字段，外层尚未确认的其他选项仍由外层控制。
        ConfigData next = ClassicClientSettings.get().copy();
        panel.mergeInto(next);
        try {
            ClassicClientSettings.save(next);
        } catch (IOException | SecurityException error) {
            panel.failed();
            return;
        }
        // 确认落盘后再终止旧工程的音轨和队列，保存失败仍可继续编辑或取消。
        if (panel.draft().switched() && ui.host.hud() != null) ui.host.hud().projectApplied();
        panel.draft().mergeInto(outerDraft,pendingFont);
        ui.back();
    }

    @Override public int width(String value) { return paint.width(value); }
    @Override public int fontHeight() { return paint.fontHeight(); }
    @Override public void box(int l,int t,int r,int b,int color) { paint.box(l,t,r,b,color); }
    @Override public void text(String value,int x,int y,int color) { paint.text(value,x,y,color); }

    @Override public void preview(int x,int y,int w,int h,String titleSize,String subtitleSize,
                                  TitleTiming.Frame frame,long elapsedMs) {
        if (w <= 0 || h <= 0 || width <= 0 || height <= 0) return;
        int pixelsX = paint.framebufferWidth(), pixelsY = paint.framebufferHeight();
        if (pixelsX <= 0 || pixelsY <= 0) return;
        // 裁剪区使用从左下角开始的物理像素，避免长域名和多行副字幕覆盖时间轴。
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(x*pixelsX/width,(height-y-h)*pixelsY/height,w*pixelsX/width,h*pixelsY/height);
            GL11.glTranslatef(x,y,0);
            GL11.glScalef((float)w/width,(float)h/height,1);
            if (panel.zoom() > 1) {
                GL11.glScalef(panel.zoom(),panel.zoom(),1);
                GL11.glTranslatef(-panel.viewX(),-panel.viewY(),0);
            }
            TitleFont font = ClassicClientSettings.titleFonts.resolve(panel.draft().fontId(), ClassicClientSettings.titleFonts.current());
            preview.drawSequence(this,width,height,titleSize,subtitleSize,cpu,panel.frames(elapsedMs),panel::bounds,font);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    @Override public void box(float x,float y,float w,float h,int color) {
        paint.box(Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+h),color);
    }

    @Override public void text(String value,float x,float y,float scale,int color) {
        glyph(value,x,y,scale,color,true);
    }

    @Override public void glyph(String value,float x,float y,float scale,int color,boolean shadow) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x,y,0);
            GL11.glScalef(scale,scale,1);
            if (shadow) paint.text(value,0,0,color);
            else paint.plain(value,0,0,color);
        } finally { GL11.glPopMatrix(); }
    }
}
