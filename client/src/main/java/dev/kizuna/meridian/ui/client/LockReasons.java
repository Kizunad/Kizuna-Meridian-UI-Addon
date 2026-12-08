package dev.kizuna.meridian.ui.client;

import dev.kizuna.meridian.progression.client.ClientProgression;
import net.minecraft.network.chat.Component;

/**
 * 检视、吐纳锁着时说缺的是哪一卷（走查 D3）：缺《炁脉札记》、缺本窗口那一卷、两卷都缺，各一句。
 * 旧版窗口用固定中文，新版按语言取词（见 {@link WindowText}）。不说卷从哪里来：札记现在开局就有，以后来路也可能变。
 */
final class LockReasons {
    /** 缺哪一卷。 */
    enum Missing {
        NONE, NOTES, SCROLL, BOTH;

        static Missing of(boolean notesRead, boolean scrollRead) {
            if (notesRead) {
                return scrollRead ? NONE : SCROLL;
            }
            return scrollRead ? NOTES : BOTH;
        }
    }

    static final String INSPECTION_NOTES = "已读过《内观残卷》，还需要读《炁脉札记》才能使用检视。";
    static final String INSPECTION_SCROLL = "已读过《炁脉札记》，还需要读《内观残卷》才能使用检视。";
    static final String INSPECTION_BOTH = "还需要读《炁脉札记》和《内观残卷》才能使用检视。";
    static final String BREATHING_NOTES = "已读过《聚气残卷》，还需要读《炁脉札记》才能吐纳和开启自动吐纳。";
    static final String BREATHING_SCROLL = "已读过《炁脉札记》，还需要读《聚气残卷》才能吐纳和开启自动吐纳。";
    static final String BREATHING_BOTH = "还需要读《炁脉札记》和《聚气残卷》才能吐纳和开启自动吐纳。";

    private LockReasons() {
        // 只有静态入口。
    }

    /** 检视窗口锁着时的说明；没同步到进度时按两卷都缺说。 */
    static String inspection() {
        return inspection(Missing.of(ClientProgression.canCultivate(), scrollRead(Scroll.INNER_VISION)));
    }

    static String inspection(Missing missing) {
        return switch (missing) {
            case NOTES -> WindowText.get("inspection.locked.notes", INSPECTION_NOTES);
            case SCROLL -> WindowText.get("inspection.locked.inner_vision", INSPECTION_SCROLL);
            case BOTH, NONE -> WindowText.get("inspection.locked.both", INSPECTION_BOTH);
        };
    }

    /** 吐纳窗口锁着时的说明。 */
    static String breathing() {
        return breathing(Missing.of(ClientProgression.canCultivate(), scrollRead(Scroll.GATHERING)));
    }

    static String breathing(Missing missing) {
        return switch (missing) {
            case NOTES -> WindowText.get("notice.breathing_locked.notes", BREATHING_NOTES);
            case SCROLL -> WindowText.get("notice.breathing_locked.gathering", BREATHING_SCROLL);
            case BOTH, NONE -> WindowText.get("notice.breathing_locked.both", BREATHING_BOTH);
        };
    }

    /** 新版入口列灰图标悬停的原因：只缺札记的功能（经脉、功法练习）。 */
    static Component notes() {
        return Component.translatable("meridian_ui.locked.reason",
                Component.translatable("item.meridian_progression.fragment_scroll"));
    }

    private enum Scroll { INNER_VISION, GATHERING }

    private static boolean scrollRead(Scroll scroll) {
        if (!ClientProgression.synchronizedWithServer()) {
            return false;
        }
        var progress = ClientProgression.requireProgress();
        return switch (scroll) {
            case INNER_VISION -> progress.getInnerVisionScrollRead();
            case GATHERING -> progress.getGatheringScrollRead();
        };
    }
}
