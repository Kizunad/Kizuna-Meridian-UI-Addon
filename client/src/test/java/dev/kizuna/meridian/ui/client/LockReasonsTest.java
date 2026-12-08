package dev.kizuna.meridian.ui.client;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.meridian.ui.client.LockReasons.Missing;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** 走查 D3：检视、吐纳锁着时按缺的那一卷说，旧版固定文案和新版语言文件一致，不再只提残卷。 */
public class LockReasonsTest {
    @Test
    public void missingFollowsWhichScrollsWereRead() {
        assertEquals(Missing.NONE, Missing.of(true, true));
        assertEquals(Missing.SCROLL, Missing.of(true, false));
        assertEquals(Missing.NOTES, Missing.of(false, true));
        assertEquals(Missing.BOTH, Missing.of(false, false));
    }

    @Test
    public void classicTextsMatchTheChineseLanguageFileAndNameTheMissingScroll() throws Exception {
        JsonObject zh = lang("zh_cn");
        JsonObject en = lang("en_us");
        Map<String, String> classic = Map.of(
                "meridian_ui.inspection.locked.notes", LockReasons.INSPECTION_NOTES,
                "meridian_ui.inspection.locked.inner_vision", LockReasons.INSPECTION_SCROLL,
                "meridian_ui.inspection.locked.both", LockReasons.INSPECTION_BOTH,
                "meridian_ui.notice.breathing_locked.notes", LockReasons.BREATHING_NOTES,
                "meridian_ui.notice.breathing_locked.gathering", LockReasons.BREATHING_SCROLL,
                "meridian_ui.notice.breathing_locked.both", LockReasons.BREATHING_BOTH);
        classic.forEach((key, text) -> {
            assertEquals("旧版和新版的锁定说明不一致：" + key, zh.get(key).getAsString(), text);
            assertTrue("英文缺 " + key, en.has(key));
        });
        // 缺札记的两句都要点名札记；只缺残卷的两句不该再要读札记。
        for (String text : List.of(LockReasons.INSPECTION_NOTES, LockReasons.BREATHING_NOTES,
                LockReasons.INSPECTION_BOTH, LockReasons.BREATHING_BOTH)) {
            assertTrue("没点名札记：" + text, text.contains("还需要读《炁脉札记》"));
        }
        assertTrue(LockReasons.INSPECTION_SCROLL.contains("还需要读《内观残卷》"));
        assertTrue(LockReasons.BREATHING_SCROLL.contains("还需要读《聚气残卷》"));
        assertFalse("旧的只提残卷的说明还在", zh.has("meridian_ui.inspection.locked_hint"));
        assertFalse("旧的只提残卷的说明还在", zh.has("meridian_ui.notice.breathing_locked"));
        assertTrue(zh.has("meridian_ui.locked.reason") && en.has("meridian_ui.locked.reason"));
    }

    private static JsonObject lang(String locale) throws Exception {
        try (var in = LockReasonsTest.class.getResourceAsStream("/assets/meridian_ui/lang/" + locale + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
