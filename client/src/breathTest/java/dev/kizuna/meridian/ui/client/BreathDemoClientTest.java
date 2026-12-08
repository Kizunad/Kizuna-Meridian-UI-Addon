package dev.kizuna.meridian.ui.client;

import static com.google.common.base.Preconditions.checkState;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.client.scene.SceneProbe;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.meridian.progression.client.ClientProgression;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringView;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * 真客户端里看手动吐纳的示范：开正式的吐纳窗口，点画布右上角的「示范」，隔两刻拍一帧拍到放完
 * （{@code screenshots/breath_demo_0001.png} 起）。途中核对示范摆过吸满、呼出、肺满三种样子，出现过按键提示，
 * 每一帧的示范画面里都画出了东西；再点一下收起，画布回到平时的样子，吐纳没有被示范启动。
 */
public final class BreathDemoClientTest implements ClientModInitializer {
    private static final Path REPORT = Path.of("../breath-demo-results.txt");
    private static final int READY_TICKS = 60;
    private static final int SETTLE_TICKS = 40;
    private static final int TIMEOUT_TICKS = 3_000;
    private static final int FILM_INTERVAL = 2;
    private static final int GUI_SCALE = 2;
    /** 吸满时肺里的气至少到这么多。 */
    private static final double DEEP_BREATH = 0.8;
    /** 肺满了还按着吸的那一刻，气就是满的。 */
    private static final double FULL_LUNGS = 0.999;
    /** 示范画面里画上去的像素至少占这么多才算画出了东西。 */
    private static final double MIN_DRAWN_SHARE = 0.02;
    private static final List<String> SETUP = List.of("meridian progression unlock", "meridian opening complete @s all",
            "gamemode creative", "execute in minecraft:overworld run tp @s 8.5 100 8.5");
    private static final List<String> ROOM = List.of("fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 minecraft:stone",
            "fill ~-3 ~ ~-3 ~3 ~3 ~3 minecraft:air");

    private enum Stage { PREPARE, ARRIVE, OPEN, SHOW, FILM, HIDE, DONE }

    private Stage stage = Stage.PREPARE;
    private int ticks;
    private int stageTick;
    private CompletableFuture<Void> command;
    private BodyUiModule module;
    private int frames;
    private int saved;
    private double leastShare = 1;
    private boolean inhaled;
    private boolean exhaled;
    private boolean heldFull;
    private boolean prompted;
    private int lastStep;

    @Override
    public void onInitializeClient() {
        // 测试入口只在专用运行任务中加载，失败也写报告并退出；点的是别的场景时不动手。
        if (BreathClipTools.selected("demo")) {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(Minecraft client) {
        if (stage == Stage.DONE) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT_TICKS, "吐纳示范客户端验收超时：" + stage);
            if (ticks < READY_TICKS || client.player == null || client.getSingleplayerServer() == null
                    || client.gui.overlay() != null || !ClientProgression.synchronizedWithServer()) {
                return;
            }
            switch (stage) {
                case PREPARE -> prepare(client);
                case ARRIVE -> arrive(client);
                case OPEN -> open();
                case SHOW -> show();
                case FILM -> film(client);
                case HIDE -> hide(client);
                case DONE -> { }
            }
        } catch (Throwable failure) {
            finish(client, failure.toString());
        }
    }

    private void prepare(Minecraft client) {
        // 用正式命令解锁、开全脉、换创造，站到一块垫好的地上。
        module = BreathClipTools.module();
        client.options.guiScale().set(GUI_SCALE);
        client.resizeGui();
        command = BreathClipTools.run(client, SETUP);
        next(Stage.ARRIVE);
    }

