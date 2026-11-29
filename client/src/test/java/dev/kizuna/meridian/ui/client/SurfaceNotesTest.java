package dev.kizuna.meridian.ui.client;

import static org.junit.Assert.*;

import dev.kizuna.meridian.ui.api.SurfaceNotes;
import dev.kizuna.meridian.ui.api.SurfaceReadout;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.Test;

public class SurfaceNotesTest {
    private static final int SIDE = 10;
    private static final double HALF = 0.5;

    private static final SurfaceReadout.Figure FIGURE = new SurfaceReadout.Figure() {
        @Override
        public int width() {
            return SIDE;
        }

        @Override
        public int height() {
            return SIDE;
        }

        @Override
        public void draw(SummaryCanvas canvas) { }
    };

    private static SurfaceReadout readout() {
        var wound = new SurfaceReadout.Row("左臂", "5/10", HALF);
        return new SurfaceReadout(FIGURE, List.of(wound), List.of("其余几处无伤"), List.of(Component.literal("伤势：擦伤")));
    }

    @Test
    public void emptyProvidersLeaveTheReadoutUntouched() {
        var original = readout();
        assertSame("没有附加行也换了正文", original, SurfaceNotes.appended(original, List.of(List.of(), List.of())));
    }

    @Test
    public void providerLinesFollowTheOriginalFootnotesInOrder() {
        var original = readout();
        var first = List.<Component>of(Component.literal("品德 +8（中立）"));
        var second = List.<Component>of(Component.literal("资质 55"), Component.literal("最近三笔："));
        var merged = SurfaceNotes.appended(original, List.of(first, second));
        assertEquals("人形或伤处被改了", original.wounds(), merged.wounds());
        assertEquals(original.notes(), merged.notes());
        assertSame(original.figure(), merged.figure());
        assertEquals(List.of("伤势：擦伤", "品德 +8（中立）", "资质 55", "最近三笔："),
                merged.footnotes().stream().map(Component::getString).toList());
    }
}
