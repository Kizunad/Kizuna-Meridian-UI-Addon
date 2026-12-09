package dev.kizuna.meridian.ui.client;

import static com.google.common.base.Preconditions.checkState;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.meridian.progression.client.ClientProgression;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringView;
import io.wispforest.owo.ui.core.ParentUIComponent;
import io.wispforest.owo.ui.core.UIComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * 真客户端里走新玩家第一次吐纳：存档里没有「示范看过了」的记号，开正式的吐纳窗口点主按钮，首次示范出来；
 * 这时主按钮（写着「开始引导」）要还在窗口正文里、没压在示范上，从窗口正文按真实的鼠标路径再点它一下，
 * 吐纳开始、示范收起、记下已读。拍两张：{@code screenshots/breath_start_demo.png}（示范开着）
 * 和 {@code screenshots/breath_start_active.png}（吐纳起来以后）。
 */
public final class BreathStartClientTest implements ClientModInitializer {
    private static final Path REPORT = Path.of("../breath-start-results.txt");
    private static final String START_BUTTON = "breathing-start";
    private static final int READY_TICKS = 60;
    private static final int SETTLE_TICKS = 40;
    private static final int TIMEOUT_TICKS = 3_000;
    /** 点了开始以后，整合服最多这么多刻就该把吐纳标成进行中。 */
    private static final int START_TICKS = 200;
    /** 截图落盘留的时间。 */
    private static final int CAPTURE_TICKS = 20;
    private static final int GUI_SCALE = 2;
    /** 示范的画面至少这么高（界面像素）才算没被按钮一行挤成一条缝。 */
    private static final int MIN_STAGE_HEIGHT = 40;
    private static final List<String> SETUP = List.of("meridian progression unlock", "meridian opening complete @s all",
            "gamemode creative", "execute in minecraft:overworld run tp @s 8.5 100 8.5");
    private static final List<String> ROOM = List.of("fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 minecraft:stone",
            "fill ~-3 ~ ~-3 ~3 ~3 ~3 minecraft:air");

    private enum Stage { PREPARE, ARRIVE, OPEN, FIRST_CLICK, DEMO_OPEN, STARTING, CAPTURED, DONE }

    private Stage stage = Stage.PREPARE;
    private int ticks;
    private int stageTick;
    private CompletableFuture<Void> command;
    private BodyUiModule module;
    private String layout = "";

    @Override
    public void onInitializeClient() {
        // 测试入口只在专用运行任务中加载，失败也写报告并退出；点的是别的场景时不动手。
        if (BreathClipTools.selected("start")) {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(Minecraft client) {
        if (stage == Stage.DONE) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT_TICKS, "首次吐纳客户端验收超时：" + stage);
            if (ticks < READY_TICKS || client.player == null || client.getSingleplayerServer() == null
                    || client.gui.overlay() != null || !ClientProgression.synchronizedWithServer()) {
                return;
            }
            switch (stage) {
                case PREPARE -> prepare(client);
                case ARRIVE -> arrive(client);
                case OPEN -> open();
                case FIRST_CLICK -> firstClick();
                case DEMO_OPEN -> demoOpen(client);
                case STARTING -> starting(client);
                case CAPTURED -> captured(client);
                case DONE -> { }
            }
        } catch (Throwable failure) {
            finish(client, failure.toString());
        }
    }

    private void prepare(Minecraft client) {
        // 用正式命令解锁、开全脉、换创造，站到一块垫好的地上。这个场景的运行目录里不放已读记号。
        module = BreathClipTools.module();
        checkState(!BreathingTutorial.seen(), "运行目录里已经有示范已读的记号，走不到首次示范");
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
        next(Stage.FIRST_CLICK);
    }

