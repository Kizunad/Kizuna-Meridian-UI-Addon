package dev.kizuna.meridian.ui.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.Test;

public final class DemoSlotTest {
    private static final List<String> SLOTS = List.of("a:first", "", "a:third", "", "", "", "", "", "a:ninth", "a:tenth");

    @Test
    public void equippedFormUsesItsOwnSlotNumberAndThatSlotsKey() {
        // 装在第三槽的式，示范写第三槽和快捷栏第三个键。
        DemoSlot slot = DemoSlot.of(SLOTS, "a:third");

        assertEquals(OptionalInt.of(3), slot.number());
        assertEquals(Optional.of("key.hotbar.3"), slot.keyMapping());
    }

    @Test
    public void tenthSlotUsesTheCombatKeyBecauseTheHotbarHasOnlyNine() {
        assertEquals(Optional.of("key.hotbar.9"), DemoSlot.of(SLOTS, "a:ninth").keyMapping());
        assertEquals(Optional.of("key.meridian_combat.slot_ten"), DemoSlot.of(SLOTS, "a:tenth").keyMapping());
    }

    @Test
    public void formOutsideEverySlotGetsNoNumber() {
        // 没装的式不编槽号；空 ID 不能撞上空槽。
        assertTrue(DemoSlot.of(SLOTS, "a:absent").number().isEmpty());
        assertTrue(DemoSlot.of(SLOTS, "a:absent").keyMapping().isEmpty());
        assertTrue(DemoSlot.of(SLOTS, "").number().isEmpty());
    }
}
