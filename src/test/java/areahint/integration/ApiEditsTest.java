package areahint.integration;

import areahint.api.v1.AreaEdit;
import areahint.api.v1.EditStatus;
import areahint.api.v1.ErrorCode;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ApiEditsTest {
    private static final String ORIGINAL = """
        [{"name":"宫殿","level":1,"color":"#112233","subtitlecolor":"#ABCD12",
          "extensions":{"absent":{"custom":true}},"legacy":123},
         {"name":"花园","level":1}]
        """;

    @Test void deniedOrInvalidEditsNeverWriteOrRequestApproval(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("areas.json"), ORIGINAL);
        ApiEdits.Approval approval = (old, next) -> fail("不应创建审批记录");
        Runnable sync = () -> fail("不应更新客户端");
        assertEquals(EditStatus.DENIED, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR, "#ABBCCD",
                (area, all) -> false, approval, sync, null).status());
        assertEquals(EditStatus.INVALID, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR, "#ZZZZZZ",
                (area, all) -> true, approval, sync, null).status());
        assertEquals(EditStatus.INVALID, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.SUBTITLE, " /n ",
                (area, all) -> true, approval, sync, null).status());
        assertEquals(EditStatus.CONFLICT, ApiEdits.apply(file, "旧名字", AreaEdit.Kind.RECOLOR, "#123456",
                (area, all) -> true, approval, sync, null).status());
        assertEquals(ORIGINAL, Files.readString(file));
        Files.writeString(file, ORIGINAL.replace("花园", "宫殿"));
        assertEquals(EditStatus.CONFLICT, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR, "#123456",
                (area, all) -> true, approval, sync, null).status());
    }

    @Test void previewAndSubmitDistinguishRejectionsWithoutSideEffects(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("areas.json"), ORIGINAL);
        ApiEdits.Approval approval = (old, next) -> fail("失败的编辑不得创建申请");
        Runnable sync = () -> fail("失败的编辑不得发包");
        for (EditStatus preview : new EditStatus[]{EditStatus.PENDING_APPROVAL, null}) {
            var invalid = ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR, "#ZZZZZZ",
                    (area, all) -> true, approval, sync, preview);
            assertEquals(EditStatus.INVALID, invalid.status());
            assertEquals(ErrorCode.INVALID_COLOR, invalid.error());
            assertEquals(ErrorCode.PERMISSION_DENIED, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR,
                    "#ZZZZZZ", (area, all) -> false, approval, sync, preview).error());
            assertEquals(ErrorCode.INVALID_SUBTITLE, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.SUBTITLE,
                    " /n ", (area, all) -> true, approval, sync, preview).error());
            assertEquals(ErrorCode.AREA_NOT_FOUND, ApiEdits.apply(file, "旧名字", AreaEdit.Kind.RECOLOR,
                    "#123456", (area, all) -> true, approval, sync, preview).error());
        }
        assertEquals(ORIGINAL, Files.readString(file));
        Files.writeString(file, ORIGINAL.replace("花园", "宫殿"));
        assertEquals(ErrorCode.AREA_NAME_CONFLICT, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR,
                "#123456", (area, all) -> true, approval, sync, null).error());
    }

    @Test void pendingSubtitleReturnsPersistedRequestIdAndKeepsLiveRecord(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("areas.json"), ORIGINAL);
        var pending = ApiEdits.apply(file, "宫殿", AreaEdit.Kind.SUBTITLE, " 王都/n宫殿 ",
                (area, all) -> area == all.get(0) && all.size() == 2,
                (before, after) -> {
                    assertFalse(before.has("subtitle"));
                    assertEquals("王都\n宫殿", after.get("subtitle").getAsString());
                    assertEquals("#ABCD12", after.get("subtitlecolor").getAsString());
                    assertEquals(before.get("extensions"), after.get("extensions"));
                    return "request-123";
                }, () -> fail("待审不应同步正式数据"), null);
        assertEquals(EditStatus.PENDING_APPROVAL, pending.status());
        assertEquals("request-123", pending.requestId().orElseThrow());
        assertEquals(ORIGINAL, Files.readString(file));
    }

    @Test void previewIsReadOnlyAndEmptyStringDeletesSubtitleAndItsColor(@TempDir Path folder) throws Exception {
        var document = JsonParser.parseString(ORIGINAL).getAsJsonArray();
        document.get(0).getAsJsonObject().addProperty("subtitle", "宫城");
        String original = document.toString();
        Path file = Files.writeString(folder.resolve("areas.json"), original);
        assertEquals(EditStatus.PENDING_APPROVAL, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.SUBTITLE, "",
                (area, all) -> true, (before, after) -> fail("预检不得创建申请"),
                () -> fail("预检不得发包"), EditStatus.PENDING_APPROVAL).status());
        assertEquals(original, Files.readString(file));
        assertEquals(EditStatus.APPLIED, ApiEdits.apply(file, "宫殿", AreaEdit.Kind.SUBTITLE, "",
                (area, all) -> true, (before, after) -> null, () -> { }, null).status());
        var saved = JsonParser.parseString(Files.readString(file)).getAsJsonArray().get(0).getAsJsonObject();
        assertFalse(saved.has("subtitle"));
        assertFalse(saved.has("subtitlecolor"));
        assertEquals(123, saved.get("legacy").getAsInt());
    }

    @Test void immediateRecolorPreservesOtherFieldsAndOnlySyncsOneChange(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("areas.json"), ORIGINAL);
        AtomicInteger syncs = new AtomicInteger();
        for (int i = 0; i < 2; i++) {
            var result = ApiEdits.apply(file, "宫殿", AreaEdit.Kind.RECOLOR, "aabbcc",
                    (area, all) -> true, (before, after) -> null, syncs::incrementAndGet, null);
            assertEquals(EditStatus.APPLIED, result.status());
            assertTrue(result.requestId().isEmpty());
        }
        assertEquals(1, syncs.get());
        assertEquals(JsonParser.parseString(ORIGINAL.replace("#112233", "#AABBCC")),
                JsonParser.parseString(Files.readString(file)));
    }
}