    private void firstClick() {
        // 新玩家的第一下：点主按钮。没看过示范，这一下不开始吐纳，先把示范放出来。
        GatheringView view = module.gatheringView();
        if (module.cultivationPanel() == null || view == null || !view.getBreathing().getAvailable()
                || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        clickStart("第一下");
        checkState(module.cultivationPanel().canvas().demo().isPresent(), "第一次点主按钮，首次示范没有出来");
        checkState(!BreathingTutorial.seen(), "示范刚出来就记成看过了");
        next(Stage.DEMO_OPEN);
    }

    private void demoOpen(Minecraft client) {
        // 等窗口照示范重排完再看：主按钮在不在正文里、有没有压在示范上、示范的画面还剩多高；然后拍一张、点第二下。
        if (ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        ParentUIComponent root = module.cultivationPanel().root();
        BreathingCanvas canvas = module.cultivationPanel().canvas();
        UIComponent start = root.childById(UIComponent.class, START_BUTTON);
        layout = "正文 " + bounds(root) + "，示范 " + bounds(canvas) + "，主按钮 " + bounds(start);
        checkState(start.x() >= root.x() && start.y() >= root.y() && start.x() + start.width() <= root.x() + root.width()
                && start.y() + start.height() <= root.y() + root.height(), "示范开着时主按钮不在窗口正文里：" + layout);
        checkState(start.y() >= canvas.y() + canvas.height() || start.y() + start.height() <= canvas.y(),
                "示范开着时主按钮压在示范上：" + layout);
        ScreenRectangle stageArea = canvas.demo().orElseThrow().pane().stageArea();
        checkState(stageArea.height() >= MIN_STAGE_HEIGHT, "示范的画面被挤得只剩 " + stageArea.height() + " 高：" + layout);
        checkState(!module.gatheringView().getBreathing().getActive(), "示范还开着，吐纳已经开始了");
        BreathClipTools.capture(client, "breath_start_demo.png");
        clickStart("第二下");
        checkState(canvas.demo().isEmpty(), "示范开着点主按钮，示范没有收起");
        checkState(BreathingTutorial.seen(), "从示范直接开始以后没有记下已读");
        next(Stage.STARTING);
    }

    private void starting(Minecraft client) {
        // 开始的请求发给整合服了，等它把吐纳标成进行中；窗口排回平时的样子再拍一张。
        if (!module.gatheringView().getBreathing().getActive()) {
            checkState(ticks - stageTick < START_TICKS, "示范开着点了主按钮，吐纳没有开始：" + layout);
            return;
        }
        if (ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        BreathClipTools.capture(client, "breath_start_active.png");
        next(Stage.CAPTURED);
    }

    private void captured(Minecraft client) {
        if (ticks - stageTick >= CAPTURE_TICKS) {
            finish(client, null);
        }
    }

    private void clickStart(String which) {
        // 从窗口正文的根按玩家真点的位置往下派发（owo 的鼠标事件用相对组件左上角的位置）：
        // 主按钮要是被挪到了正文外面、或者上面盖着别的组件，这一下到不了它。
        ParentUIComponent root = module.cultivationPanel().root();
        UIComponent start = root.childById(UIComponent.class, START_BUTTON);
        int pointX = start.x() + start.width() / 2;
        int pointY = start.y() + start.height() / 2;
        checkState(root.isInBoundingBox(pointX, pointY), which + "：主按钮不在窗口正文里，" + bounds(start)
                + "，正文 " + bounds(root));
        checkState(root.childAt(pointX, pointY) == start, which + "：主按钮上面盖着别的组件 "
                + root.childAt(pointX, pointY));
        boolean handled = root.onMouseDown(new MouseButtonEvent(pointX - root.x(), pointY - root.y(),
                new MouseButtonInfo(0, 0)), false);
        checkState(handled, which + "：点主按钮没有反应");
    }

    private static String bounds(UIComponent component) {
        return "[" + component.x() + "," + component.y() + " " + component.width() + "x" + component.height() + "]";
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
            Files.writeString(REPORT, "success=" + (failure == null) + "\nfailure=" + failure + "\nlayout=" + layout + "\n");
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        client.stop();
    }
}
