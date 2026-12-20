"""接入 1.16.5 的 Screen 控件注册、列表绘制和固定管线纹理接口。"""

import re


def adapt(source, name):
    source = source.replace(".setScreen(", ".openScreen(")
    # 覆写声明和 super 调用都要使用 1.16.5 的暂停方法名。
    source = source.replace("shouldPause()", "isPauseScreen()")
    # Yarn 1.16.5 尚未给控制列表背景纹理的布尔 setter 命名。
    source = source.replace("setRenderBackground(false)", "method_31322(false)")
    if name == "BookStackFactory.java":
        source = source.replace("book.setNbt(", "book.setTag(")
    # 1.16 的 Screen 只自动绘制通过 addButton 注册的控件，列表另由父界面绘制。
    source = re.sub(r"addDrawableChild\(((?:this\.)?(?:list|optionList))\)", r"addChild(\1)", source)
    source = source.replace("addDrawableChild(", "addButton(").replace("addSelectableChild(", "addChild(")
    if name in ("AreasHintConfigScreen.java", "AreaManagementScreen.java", "CommandUiScreen.java"):
        source = source.replace("extends Screen {", "extends areahint.gui.legacy.LegacyListScreen {")
    # 旧版条目只需要 children() 分发事件，没有独立的无障碍选择接口。
    source = source.replace("import net.minecraft.client.gui.Selectable;\n", "")
    return re.sub(r"\s*@Override\s+public List<\? extends (?:net\.minecraft\.client\.gui\.)?"
                  r"Selectable> selectableChildren\(\) \{\s*return [^;]*;\s*\}", "", source)


def gui_template(source):
    source = source.replace("RenderSystem.setShader(net.minecraft.client.render.GameRenderer::getPositionTexShader);",
                            "RenderSystem.enableTexture();")
    source = source.replace("RenderSystem.setShaderColor(", "RenderSystem.color4f(")
    source = source.replace("RenderSystem.setShaderTexture(0, id);",
                            "MinecraftClient.getInstance().getTextureManager().bindTexture(id);")
    # 旧版 RenderSystem 不管理裁剪状态，沿用共享的裁剪框栈恢复嵌套窗口。
    source = source.replace("RenderSystem.enableScissor(", "enableGlScissor(")
    source = source.replace("RenderSystem.disableScissor()", "GL11.glDisable(GL11.GL_SCISSOR_TEST)")
    return source.replace("    public static void disableScissor()", """
    private static void enableGlScissor(int x, int y, int width, int height) {
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x, y, width, height);
    }

    public static void disableScissor()""")
