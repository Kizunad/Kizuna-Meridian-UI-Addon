package dev.kizuna.meridian.ui.client;

import dev.kizuna.meridian.ui.api.OpeningNeed;

/** 开脉还差多少的两种写法：悬停里的一整句，和操作窗口条件行右边的短句。 */
final class OpeningNeedText {
    private OpeningNeedText() {
        // 只有静态入口。
    }

    static String sentence(OpeningNeed need) {
        // 现有、要到、还差三个数都写上，玩家不用自己减。
        return WindowText.get("action.need", "%s现有 %s%%，要到 %s%%，还差 %s%%",
                need.subject(), need.percent(), need.required(), need.missing());
    }

    static String missing(OpeningNeed need) {
        // 条件行右边只有几十像素，只写差额。
        return WindowText.get("action.need_short", "还差 %s%%", need.missing());
    }
}
