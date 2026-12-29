"""不启动 Minecraft，检查两套源码的命令入口、渲染器切换和提示音去重。"""

import json
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]
SOURCE_TREES = (ROOT / "src", ROOT / "modern/src")


class CompatRegressions(unittest.TestCase):
    def test_debug_status_uses_distinct_localized_messages(self):
        enabled = "debug.message.general_5"
        disabled = "debug.message.general_6"
        for source in SOURCE_TREES:
            with self.subTest(source=source):
                command = (source / "main/java/areahint/command/DebugCommand.java").read_text("utf-8")
                status = command.split("private static int showDebugStatus", 1)[1]
                self.assertIn(f'"{enabled}"', status)
                self.assertIn(f'"{disabled}"', status)

        languages = ROOT / "src/main/resources/assets/areas-hint/lang"
        for language in languages.glob("*.json"):
            with self.subTest(language=language.name):
                messages = json.loads(language.read_text("utf-8-sig"))
                self.assertNotEqual(messages[enabled], messages[disabled])

    def test_named_shrink_selection_loads_current_player_areas(self):
        for source in SOURCE_TREES:
            with self.subTest(source=source):
                manager = (source / "client/java/areahint/shrinkarea/ShrinkAreaManager.java").read_text("utf-8")
                selection = manager.split("public void selectAreaByName", 1)[1]
                selection = selection.split("public void handleAreaSelection", 1)[0]
                self.assertIn("getModifiableAreas()", selection)
                self.assertNotIn("availableAreas", selection)

    def test_renderer_switch_clears_previous_title(self):
        for source, minecraft in zip(SOURCE_TREES, ("MinecraftClient", "Minecraft")):
            with self.subTest(source=source), tempfile.TemporaryDirectory() as temp:
                sources = {
                    f"net/minecraft/client/{minecraft}.java": f"""
                package net.minecraft.client;
                public class {minecraft} {{
                    public static {minecraft} getInstance() {{ return new {minecraft}(); }}
                }}
                """,
                    "areahint/AreashintClient.java": """
                package areahint;
                public class AreashintClient {
                    public static final AreashintClient LOGGER = new AreashintClient();
                    public void info(String message) {}
                    public void warn(String message, Object arg) {}
                }
                """,
                    "areahint/config/ClientConfig.java": """
                package areahint.config;
                public class ClientConfig {
                    public static String mode = "OpenGL";
                    public static String getHintRender() { return mode; }
                }
                """,
                    "areahint/titleeditor/TitleContext.java": """
                package areahint.titleeditor;
                public class TitleContext { public static class Part {} }
                """,
                    "areahint/titleeditor/TitleProject.java": """
                package areahint.titleeditor;
                public class TitleProject { public enum Visit { FIRST, RETURN } }
                """,
                    "areahint/render/RendererProbe.java": f"""
                package areahint.render;
                import areahint.config.ClientConfig;
                import net.minecraft.client.{minecraft};
                import java.util.HashMap;
                import java.util.Map;

                abstract class TitleHudRenderer implements RenderManager.IRender {{
                    void renderParts(String title, java.util.List<areahint.titleeditor.TitleContext.Part> parts,
                                     String subtitle, String subtitleColor) {{}}
                    void showProject(areahint.titleeditor.TitleProject project, areahint.titleeditor.TitleContext context,
                                     areahint.titleeditor.TitleProject.Visit visit) {{}}
                }}
                class TestRender extends TitleHudRenderer {{
                    static final Map<Class<?>, String> titles = new HashMap<>();
                    public void renderTitle(String title, String color, String subtitle, String subtitleColor) {{
                        titles.put(getClass(), title);
                    }}
                    public void clearTitle() {{ titles.remove(getClass()); }}
                }}
                class CPURender extends TestRender {{ CPURender({minecraft} client) {{}} }}
                class GLRender extends TestRender {{ GLRender({minecraft} client) {{}} }}
                class VulkanRender extends TestRender {{ VulkanRender({minecraft} client) {{}} }}
                class VulkanModCompat {{
                    static boolean usable;
                    static boolean isUsable() {{ return usable; }}
                }}

                public class RendererProbe {{
                    public static void main(String[] args) {{
                        RenderManager manager = new RenderManager();
                        manager.showAreaTitle("OpenGL");
                        ClientConfig.mode = "Vulkan";
                        manager.updateRenderMode();
                        expect(GLRender.class, "OpenGL");

                        ClientConfig.mode = "CPU";
                        manager.updateRenderMode();
                        expect(GLRender.class, null);
                        manager.showAreaTitle("CPU");
                        manager.updateRenderMode();
                        expect(CPURender.class, "CPU");

                        VulkanModCompat.usable = true;
                        ClientConfig.mode = "Vulkan";
                        manager.updateRenderMode();
                        expect(CPURender.class, null);
                        manager.showAreaTitle("Vulkan");
                        VulkanModCompat.usable = false;
                        manager.updateRenderMode();
                        expect(VulkanRender.class, null);
                        manager.showAreaTitle("OpenGL fallback");
                        expect(GLRender.class, "OpenGL fallback");
                    }}

                    private static void expect(Class<?> renderer, String title) {{
                        if (!java.util.Objects.equals(title, TestRender.titles.get(renderer))) {{
                            throw new AssertionError(renderer.getSimpleName() + ": " + TestRender.titles);
                        }}
                    }}
                }}
                """,
                }
                self.run_probe(Path(temp), sources, [source / "client/java/areahint/render/RenderManager.java"],
                               "areahint.render.RendererProbe")

    def test_only_a_real_domain_change_plays_the_sound(self):
        for source in SOURCE_TREES:
            with self.subTest(source=source), tempfile.TemporaryDirectory() as temp:
                modern = source == ROOT / "modern/src"
                identifier = "net.minecraft.resources" if modern else "net.minecraft.util"
                minecraft = "Minecraft" if modern else "MinecraftClient"
                context = "GuiGraphicsExtractor" if modern else "DrawContext"
                scaled = "GuiScaled" if modern else "Scaled"
                # 保留三个真实后端、HUD 回调、播放时钟和声音追踪器，仅替换游戏入口、画笔和音频输出。
                sources = {
                    f"{identifier.replace('.', '/')}/Identifier.java": f"""
                    package {identifier};
                    public record Identifier(String value) {{}}
                    """,
                    "areahint/data/AreaData.java": """
                    package areahint.data;
                    public record AreaData(String name) { public String getName() { return name; } }
                    """,
                    "areahint/soundevent/TitleAudioClient.java": """
                    package areahint.soundevent;
                    import areahint.titleeditor.*;
                    public class TitleAudioClient {
                        public static int generation;
                        public static int generation() { return generation; }
                        public static TitleAudio.Clip prompt(TitleProject p, TitleContext c, TitleProject.Visit visit) {
                            return null;
                        }
                        public static void update(TitleSequence sequence, long ms) { sequence.advance(ms); }
                        public static void stop(TitleSequence sequence) {}
                    }
                    """,
                    "areahint/soundevent/SoundEventManager.java": """
                    package areahint.soundevent;
                    public class SoundEventManager {
                        public static int count;
                        public static void playConfiguredSound() { count++; }
                    }
                    """,
                    # 独立编译只隔离 Gson 读写，使用实际的工程、取值和连续播放代码。
                    "com/google/gson/JsonObject.java": "package com.google.gson; public class JsonObject {}",
                    "com/google/gson/JsonElement.java": "package com.google.gson; public class JsonElement {}",
                    "areahint/titleeditor/TitleProjectCodec.java": """
                    package areahint.titleeditor;
                    import com.google.gson.*;
                    class TitleProjectCodec {
                        static TitleProject read(JsonElement e) { throw new AssertionError(); }
                        static JsonObject write(TitleProject p) { throw new AssertionError(); }
                    }
                    """,
                    # 本探针只播放无图片工程，确认旧路径不读取本地原稿或初始化素材库。
                    "areahint/titleeditor/TitleArtwork.java": """
                    package areahint.titleeditor;
                    class TitleMedia {}
                    class TitleArtwork {
                        int width, height, frames = 1, frameMs = 100;
                        static boolean same(TitleArtwork a, TitleArtwork b) { return a == b; }
                        float motion(long ms, long duration, boolean vertical) { throw new AssertionError(); }
                        boolean missing(long ms, TitleMedia media) { throw new AssertionError(); }
                        java.awt.image.BufferedImage frame(long ms, TitleMedia media) { throw new AssertionError(); }
                    }
                    """,
                    "areahint/config/ClientConfig.java": """
                    package areahint.config;
                    import areahint.titleeditor.*;
                    public class ClientConfig {
                        public static String mode = "OpenGL";
                        public static boolean isEnabled() { return true; }
                        public static String getHintRender() { return mode; }
                        public static String getTitleSize() { return "medium"; }
                        public static String getSubtitleSize() { return "auto"; }
                        public static Object titleFont() { return "project.ttf"; }
                        public static TitleProject getTitleProject() {
                            return new TitleProject(new TitleTiming(0, 5000, 300));
                        }
                    }
                    """,
                    "areahint/AreashintClient.java": """
                    package areahint;
                    public class AreashintClient {
                        public static final AreashintClient LOGGER = new AreashintClient();
                        public void info(String message, Object... args) {}
                        public void warn(String message, Object... args) {}
                    }
                    """,
                    f"net/minecraft/client/{minecraft}.java": f"""
                    package net.minecraft.client;
                    public class {minecraft} {{
                        public Object player = new Object();
                        public boolean isPaused() {{ return false; }}
                        public static {minecraft} getInstance() {{ return new {minecraft}(); }}
                        public {minecraft} getWindow() {{ return this; }}
                        public int get{scaled}Width() {{ return 640; }}
                        public int get{scaled}Height() {{ return 360; }}
                    }}
                    """,
                    f"net/minecraft/client/gui/{context}.java": f"""
                    package net.minecraft.client.gui;
                    public class {context} {{}}
                    """,
                    "net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents.java": """
                    package net.fabricmc.fabric.api.client.event.lifecycle.v1;
                    public class ClientTickEvents {
                        public static final ClientTickEvents END_CLIENT_TICK = new ClientTickEvents();
                        public void register(java.util.function.Consumer<Object> tick) {
                            areahint.titleeditor.SoundProbe.ticks.add(() -> tick.accept(null));
                        }
                    }
                    """,
                    "areahint/render/TitlePreviewRenderer.java": """
                    package areahint.render;
                    class VulkanModCompat { static boolean isUsable() { return true; } }
                    class TitlePreviewRenderer {
                        static void drawFrame(Object... args) {
                            if (!"project.ttf".equals(args[12])) throw new AssertionError("HUD font");
                            if (!args[3].equals(areahint.titleeditor.SoundProbe.parts))
                                throw new AssertionError("HUD title colors");
                            areahint.titleeditor.SoundProbe.draws++;
                        }
                        static void drawSequence(Object... args) {
                            if (!"project.ttf".equals(args[7])) throw new AssertionError("sequence font");
                            if (((java.util.List<?>) args[3]).isEmpty()) throw new AssertionError("empty frame");
                            areahint.titleeditor.SoundProbe.parallel = ((java.util.List<?>) args[3]).size();
                            areahint.titleeditor.SoundProbe.draws++;
                        }
                    }
                    """,
                    "areahint/titleeditor/SoundProbe.java": f"""
                    package areahint.titleeditor;
                    import {identifier}.Identifier;
                    import areahint.config.ClientConfig;
                    import areahint.data.AreaData;
                    import areahint.render.RenderManager;
                    import areahint.soundevent.*;
                    import java.util.*;

                    public class SoundProbe {{
                        public static final List<Runnable> frames = new ArrayList<>(), ticks = new ArrayList<>();
                        public static List<TitleContext.Part> parts;
                        public static int draws, parallel;

                        public static void main(String[] args) {{
                            RenderManager hud = new RenderManager();
                            Identifier world = new Identifier("minecraft:overworld");
                            TitleTiming timing = ClientConfig.getTitleProject().timing();
                            PreviewTransport preview = new PreviewTransport(timing);
                            int expected = 0;
                            for (String mode : List.of("CPU", "OpenGL", "Vulkan")) {{
                                ClientConfig.mode = mode;
                                hud.updateRenderMode();
                                preview.seek(0, timing);
                                preview.toggle(0, timing);
                                parts = List.of(new TitleContext.Part("shared", "#FFFFFF"));
                                for (int i = 0; i < 60; i++) {{
                                    DomainSoundTracker.update(new AreaData("north"), world);
                                    hud.showAreaTitle("shared", "#FFFFFF", "sub", null);
                                    ticks.forEach(Runnable::run);
                                    frames.forEach(Runnable::run);
                                    if (draws != ++expected) throw new AssertionError("HUD " + mode);
                                    if (i < 30) preview.advance(20 * i, timing);
                                    else preview.seek((60 - i) * 50, timing);
                                    if (!TitlePlayback.visible(timing.at(preview.position())))
                                        throw new AssertionError("preview " + mode);
                                    expect(1);
                                }}
                                parts = List.of(new TitleContext.Part("parent", "FLASH_BW_ALL"),
                                        new TitleContext.Part("·", "#FFFFFF"),
                                        new TitleContext.Part("child", "FLASH_RAINBOW_CHAR"));
                                hud.showAreaParts("parent§f·child", parts, "sub", "FLASH_BW_CHAR");
                                frames.forEach(Runnable::run);
                                if (draws != ++expected) throw new AssertionError("HUD path " + mode);
                                TitleContext entry = TitleContext.create("world", "sky", null, "full",
                                        new TitleContext.Node("north", 1, null, "shared", null, "sub", null), n -> null);
                                for (TitleProject.Mode crossing : TitleProject.Mode.values()) {{
                                    TitleProject project = ClientConfig.getTitleProject();
                                    project.mode = crossing;
                                    hud.showProject(project, entry, TitleProject.Visit.FIRST);
                                    hud.showProject(project, entry, TitleProject.Visit.RETURN);
                                    ticks.forEach(Runnable::run);
                                    frames.forEach(Runnable::run);
                                    if (draws != ++expected) throw new AssertionError("sequence " + crossing);
                                    expect(1);
                                }}
                                // 新工程即使没有音轨，也不能把前一份工程的静音队列混到下一次到达。
                                TitleProject next = ClientConfig.getTitleProject();
                                next.mode = TitleProject.Mode.PARALLEL;
                                hud.clearAreaTitle();
                                hud.showProject(next, entry, TitleProject.Visit.FIRST);
                                TitleAudioClient.generation++;
                                hud.showProject(next, entry, TitleProject.Visit.RETURN);
                                frames.forEach(Runnable::run);
                                if (draws != ++expected || parallel != 1)
                                    throw new AssertionError("stale project " + mode + ": " + parallel);
                                hud.clearAreaTitle();
                                frames.forEach(Runnable::run);
                                if (draws != expected) throw new AssertionError("clear " + mode);
                                expect(1);
                            }}
                            // 同一联合域名的另一真实区域仍应响一次，新维度和重连各计算一次。
                            DomainSoundTracker.update(new AreaData("south"), world);
                            hud.showAreaTitle("shared");
                            DomainSoundTracker.update(new AreaData("south"), world);
                            expect(2);
                            Identifier nether = new Identifier("minecraft:the_nether");
                            DomainSoundTracker.update(new AreaData("south"), nether);
                            DomainSoundTracker.update(new AreaData("south"), nether);
                            expect(3);
                            DomainSoundTracker.reset();
                            expect(3);
                            DomainSoundTracker.update(new AreaData("south"), nether);
                            expect(4);
                            // 被音轨接管时仍更新去重身份，重载或切回原配置不重播。
                            DomainSoundTracker.update(new AreaData("timeline"), nether, true);
                            DomainSoundTracker.update(new AreaData("timeline"), nether);
                            expect(4);
                            DomainSoundTracker.update(new AreaData("legacy"), nether);
                            expect(5);
                        }}

                        private static void expect(int count) {{
                            if (SoundEventManager.count != count)
                                throw new AssertionError("sounds " + SoundEventManager.count + " != " + count);
                        }}
                    }}
                    """,
                }
                package = "areahint.render" if modern else "net.fabricmc.fabric.api.client.rendering.v1"
                callback = "HudRegistration" if modern else "HudRenderCallback"
                sources[f"{package.replace('.', '/')}/{callback}.java"] = f"""
                    package {package};
                    import net.minecraft.client.gui.{context};
                    public class {callback} {{
                        public static final {callback} EVENT = new {callback}();
                        public static void register({"String id, " if modern else ""}java.util.function.BiConsumer<{context}, Float> frame) {{
                            areahint.titleeditor.SoundProbe.frames.add(() -> frame.accept(new {context}(), 0f));
                        }}
                    }}
                """
                client = source / "client/java/areahint"
                common = ROOT / "src/main/java/areahint/titleeditor"
                java_files = [client / "soundevent/DomainSoundTracker.java", common / "TitlePlayback.java",
                              common / "TitleTiming.java", common / "PreviewTransport.java"]
                java_files.extend(common / f"{name}.java" for name in (
                    "TitleProject", "TitleContext", "TitleSequence", "TitleComponents", "TitleTimeline", "TitleAnimation", "TitleFollow", "TitleBackdrop",
                    "TitleUnits", "TitleFormat", "TitleColor", "TitleGradient", "TitleTypeset", "TitleLayout", "TitleAudio", "TitleSlices"))
                java_files.extend(common.parent / "font" / f"{name}.java" for name in (
                    "TitleFont", "TitleSprites", "TitleGlyphMasks"))
                java_files.extend(client / f"render/{name}.java" for name in (
                    "RenderManager", "TitleHudRenderer", "GLRender", "CPURender", "VulkanRender"))
                self.run_probe(Path(temp), sources, java_files, "areahint.titleeditor.SoundProbe")

    def test_vulkanmod_without_the_optional_chunk_adapter(self):
        # 1.20.4 的 0.4.7 有核心 Renderer，无后续版本的区块适配类，探测不得提前初始化显卡。
        for source in SOURCE_TREES:
            with self.subTest(source=source), tempfile.TemporaryDirectory() as temp:
                sources = {
                    "areahint/platform/ModPlatform.java": """
                    package areahint.platform;
                    public class ModPlatform { public static boolean isModLoaded(String id) { return id.equals("vulkanmod"); } }
                    """,
                    "net/fabricmc/loader/api/FabricLoader.java": """
                    package net.fabricmc.loader.api;
                    public class FabricLoader {
                        public static FabricLoader getInstance() { return new FabricLoader(); }
                        public boolean isModLoaded(String id) { return id.equals("vulkanmod"); }
                    }
                    """,
                    "net/vulkanmod/Initializer.java": "package net.vulkanmod; public class Initializer {}",
                    "net/vulkanmod/vulkan/Renderer.java": """
                    package net.vulkanmod.vulkan;
                    public class Renderer {
                        static { System.setProperty("renderer.started", "true"); }
                    }
                    """,
                    "areahint/AreashintClient.java": """
                    package areahint;
                    import areahint.render.VulkanModCompat;
                    public class AreashintClient {
                        public static final AreashintClient LOGGER = new AreashintClient();
                        public void info(String message, Object... args) {}
                        public void warn(String message, Object... args) {}
                        public static void main(String[] args) {
                            if (!VulkanModCompat.isUsable()) throw new AssertionError("0.4.7");
                            if (Boolean.getBoolean("renderer.started")) throw new AssertionError("early renderer init");
                        }
                    }
                    """,
                }
                self.run_probe(Path(temp), sources, [source / "client/java/areahint/render/VulkanModCompat.java"],
                               "areahint.AreashintClient")

    def test_title_texture_upload_release_and_recreation(self):
        # 用计数器替代游戏纹理管理器，实际执行两套平台的更新、槽位选择和释放方法。
        for source in SOURCE_TREES:
            with self.subTest(source=source), tempfile.TemporaryDirectory() as temp:
                modern = source == ROOT / "modern/src"
                client = "Minecraft" if modern else "MinecraftClient"
                context = "GuiGraphicsExtractor" if modern else "DrawContext"
                image = "DynamicTexture" if modern else "NativeImageBackedTexture"
                textures = "net.minecraft.client." + ("renderer.texture" if modern else "texture")
                identifiers = "net.minecraft.resources" if modern else "net.minecraft.util"
                sources = {
                    "areahint/Areashint.java": """
                    package areahint;
                    public class Areashint { public static final String MOD_ID = "areas-hint"; }
                    """,
                    "areahint/util/GuiMatrixCompat.java": """
                    package areahint.util;
                    public class GuiMatrixCompat {
                        public static void push(Object ctx) {}
                        public static void pop(Object ctx) {}
                        public static void translate(Object ctx, float x, float y) {}
                        public static void scale(Object ctx, float x, float y) {}
                    }
                    """,
                    "net/minecraft/client/renderer/RenderPipelines.java": """
                    package net.minecraft.client.renderer;
                    public class RenderPipelines { public static final int GUI_TEXTURED = 1; }
                    """,
                    "com/mojang/blaze3d/systems/RenderSystem.java": """
                    package com.mojang.blaze3d.systems;
                    public class RenderSystem {
                        public static void enableBlend() {}
                        public static void disableBlend() {}
                        public static void defaultBlendFunc() {}
                        public static void setShaderColor(float... args) {}
                    }
                    """,
                    f"net/minecraft/client/gui/{context}.java": f"""
                    package net.minecraft.client.gui;
                    public class {context} {{ public void {"blit" if modern else "drawTexture"}(Object... args) {{}} }}
                    """,
                    f"{identifiers.replace('.', '/')}/Identifier.java": f"""
                    package {identifiers};
                    public record Identifier(String value) {{
                        public static Identifier tryParse(String s) {{ return new Identifier(s); }}
                        public static Identifier fromNamespaceAndPath(String ns, String id) {{ return tryParse(ns+":"+id); }}
                    }}
                    """,
                    f"net/minecraft/client/{client}.java": f"""
                    package net.minecraft.client;
                    import java.util.*;
                    public class {client} {{
                        public static final Set<Object> ids = new HashSet<>();
                        public static {client} getInstance() {{ return new {client}(); }}
                        public {client} getTextureManager() {{ return this; }}
                        public void {"register" if modern else "registerTexture"}(Object id, Object texture) {{
                            if (!ids.add(id)) throw new AssertionError("repeated registration");
                        }}
                        public void {"release" if modern else "destroyTexture"}(Object id) {{
                            if (!ids.remove(id)) throw new AssertionError("double release");
                        }}
                    }}
                    """,
                    f"{textures.replace('.', '/')}/{image}.java": f"""
                    package {textures};
                    public class {image} {{
                        public static int uploads;
                        public {image}(Object... args) {{}}
                        public {image} {"getPixels" if modern else "getImage"}() {{ return this; }}
                        public void {"setPixel" if modern else "setColor"}(int x, int y, int color) {{
                            if (x == 0 && y == 0 && color != {"0x80ffce57" if modern else "0x8057ceff"})
                                throw new AssertionError("channel order");
                        }}
                        public void upload() {{ uploads++; }}
                    }}
                    """,
                    "areahint/render/TextureProbe.java": f"""
                    package areahint.render;
                    import java.awt.image.BufferedImage;
                    import areahint.font.TitleSprites;
                    import net.minecraft.client.gui.{context};
                    import static {textures}.{image}.uploads;
                    import static net.minecraft.client.{client}.ids;
                    public class TextureProbe {{
                        public static void main(String[] args) {{
                            var context = new {context}();
                            var atlas = new TitleSprites(path -> null);
                            var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
                            image.setRGB(0, 0, 0x80ffce57);
                            for (int i=0; i<5; i++) {{
                                atlas.begin(1);
                                var sprite = atlas.image(image, 1f);
                                TitleFontTexture.draw(context, sprite, 0, -1, false);
                                TitleFontTexture.draw(context, sprite, 0, -1, true);
                                TitleFontTexture.draw(context, sprite, 0, -1, true);
                                if (ids.size()!=2 || uploads!=i+2) throw new AssertionError("redundant upload");
                                TitleFontTexture.release(true);
                                TitleFontTexture.release(true);
                                if (ids.size()!=1) throw new AssertionError("HUD slot");
                            }}
                            TitleFontTexture.release(false);
                            if (!ids.isEmpty()) throw new AssertionError("leaked texture");
                        }}
                    }}
                    """,
                }
                files = [ROOT / f"src/main/java/areahint/font/{name}.java"
                         for name in ("TitleFont", "TitleSprites", "TitleGlyphMasks")]
                files.append(source / "client/java/areahint/render/TitleFontTexture.java")
                self.run_probe(Path(temp), sources, files, "areahint.render.TextureProbe")

    def run_probe(self, work, sources, java_files, main_class):
        for filename, content in sources.items():
            path = work / filename
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
            java_files.append(path)
        result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", work, *java_files],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        result = subprocess.run(["java", "-cp", work, main_class], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)


if __name__ == "__main__":
    unittest.main()
