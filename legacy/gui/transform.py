"""在已选择 Stonecutter 分支的客户端源文件上应用 1.18–1.19 的 GUI 接口。"""

import re
from pathlib import Path

from gui import gui116


HELPER = "areahint.gui.legacy."
CONTEXT = r"\b(context|drawContext)"


def adapt_drawing(source):
    source = source.replace("net.minecraft.client.gui.DrawContext", "net.minecraft.client.util.math.MatrixStack")
    source = re.sub(r"\bDrawContext\b", "MatrixStack", source)
    source = re.sub(CONTEXT + r"\.getMatrices\(\)", r"\1", source)
    source = re.sub(CONTEXT + r"\.getScaledWindowWidth\(\)",
                    "net.minecraft.client.MinecraftClient.getInstance().getWindow().getScaledWidth()", source)
    # 这些调用的第一个参数一直是字体实例，旧版 TextRenderer 自己接收 MatrixStack。
    source = re.sub(CONTEXT + r"\.drawTextWithShadow\(([\w.]+),", r"\2.drawWithShadow(\1,", source)
    source = re.sub(CONTEXT + r"\.drawText\(([\w.]+), ([^\n]+?), false\);", r"\2.draw(\1, \3);", source)
    source = re.sub(CONTEXT + r"\.drawOrderedTooltip\([\w.]+,", r"renderOrderedTooltip(\1,", source)
    for method, replacement in {
        "fill": "net.minecraft.client.gui.DrawableHelper.fill",
        "drawCenteredTextWithShadow": HELPER + "LegacyGui.centered",
        "drawTextWrapped": HELPER + "LegacyGui.wrapped",
        "drawTexture": HELPER + "LegacyGui.texture",
    }.items():
        source = re.sub(CONTEXT + rf"\.{method}\(", replacement + r"(\1, ", source)
    source = re.sub(CONTEXT + r"\.(enableScissor|disableScissor)\(", HELPER + r"LegacyGui.\2(", source)
    return source


def adapt_widgets(source, version):
    # 1.19.4 引入新的焦点导航；先前的文本框要走自己的公开焦点方法。
    if version < (1, 19, 4):
        source = re.sub(r"\.setFocused\((true|false)\)", r".setTextFieldFocused(\1)", source)
        # 旧版将 x/y 暴露为公有字段，1.19.3 使用单轴 setter。
        def move(match):
            widget, x, y = match.groups()
            if version >= (1, 19, 3):
                return f"{widget}.setX({x}); {widget}.setY({y});"
            return f"{widget}.x = {x}; {widget}.y = {y};"
        source = re.sub(r"([\w.$]+)\.setPosition\(([^,\n]+), ([^;\n]+)\);", move, source)
    if version < (1, 19, 3):
        source = source.replace("ButtonWidget.builder(", HELPER + "LegacyButtonBuilder.builder(")
        source = source.replace("import net.minecraft.client.gui.tooltip.Tooltip;", "")
        source = re.sub(r"\.build\(\);\s*this\.button\.setTooltip\(Tooltip\.of\((.+?)\)\);",
                        r".tooltip(\1).build();", source)
        if ".setPlaceholder(" in source:
            source = source.replace("new TextFieldWidget(", "new " + HELPER + "LegacyTextField(")
            source = re.sub(r"([\w.]+)\.setPlaceholder\(", r"((" + HELPER + r"LegacyTextField) \1).setPlaceholder(", source)
        source = re.sub(r"\b(button|field|brushWidthSlider)\.get([XY])\(\)",
                        lambda m: f"{m[1]}.{m[2].lower()}", source)
        source = source.replace("mouseX - getX()", "mouseX - this.x")
    if version < (1, 19):
        source = source.replace("net.minecraft.screen.ScreenTexts", "net.minecraft.client.gui.screen.ScreenTexts")
        source = source.replace("this.clearAndInit()", "this.init(this.client, this.width, this.height)")
        # moveCursorTo 会按文本长度夹紧位置，同时保留 Shift 选区。
        source = source.replace("selectionManager.moveCursorToStart(", "selectionManager.moveCursorTo(0, ")
        source = source.replace("selectionManager.moveCursorToEnd(", "selectionManager.moveCursorTo(Integer.MAX_VALUE, ")
    return source


