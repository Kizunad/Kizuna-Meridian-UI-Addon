package dev.kizuna.meridian.ui.client;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * 一式装在第几个战斗槽，示范里的按键提示照它写：装了就写真实槽号和那个槽的键，没装就不编槽号。
 *
 * @param number 从 1 数起的槽号；没装在任何槽里时为空
 */
record DemoSlot(OptionalInt number) {
    /** 前九个槽用原版快捷栏的九个键，第十个槽用战斗界面自己的键。 */
    private static final int HOTBAR_KEYS = 9;
    private static final String HOTBAR_KEY = "key.hotbar.";
    private static final String TENTH_KEY = "key.meridian_combat.slot_ten";

    /** slots 是按槽位顺序排的功法 ID，空串表示空槽；同一式装了两处时取靠前的那个。 */
    static DemoSlot of(List<String> slots, String technique) {
        int index = slots.indexOf(technique);
        if (technique.isEmpty() || index < 0) {
            return new DemoSlot(OptionalInt.empty());
        }
        return new DemoSlot(OptionalInt.of(index + 1));
    }

    /** 这个槽的键在按键设置里的名字，画面上会显示玩家现在绑的那个键；没装时为空。 */
    Optional<String> keyMapping() {
        if (number.isEmpty()) {
            return Optional.empty();
        }
        int slot = number.getAsInt();
        if (slot > HOTBAR_KEYS) {
            return Optional.of(TENTH_KEY);
        }
        return Optional.of(HOTBAR_KEY + slot);
    }
}
