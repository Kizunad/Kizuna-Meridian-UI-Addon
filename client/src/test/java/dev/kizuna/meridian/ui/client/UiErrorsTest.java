package dev.kizuna.meridian.ui.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * 吐纳、开脉、经脉操作被拒时窗口写的那句：枚举里每个失败码都落到一句有中英文译文的话上，
 * 没有专门说明的落到通用提示，内部码（大写下划线）一个都不写给玩家。
 */
public class UiErrorsTest {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9]*_[A-Z0-9_]+");
    private static final String PREFIX = "meridian_ui.";

    private static JsonObject lang(String name) {
        var stream = UiErrorsTest.class.getResourceAsStream("/assets/meridian_ui/lang/" + name + ".json");
        assertNotNull("缺语言文件 " + name, stream);
        return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static Map<String, Function<FailureCode, String>> sentences() {
        var all = new HashMap<String, Function<FailureCode, String>>();
        all.put("吐纳", UiErrors::gatheringFailure);
        all.put("开脉", UiErrors::openingFailure);
        all.put("经脉操作", UiErrors::operationFailure);
        return all;
    }

    @Test
    public void everyFailureCodeReadsAsTranslatedPlainText() {
        // 单测里窗口是旧版，拿到的是代码里的中文原文；原文必须就是 zh_cn 里某个键的值，同一个键 en_us 也得有。
        JsonObject zh = lang("zh_cn");
        JsonObject en = lang("en_us");
        Map<String, String> keyOfText = new HashMap<>();
        for (var entry : zh.entrySet()) {
            keyOfText.putIfAbsent(entry.getValue().getAsString(), entry.getKey());
        }
        List<String> problems = new ArrayList<>();
        for (var sentence : sentences().entrySet()) {
            for (FailureCode code : FailureCode.values()) {
                if (code == FailureCode.UNRECOGNIZED) {
                    continue;
                }
                String text = sentence.getValue().apply(code);
                String where = sentence.getKey() + " " + code + "：「" + text + "」";
                if (text.isBlank() || CODE.matcher(text).find() || text.contains(code.name())) {
                    problems.add(where + " 写出了内部码或是空的");
                    continue;
                }
                String key = keyOfText.get(text);
                if (key == null || !key.startsWith(PREFIX)) {
                    problems.add(where + " 在 zh_cn 里没有译文");
                    continue;
                }
                if (!en.has(key) || en.get(key).getAsString().isBlank()
                        || CODE.matcher(en.get(key).getAsString()).find()) {
                    problems.add(where + " 的键 " + key + " 在 en_us 里没有译文");
                }
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    @Test
    public void unexplainedCodesFallBackToTheGenericLine() {
        // 内部用的码不给玩家看：落到同一句通用提示，两份语言文件都有，且不带占位符。
        assertEquals(UiErrors.GENERIC_FAILURE, UiErrors.gatheringFailure(FailureCode.REQUEST_ID_CONFLICT));
        assertEquals(UiErrors.GENERIC_FAILURE, UiErrors.openingFailure(FailureCode.NUMERIC_LIMIT));
        assertEquals(UiErrors.GENERIC_FAILURE, UiErrors.operationFailure(FailureCode.INTERNAL_ERROR));
        for (String name : List.of("zh_cn", "en_us")) {
            String generic = lang(name).get(PREFIX + "failure.generic").getAsString();
            assertFalse(name + " 通用提示不能带占位符", generic.contains("%"));
        }
        assertEquals(UiErrors.GENERIC_FAILURE, lang("zh_cn").get(PREFIX + "failure.generic").getAsString());
    }
}
