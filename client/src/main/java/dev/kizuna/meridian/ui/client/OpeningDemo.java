package dev.kizuna.meridian.ui.client;

import dev.kizuna.inventoryui.client.scene.SceneBackdrop;
import dev.kizuna.inventoryui.client.scene.SceneLibrary;
import dev.kizuna.inventoryui.client.scene.ScenePane;
import dev.kizuna.inventoryui.client.scene.SceneScript;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianOpening;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianOpeningRule;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianOpeningStage;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianState;
import dev.kizuna.meridian.protocol.pb.BodyMessages.OpeningTask;
import dev.kizuna.meridian.protocol.pb.BodyMessages.OpeningTaskStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;

/**
 * 开脉的示范：演在经脉窗口自己那具身体上。步骤、每步一行字和按键提示写在生物附属资源里的示范数据里
 * （哪一段由 {@code MeridianSceneExtension.meridianDemo()} 给），数据用几个数带动画面：
 *
 * <ul>
 *   <li>{@code task} 不小于 0.5：正在计时，路线上有流光和前沿；</li>
 *   <li>{@code hold} 计时走了多少（0 到 1），要开的那条经脉就亮到那里；</li>
 *   <li>{@code opened} 不小于 0.5：开成了；</li>
 *   <li>{@code margin} 离跌破维持线还有多少余量，小到预警线以下路线变成琥珀色虚线，不写就不预警；</li>
 *   <li>{@code gauge.<名字>} 画面左下角的一条横条（0 到 1），{@code gauge.<名字>.line} 是这条横条上的刻度线，
 *       横条跌到线以下变红。横条按名字的顺序从上往下排，名字显示成语言键
 *       {@code demo.<示范命名空间>.<示范路径，斜线换成点>.gauge.<名字>}。</li>
 * </ul>
 *
 * <p>这里只把这些数摆成一份假的身体快照交给画布画，不碰服务端，也不改真实的身体。</p>
 */
final class OpeningDemo implements AutoCloseable {
    static final String TASK = "task";
    static final String HOLD = "hold";
    static final String OPENED = "opened";
    static final String MARGIN = "margin";
    static final String GAUGE = "gauge.";
    static final String LINE = ".line";
    private static final double ON = 0.5;
    /** 计时进度和余量按这么多档取整：相邻两帧落在同一档就不用重摆身体。 */
    private static final double STEPS = 200;
    private static final double NO_WARNING = 1;
    private static final double PERCENT = 100;

    /**
     * 示范这一刻要开的那条经脉的样子。
     *
     * @param hold 计时走了多少，0 到 1
     * @param holding 正在计时
     * @param opened 开成了
     * @param margin 离跌破维持线的余量
     */
    record Moment(double hold, boolean holding, boolean opened, double margin) { }

    /**
     * 画面左下角的一条横条。
     *
     * @param label 名字和百分数
     * @param value 0 到 1
     * @param line 刻度线的位置，0 表示没有
     */
    record Gauge(String label, double value, double line) {
        boolean low() {
            return line > 0 && value < line;
        }
    }

    private final ScenePane pane;
    private final String target;
    private final String gaugeKeys;

    private OpeningDemo(Identifier scene, SceneScript script, String target, SceneBackdrop stage) {
        pane = new ScenePane(script, BreathingDemo.theme());
        pane.view().backdrop(stage);
        this.target = target;
        gaugeKeys = "demo." + scene.getNamespace() + "." + scene.getPath().replace('/', '.') + "." + GAUGE;
    }

    /** 开一段示范，拿 target 这条经脉来演，画面交给 stage 画；示范数据读不到时为空。 */
    static Optional<OpeningDemo> open(Identifier scene, String target, SceneBackdrop stage) {
        return SceneLibrary.find(scene)
                .map(document -> new OpeningDemo(scene, SceneScript.of(document), target, stage));
    }

