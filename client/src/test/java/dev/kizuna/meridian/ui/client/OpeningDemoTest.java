package dev.kizuna.meridian.ui.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianOpening;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianOpeningStage;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianState;
import dev.kizuna.meridian.protocol.pb.BodyMessages.OpeningTaskStatus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.Test;

public final class OpeningDemoTest {
    private static final String OPEN = "body:open";
    private static final String CLOSED = "body:closed";
    private static final String HIDDEN = "body:hidden";
    private static final double EXACT = 0;

    @Test
    public void demoPicksTheFirstShownMeridianThatIsNotOpenYet() {
        // 画面上没有的经脉不拿来演；都开了就拿头一条。
        BodySnapshot body = body();
        assertEquals(Optional.of(CLOSED), OpeningDemo.target(body, Set.of(OPEN, CLOSED)));
        assertEquals(Optional.of(OPEN), OpeningDemo.target(body, Set.of(OPEN)));
        assertEquals(Optional.empty(), OpeningDemo.target(body, Set.of()));
    }

    @Test
    public void holdingShowsARunningTaskOnTheTarget() {
        // 计时走到一半：要开的那条亮到一半，身上挂着一份正在计时的任务，别的经脉原样不动。
        var moment = OpeningDemo.moment(Map.of(OpeningDemo.TASK, 1.0, OpeningDemo.HOLD, 0.5));
        BodySnapshot shown = OpeningDemo.body(moment, body(), CLOSED);

        assertEquals(MeridianOpeningStage.IN_PROGRESS, state(shown, CLOSED).getOpening().getStage());
        assertEquals(0.5, state(shown, CLOSED).getOpening().getProgress(), EXACT);
        assertEquals(OpeningTaskStatus.OPENING_HOLDING, shown.getOpeningTask().getStatus());
        assertEquals(CLOSED, shown.getOpeningTask().getRule().getTargetMeridianId());
        assertEquals(state(body(), OPEN), state(shown, OPEN));
    }

    @Test
    public void openedEndsTheTaskAndLightsTheWholeMeridian() {
        var moment = OpeningDemo.moment(Map.of(OpeningDemo.TASK, 1.0, OpeningDemo.HOLD, 1.0, OpeningDemo.OPENED, 1.0));
        BodySnapshot shown = OpeningDemo.body(moment, body(), CLOSED);

        assertEquals(MeridianOpeningStage.OPENED, state(shown, CLOSED).getOpening().getStage());
        assertFalse(shown.hasOpeningTask());
    }

    @Test
    public void beforeAnythingStartsTheTargetIsUnopened() {
        // 真实身体上这条经脉开到一半也不带进示范，示范总是从没开演起。
        var moment = OpeningDemo.moment(Map.of());
        BodySnapshot shown = OpeningDemo.body(moment, body(), CLOSED);

        assertEquals(MeridianOpeningStage.UNOPENED, state(shown, CLOSED).getOpening().getStage());
        assertFalse(shown.hasOpeningTask());
        assertEquals(1, moment.margin(), EXACT);
    }

    @Test
    public void gaugesComeInNameOrderWithTheirLines() {
        Map<String, Double> values = Map.of("gauge.2_target", 0.9, "gauge.1_body", 0.5, "gauge.1_body.line", 0.6,
                OpeningDemo.HOLD, 0.3);
        List<OpeningDemo.Gauge> gauges = OpeningDemo.gauges(values, name -> "<" + name + ">");

        assertEquals(2, gauges.size());
        assertEquals("<1_body> 50%", gauges.get(0).label());
        assertEquals(0.6, gauges.get(0).line(), EXACT);
        assertTrue(gauges.get(0).low());
        assertEquals("<2_target> 90%", gauges.get(1).label());
        assertFalse(gauges.get(1).low());
    }

    private static BodySnapshot body() {
        // 三条经脉：开了的、开到三成的、画面上没有的。
        return BodySnapshot.newBuilder()
                .addMeridianStates(meridian(OPEN, MeridianOpeningStage.OPENED, 1))
                .addMeridianStates(meridian(CLOSED, MeridianOpeningStage.IN_PROGRESS, 0.3))
                .addMeridianStates(meridian(HIDDEN, MeridianOpeningStage.UNOPENED, 0))
                .build();
    }

    private static MeridianState meridian(String id, MeridianOpeningStage stage, double progress) {
        return MeridianState.newBuilder().setId(id)
                .setOpening(MeridianOpening.newBuilder().setStage(stage).setProgress(progress))
                .build();
    }

    private static MeridianState state(BodySnapshot body, String id) {
        return body.getMeridianStatesList().stream().filter(state -> state.getId().equals(id)).findFirst().orElseThrow();
    }
}
