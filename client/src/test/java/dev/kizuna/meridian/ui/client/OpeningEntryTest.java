package dev.kizuna.meridian.ui.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.protocol.pb.OperationUiMessages.MeridianOperationMeter;
import dev.kizuna.meridian.protocol.pb.OperationUiMessages.MeridianOperationView;
import java.util.List;
import org.junit.Test;

/** 「开脉」指向哪条经脉：能开的规则和以前一样，一条都开不了时也要有目标，按钮才说得出差什么。 */
public class OpeningEntryTest {
    private static final String NONE = "";
    private static final MeridianOperationView USABLE =
            MeridianOperationView.newBuilder().setEnabled(true /* enabled */).build();
    private static final MeridianOperationView RUNNING =
            MeridianOperationView.newBuilder().setActive(true /* active */).build();
    private static final MeridianOperationView SHORT = MeridianOperationView.getDefaultInstance();

    private static MeridianOperationView view(String id, MeridianOperationView base, double target) {
        return base.toBuilder().setMeridianId(id).setPrimaryMeterId("hold")
                .addMeters(MeridianOperationMeter.newBuilder().setId("target").setFraction(target))
                .addMeters(MeridianOperationMeter.newBuilder().setId("hold").setFraction(1 - target)).build();
    }

    private static String picked(List<MeridianOperationView> views, String selected) {
        return OpeningEntry.pick(views, selected).orElseThrow().getMeridianId();
    }

    @Test
    public void usableTargetsKeepTheOldOrder() {
        var views = List.of(view("a", SHORT, 0.9), view("b", USABLE, 1), view("c", USABLE, 1));
        assertEquals("b", picked(views, NONE));
        assertEquals("c", picked(views, "c"));
        assertEquals("选中的开不了时先给能开的", "b", picked(views, "a"));
        assertEquals("d", picked(List.of(view("b", SHORT, 1), view("d", RUNNING, 1)), "b"));
    }

    @Test
    public void nothingUsableStillHasATarget() {
        var views = List.of(view("a", SHORT, 0.1), view("b", SHORT, 0.6), view("c", SHORT, 0.6));
        assertEquals("主进度不算准备情况", "b", picked(views, NONE));
        assertEquals("a", picked(views, "a"));
        assertTrue(OpeningEntry.pick(List.of(), NONE).isEmpty());
    }
}