    /** 拿哪条经脉来演：画面上有的经脉里头一条还没开的；都开了就拿头一条，示范里照样从没开演起。 */
    static Optional<String> target(BodySnapshot body, Collection<String> shown) {
        Optional<String> first = Optional.empty();
        for (MeridianState state : body.getMeridianStatesList()) {
            if (!shown.contains(state.getId())) {
                continue;
            }
            if (state.getOpening().getStage() != MeridianOpeningStage.OPENED) {
                return Optional.of(state.getId());
            }
            if (first.isEmpty()) {
                first = Optional.of(state.getId());
            }
        }
        return first;
    }

    static Moment moment(Map<String, Double> values) {
        double hold = stepped(Math.clamp(values.getOrDefault(HOLD, 0.0), 0, 1));
        boolean opened = values.getOrDefault(OPENED, 0.0) >= ON;
        boolean holding = !opened && values.getOrDefault(TASK, 0.0) >= ON;
        return new Moment(hold, holding, opened, stepped(values.getOrDefault(MARGIN, NO_WARNING)));
    }

    private static double stepped(double value) {
        return Math.round(value * STEPS) / STEPS;
    }

    /** 照 real 抄一份身体，只把 target 这条经脉和开脉任务换成示范这一刻的样子。 */
    static BodySnapshot body(Moment moment, BodySnapshot real, String target) {
        BodySnapshot.Builder shown = real.toBuilder();
        for (int index = 0; index < shown.getMeridianStatesCount(); index++) {
            MeridianState state = shown.getMeridianStates(index);
            if (state.getId().equals(target)) {
                shown.setMeridianStates(index, state.toBuilder().setOpening(opening(moment)));
            }
        }
        if (moment.holding()) {
            // 任务里只写目标和「正在计时」：画布和光迹只看这两样，别的条件是生物附属的事。
            shown.setOpeningTask(OpeningTask.newBuilder()
                    .setRule(MeridianOpeningRule.newBuilder().setTargetMeridianId(target))
                    .setStatus(OpeningTaskStatus.OPENING_HOLDING));
        } else {
            shown.clearOpeningTask();
        }
        return shown.build();
    }

    private static MeridianOpening opening(Moment moment) {
        MeridianOpeningStage stage = MeridianOpeningStage.UNOPENED;
        double progress = 0;
        if (moment.opened()) {
            stage = MeridianOpeningStage.OPENED;
            progress = 1;
        } else if (moment.hold() > 0) {
            stage = MeridianOpeningStage.IN_PROGRESS;
            progress = moment.hold();
        }
        return MeridianOpening.newBuilder().setStage(stage).setProgress(progress).build();
    }

    /** 这一刻该画的横条，按名字排；names 把横条的名字换成显示的字。 */
    static List<Gauge> gauges(Map<String, Double> values, UnaryOperator<String> names) {
        List<Gauge> gauges = new ArrayList<>();
        for (String name : new TreeSet<>(values.keySet())) {
            if (!name.startsWith(GAUGE) || name.endsWith(LINE)) {
                continue;
            }
            double value = Math.clamp(values.get(name), 0, 1);
            double line = Math.clamp(values.getOrDefault(name + LINE, 0.0), 0, 1);
            String label = String.format(Locale.ROOT, "%s %.0f%%", names.apply(name.substring(GAUGE.length())),
                    value * PERCENT);
            gauges.add(new Gauge(label, value, line));
        }
        return gauges;
    }

    ScenePane pane() {
        return pane;
    }

    Moment moment(SceneFrame frame) {
        return moment(frame.values());
    }

    BodySnapshot body(Moment moment, BodySnapshot real) {
        return body(moment, real, target);
    }

    List<Gauge> gauges(SceneFrame frame) {
        // 没写这条语言键时显示横条自己的名字，至少看得出是哪一条。
        return gauges(frame.values(), name -> Language.getInstance().getOrDefault(gaugeKeys + name, name));
    }

    @Override
    public void close() {
        pane.close();
    }
}