def apply(root: Path, version: str):
    numbers = tuple(map(int, version.split(".")))
    java = root / "client/java"
    for path in java.rglob("*.java"):
        source = path.read_text(encoding="utf-8")
        updated = adapt_widgets(adapt_drawing(source), numbers)
        if path.name == "GuiMatrixCompat.java" and numbers < (1, 19, 3):
            # 1.19.3 起 MatrixStack 才使用 JOML 和 RotationAxis。
            updated = updated.replace("net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(",
                                      "net.minecraft.util.math.Vec3f.POSITIVE_Z.getDegreesQuaternion(")
        if path.name == "TitleFontTexture.java":
            updated = updated.replace("LegacyGui.texture(", "LegacyGui.tintedTexture(")
            # 1.19.4 及更早的 destroyTexture 只删显卡 ID，关闭动态纹理才能同时释放本机像素并复位 ID。
            updated = updated.replace("MinecraftClient.getInstance().getTextureManager().destroyTexture(atlas.id);",
                                      "atlas.texture.close();")
            if numbers == (1, 16, 5):
                updated = updated.replace("image.setColor(", "image.setPixelColor(")
                updated = updated.replace("RenderSystem.setShaderColor(", "RenderSystem.color4f(")
        if numbers < (1, 18, 2) and (re.search(r"extends (?:\w+)?Screen\b", updated)
                                      or path.name in ("BookDescriptionScreenUtil.java", "DescriptionKeyHandler.java")):
            updated = re.sub(r"(?<![\w.])close\(\)|(?<=\bthis\.)close\(\)|(?<=\bsuper\.)close\(\)|(?<=\bscreen\.)close\(\)",
                             "onClose()", updated).replace("this::close", "this::onClose")
        if path.name == "TranslationStorageMixin.java" and numbers < (1, 19, 4):
            updated = updated.replace("String key, String fallback,", "String key,")
        if path.name == "DisconnectedScreenMixin.java":
            # 旧版朗读标题只有「连接中断」，含下载地址的正文保存在独立的 reason 字段。
            updated = updated.replace("    @Unique\n", "    @org.spongepowered.asm.mixin.Shadow\n"
                                      "    @org.spongepowered.asm.mixin.Final\n    private Text reason;\n\n    @Unique\n", 1)
            updated = updated.replace("getNarratedTitle().getString()", "reason.getString()")
            # 旧版窗口缩放时重新调用 init，下载按钮随原版控件一起重建。
            updated = re.sub(r'\s*@Inject\(method = "initTabNavigation".*?\n    \}', "", updated, flags=re.S)
        if numbers == (1, 16, 5):
            updated = gui116.adapt(updated, path.name)
        if updated != source:
            path.write_text(updated, encoding="utf-8")

    destination = java / "areahint/gui/legacy"
    destination.mkdir(parents=True, exist_ok=True)
    templates = ["LegacyGui.java"]
    if numbers == (1, 16, 5):
        templates.append("LegacyListScreen.java")
    if numbers < (1, 19, 3):
        templates.extend(["LegacyButtonBuilder.java", "LegacyTextField.java"])
    for template in templates:
        content = Path(__file__).with_name(template).read_text(encoding="utf-8")
        if numbers < (1, 19, 3):
            content = content.replace("::getPositionTexProgram", "::getPositionTexShader")
        if numbers == (1, 16, 5) and template == "LegacyGui.java":
            content = gui116.gui_template(content)
        (destination / template).write_text(content, encoding="utf-8")