    private void arrive(Minecraft client) {
        if (!command.isDone() || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        command.join();
        command = BreathClipTools.run(client, ROOM);
        next(Stage.OPEN);
    }

    private void open() {
        // 窗口、面板都走正式工厂；等整合服发来能吐纳的视图。
        if (!command.isDone() || !ClientProgression.canGather() || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        command.join();
        var runtime = InventoryUiClient.runtime();
        runtime.motion(false /* enabled */);
        runtime.uiVersion(BreathClipTools.version());
        runtime.openWorkspace();
        runtime.open("meridian_ui:cultivation", null);
        next(Stage.SHOW);
    }

    private void show() {
        // 和玩家一样点画布右上角的「示范」；等示范画出第一帧再从头放。
        GatheringView view = module.gatheringView();
        if (module.cultivationPanel() == null || view == null || !view.getBreathing().getAvailable()
                || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        BreathingCanvas canvas = module.cultivationPanel().canvas();
        if (canvas.demo().isEmpty()) {
            clickDemoToggle(canvas);
            checkState(canvas.demo().isPresent(), "点了「示范」，示范没有出来");
            return;
        }
        var demoView = canvas.demo().get().pane().view();
        if (demoView.lastFrame().isEmpty()) {
            return;
        }
        demoView.timeline().replay();
        next(Stage.FILM);
    }

    private static void clickDemoToggle(BreathingCanvas canvas) {
        // owo 的鼠标事件用相对组件左上角的位置。
        ScreenRectangle area = canvas.demoToggleArea();
        boolean handled = canvas.onMouseDown(new MouseButtonEvent(area.left() - canvas.x() + 2,
                area.top() - canvas.y() + 2, new MouseButtonInfo(0, 0)), false);
        checkState(handled, "点「示范」没有反应");
    }

    private void film(Minecraft client) {
        // 隔两刻拍一帧，拍到示范放完；记下途中该出现的样子出现过没有。
        BreathingCanvas canvas = module.cultivationPanel().canvas();
        checkState(canvas.demo().isPresent(), "示范放到一半不见了");
        checkState(!module.gatheringView().getBreathing().getActive(), "示范把真的吐纳启动了");
        var pane = canvas.demo().get().pane();
        var demoView = pane.view();
        SceneFrame frame = demoView.lastFrame().orElseThrow();
        double air = frame.values().getOrDefault(BreathingDemo.AIR, 0.0);
        double flow = frame.values().getOrDefault(BreathingDemo.FLOW, 0.0);
        inhaled |= flow > 0 && air >= DEEP_BREATH;
        exhaled |= flow < 0;
        heldFull |= flow > 0 && air >= FULL_LUNGS;
        prompted |= !frame.prompts().isEmpty();
        lastStep = Math.max(lastStep, demoView.timeline().step());
        if (ticks % FILM_INTERVAL == 0) {
            int index = ++frames;
            ScreenRectangle area = pane.stageArea();
            int scale = client.getWindow().getGuiScale();
            Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                try (image) {
                    double share = SceneProbe.drawnShare(image, area, scale);
                    Path file = Path.of("screenshots", String.format(Locale.ROOT, "breath_demo_%04d.png", index));
                    Files.createDirectories(file.getParent());
                    image.writeToFile(file);
                    client.execute(() -> {
                        saved++;
                        leastShare = Math.min(leastShare, share);
                    });
                } catch (IOException error) {
                    client.execute(() -> finish(client, error.toString()));
                }
            });
        }
        if (demoView.timeline().finished()) {
            next(Stage.HIDE);
        }
    }

    private void hide(Minecraft client) {
        // 等拍下的帧都落盘再核对；再点一下收起，画布回到平时的样子。
        if (saved < frames) {
            return;
        }
        BreathingCanvas canvas = module.cultivationPanel().canvas();
        checkState(inhaled && exhaled && heldFull && prompted, "示范缺内容：吸满 " + inhaled + "，呼出 " + exhaled
                + "，肺满还在吸 " + heldFull + "，按键提示 " + prompted);
        int steps = canvas.demo().orElseThrow().pane().view().timeline().stepCount();
        checkState(lastStep == steps - 1, "示范没有放到最后一步：" + lastStep + " / " + steps);
        checkState(leastShare >= MIN_DRAWN_SHARE, "有一帧示范画面是空的，画上去的像素只占 " + leastShare);
        clickDemoToggle(canvas);
        checkState(canvas.demo().isEmpty(), "示范收不起来");
        checkState(!module.gatheringView().getBreathing().getActive(), "收起示范把吐纳启动了");
        BreathClipTools.capture(client, "breath_demo_closed.png");
        finish(client, null);
    }

    private void next(Stage next) {
        // 记录阶段起点，为渲染和网络响应留出真实 tick。
        stage = next;
        stageTick = ticks;
    }

    private void finish(Minecraft client, String failure) {
        // 成败都结束隔离客户端，报告由 Gradle 验证。
        stage = Stage.DONE;
        try {
            Files.writeString(REPORT, "success=" + (failure == null) + "\nfailure=" + failure
                    + "\nframes=" + frames + "\nleast_drawn_share=" + leastShare + "\n");
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        client.stop();
    }
}
