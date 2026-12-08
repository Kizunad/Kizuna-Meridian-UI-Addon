package dev.kizuna.meridian.ui.client;

import static dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction.EXHALE;
import static dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction.HOLD;
import static dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction.INHALE;

import dev.kizuna.inventoryui.client.scene.SceneBackdrop;
import dev.kizuna.inventoryui.client.scene.SceneLibrary;
import dev.kizuna.inventoryui.client.scene.ScenePane;
import dev.kizuna.inventoryui.client.scene.SceneScript;
import dev.kizuna.inventoryui.client.scene.SceneTheme;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.inventoryui.theme.ThemeTokens;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathParticle;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathingView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

/**
 * 手动吐纳的示范：演在吐纳窗口自己那具身体上。步骤、每步一行字和按键提示写在资源里的示范数据
 * （{@code meridian_ui:breathing/manual}），数据用三个数带动画面：{@code air} 肺里的气（0 到 1）、
 * {@code flow} 吸（1）呼（-1）停（0）、{@code pull} 面前那几团灵气被吸过来了多少（1 是全吸进去，负数是被呼出的气吹远）。
 * 这里只把这三个数摆成一份假的吐纳视图交给画布画，不碰服务端，也不改身体。
 */
final class BreathingDemo implements AutoCloseable {
    static final Identifier SCENE = Identifier.fromNamespaceAndPath("meridian_ui", "breathing/manual");
    static final String AIR = "air";
    static final String FLOW = "flow";
    static final String PULL = "pull";
    /** 示范开场时肺里留着的气。 */
    private static final double REST_AIR = 0.15;
    private static final double FLOW_THRESHOLD = 0.5;
    /** 示范粒子的编号从这里起，和服务端发来的编号分开。 */
    private static final int FIRST_PARTICLE = 1_000_000;
    /** 被呼出的气吹开时，离口鼻的距离最多拉长这么多倍。 */
    private static final double PUSH_STRETCH = 0.6;
    /** 拖尾按这个速度上限画，跳步时不拉出一条横穿画面的线。 */
    private static final float MAX_TRAIL_SPEED = 2.5f;
    /** 口鼻在吐纳协议坐标里的位置。 */
    private static final Spot MOUTH = new Spot(0.5, 0.4, 0.5);
    /**
     * 面前几团灵气停着的位置（吐纳协议坐标，z 大于 0.5 是面前）和它们被吸过来的快慢：近的先到。
     */
    private static final List<Mote> MOTES = List.of(
            new Mote(new Spot(0.47, 0.37, 0.60), 2.4, "meridian:wood"),
            new Mote(new Spot(0.55, 0.43, 0.64), 2.0, "meridian:water"),
            new Mote(new Spot(0.44, 0.45, 0.70), 1.6, "meridian:fire"),
            new Mote(new Spot(0.58, 0.34, 0.74), 1.35, "meridian:metal"),
            new Mote(new Spot(0.50, 0.30, 0.80), 1.15, "meridian:earth"),
            new Mote(new Spot(0.40, 0.38, 0.84), 1.0, "meridian:wood"));

    private record Spot(double x, double y, double z) {
        Spot toward(Spot other, double amount) {
            return new Spot(x + (other.x - x) * amount, y + (other.y - y) * amount, z + (other.z - z) * amount);
        }
    }

    private record Mote(Spot rest, double pace, String attribute) { }

    private final ScenePane pane;
    private final Map<Integer, BreathingCanvas.ParticleDisplay> displays = new HashMap<>();

    private BreathingDemo(SceneScript script, SceneBackdrop stage) {
        pane = new ScenePane(script, theme());
        pane.view().backdrop(stage);
    }

    /** 开一段示范，画面交给 stage 画；示范数据读不到时为空。 */
    static Optional<BreathingDemo> open(SceneBackdrop stage) {
        return SceneLibrary.find(SCENE).map(document -> new BreathingDemo(SceneScript.of(document), stage));
    }

    static SceneTheme theme() {
        // 跟着窗口现在的主题走（开脉的示范也用这一套）：画面底色就是画布的底色，标签和原来的教学框同一种底。
        int stage = MeridianTheme.color(ThemeTokens.PREVIEW_BACKGROUND);
        return new SceneTheme(stage, stage, MeridianTheme.color(ThemeTokens.BORDER),
                MeridianTheme.color(ThemeTokens.TEXT), MeridianTheme.color(ThemeTokens.MUTED_TEXT),
                MeridianTheme.color(ThemeTokens.ACCENT), MeridianTheme.color(ThemeTokens.CONTROL_HOVER),
                MeridianTheme.color(ThemeTokens.CONTROL), MeridianTheme.color(ThemeTokens.PANEL),
                MeridianTheme.color(ThemeTokens.TEXT));
    }

    ScenePane pane() {
        return pane;
    }

    /**
     * 示范这一刻画布该画成什么样。
     *
     * @param real 服务端发来的吐纳视图，只借它的肺活量和器官
     * @param seconds 离上一帧过了多久，用来算粒子拖尾的方向
     */
    BreathingCanvas.Shown shown(SceneFrame frame, BreathingView real, double seconds) {
        double air = frame.values().getOrDefault(AIR, REST_AIR);
        double flow = frame.values().getOrDefault(FLOW, 0.0);
        double pull = frame.values().getOrDefault(PULL, 0.0);
        BreathAction action = HOLD;
        if (flow > FLOW_THRESHOLD) {
            action = INHALE;
        } else if (flow < -FLOW_THRESHOLD) {
            action = EXHALE;
        }
        double capacity = real.getCapacityLiters() > 0 ? real.getCapacityLiters() : 1;
        List<BreathParticle> particles = new ArrayList<>();
        for (int index = 0; index < MOTES.size(); index++) {
            Mote mote = MOTES.get(index);
            double drawn = pull * mote.pace();
            if (drawn >= 1) {
                // 吸到口鼻就算纳进去了，不再画。
                displays.remove(FIRST_PARTICLE + index);
                continue;
            }
            Spot at = drawn >= 0 ? mote.rest().toward(MOUTH, drawn)
                    : MOUTH.toward(mote.rest(), 1 + Math.min(1, -pull) * PUSH_STRETCH);
            particles.add(BreathParticle.newBuilder().setId(FIRST_PARTICLE + index).setAttribute(mote.attribute())
                    .setX(at.x()).setY(at.y()).setZ(at.z()).build());
            place(FIRST_PARTICLE + index, BreathingCamera.world(at.x(), at.y(), at.z()), seconds);
        }
        BreathingView view = real.toBuilder().setAvailable(true).setActive(true).setAutomatic(true)
                .setAction(action).setAirLiters(air * capacity).setCapacityLiters(capacity)
                .clearParticles().addAllParticles(particles).build();
        return new BreathingCanvas.Shown(view, action, air, displays);
    }

    private void place(int id, Vector3f where, double seconds) {
        // 拖尾朝着刚才的位置；刚出现或者时间没走时没有拖尾。
        BreathingCanvas.ParticleDisplay display = displays.get(id);
        Vector3f speed = new Vector3f();
        if (display == null) {
            display = new BreathingCanvas.ParticleDisplay();
            displays.put(id, display);
        } else if (seconds > 0) {
            where.sub(display.position(), speed).div((float) seconds);
            if (speed.length() > MAX_TRAIL_SPEED) {
                speed.normalize(MAX_TRAIL_SPEED);
            }
        }
        display.place(where, speed);
    }

    @Override
    public void close() {
        pane.close();
        displays.clear();
    }
}
