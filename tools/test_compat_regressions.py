"""不启动 Minecraft，检查两套源码的命令入口与渲染器切换。"""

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
                work = Path(temp)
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
                    "areahint/render/RendererProbe.java": f"""
                package areahint.render;
                import areahint.config.ClientConfig;
                import net.minecraft.client.{minecraft};
                import java.util.HashMap;
                import java.util.Map;

                class TestRender implements RenderManager.IRender {{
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
                java_files = [source / "client/java/areahint/render/RenderManager.java"]
                for filename, content in sources.items():
                    path = work / filename
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_text(content, encoding="utf-8")
                    java_files.append(path)

                result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", work, *java_files],
                                        capture_output=True, text=True)
                self.assertEqual(result.returncode, 0, result.stderr)
                result = subprocess.run(["java", "-cp", work, "areahint.render.RendererProbe"],
                                        capture_output=True, text=True)
                self.assertEqual(result.returncode, 0, result.stderr)


if __name__ == "__main__":
    unittest.main()
