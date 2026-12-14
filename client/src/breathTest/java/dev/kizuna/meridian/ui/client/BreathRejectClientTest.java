package dev.kizuna.meridian.ui.client;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.workspace.UiVersion;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringResponse;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.RequestFailure;
import org.lwjgl.glfw.GLFW;
import dev.kizuna.meridian.fabric.MeridianChannels;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathControl;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringRequest;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import dev.kizuna.inventoryui.window.UiWindowManager.WindowState;
import dev.kizuna.meridian.progression.client.ClientProgression;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringView;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import static com.google.common.base.Preconditions.checkState;

/**
 * 真客户端里看吐纳纳不进时窗口写不写原因：开全脉的玩家先到末地（那里没有灵气），开正式的吐纳窗口自动吐纳，
 * 拍 25 秒（头几秒不该写，之后余力条下面写出原因）；再回主世界重开窗口、重新开始吐纳，拍 25 秒（纳入量在涨，不写）。
 * 写不写、写什么都是窗口照服务端发来的吐纳视图自己判断的，这里不喂数据，游戏也不调快。
 */
public final class BreathRejectClientTest implements ClientModInitializer {
    private static final Path REPORT = Path.of("../breath-reject-results.txt");
    /** 每张图对应的事实一行：服务端发来的吐纳视图里写着什么、窗口那一行写了什么。 */
    private static final Path FACTS = Path.of("../breath-reject-facts.tsv");
    private static final String FACTS_HEADER = "张\t段\t在吐纳\t纳入\t受阻原因\t当地有灵气\t当地浓度\t窗口那一行\n";
    private static final int READY_TICKS = 60;
    private static final int SETTLE_TICKS = 40;
    /** 末地、主世界各拍这么多游戏 tick（25 秒），每这么多 tick 拍一张。 */
    private static final int PART_TICKS = 500;
    private static final int SHOT_EVERY = 10;
    private static final int TIMEOUT_TICKS = 2 * PART_TICKS + 2_000;
    /** 纳入量要比一个呼吸周期还久没涨才写原因，头这么多 tick 里不该出现。 */
    private static final int QUIET_TICKS = 160;
    private static final int GUI_SCALE = 2;
    /** 两位小数下看得见的纳入量。 */
    private static final double VISIBLE_QI = 0.005;
    private static final List<String> SETUP = List.of("meridian progression unlock", "meridian opening complete @s all",
            "gamemode creative", "execute in minecraft:the_end run tp @s 8.5 100 8.5");
    private static final List<String> HOME = List.of("execute in minecraft:overworld run tp @s 8.5 100 8.5");
    /** 到了以后给脚下垫一层、四周清空，免得掉进虚空或者卡在石头里。 */
    private static final List<String> ROOM = List.of("fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 minecraft:stone",
            "fill ~-3 ~ ~-3 ~3 ~3 ~3 minecraft:air");

    private enum Stage { PREPARE, ARRIVE, OPEN, START, BARREN, LAYOUT, RETURN, REOPEN, RESTART, HOME, CONFLICT, DONE }

    /** 排版检查：原版默认窗口 854×480（GUI 自动缩放）下，吐纳窗口默认大小和能缩到的最小，两版窗口各看一遍。 */
    private record LayoutCase(UiVersion version, boolean smallest) { }

    private static final List<LayoutCase> LAYOUT_CASES = List.of(new LayoutCase(UiVersion.CLASSIC, false),
            new LayoutCase(UiVersion.CLASSIC, true), new LayoutCase(UiVersion.MODERN, false),
            new LayoutCase(UiVersion.MODERN, true));
    /** 被拒的回执写在那一行：一条没有译文的内部码，一条最长的有译文的。 */
    private static final List<FailureCode> LAYOUT_FAILURES = List.of(FailureCode.REQUEST_ID_CONFLICT,
            FailureCode.CAPACITY_EXCEEDED);
    private static final int VANILLA_WIDTH = 854;
    private static final int VANILLA_HEIGHT = 480;
    /** 换尺寸、开窗后等这么多 tick 排版落定；每条回执再等这么多 tick 画出来。 */
    private static final int LAYOUT_SETTLE_TICKS = 30;
    private static final int LAYOUT_SHOW_TICKS = 10;
    private static final int SIZE_WAIT_TICKS = 200;

    private Stage stage = Stage.PREPARE;
    private int ticks;
    private int stageTick;
    private CompletableFuture<Void> command;
    private BodyUiModule module;
    private WindowState window;
    private boolean startClicked;
    private boolean automaticClicked;
    private static final int START_WAIT_TICKS = 200;
    private int screenshots;
    private int firstWritten = -1;
    private String written = "";
    private double storedAtHome;
    private final StringBuilder shotFacts = new StringBuilder(FACTS_HEADER);
    private final List<String> layoutProblems = new java.util.ArrayList<>();
    /** 撞号后看这么多 tick：够查一次、重发一次、收到回执。 */
    private static final int CONFLICT_TICKS = 60;
    private long conflictSequence;
    private String conflictShown = "";
    private int sizeWaitTicks;
    private boolean sizeWaiting;
    private int layoutChecks;

    @Override
    public void onInitializeClient() {
        // 测试入口只在专用运行任务中加载，失败也写报告并退出；点的是别的场景时不动手。
        if (BreathClipTools.selected("reject")) {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(Minecraft client) {
        if (stage == Stage.DONE) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT_TICKS, "吐纳被拒客户端验收超时：" + stage);
            if (ticks < READY_TICKS || client.player == null || client.getSingleplayerServer() == null
                    || client.gui.overlay() != null || !ClientProgression.synchronizedWithServer()) {
                return;
            }
            switch (stage) {
                case PREPARE -> prepare(client);
                case ARRIVE -> arrive(client, Level.END, Stage.OPEN);
                case OPEN -> open(Stage.START);
                case START -> start(Stage.BARREN);
                case BARREN -> barren(client);
                case LAYOUT -> layout(client);
                case RETURN -> arrive(client, Level.OVERWORLD, Stage.REOPEN);
                case REOPEN -> open(Stage.RESTART);
                case RESTART -> restart();
                case HOME -> home(client);
                case CONFLICT -> conflict(client);
                case DONE -> { }
            }
        } catch (Throwable failure) {
            finish(client, failure.toString());
        }
    }

    private void prepare(Minecraft client) {
        // 用正式命令解锁、开全脉、换创造，再传到末地。
        module = BreathClipTools.module();
        client.options.guiScale().set(GUI_SCALE);
        client.resizeGui();
        command = BreathClipTools.run(client, SETUP);
        next(Stage.ARRIVE);
    }

    private void arrive(Minecraft client, ResourceKey<Level> dimension, Stage after) {
        // 等传送落地，再垫脚、清空四周。
        if (!command.isDone() || client.player.level().dimension() != dimension
                || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        command.join();
        command = BreathClipTools.run(client, ROOM);
        next(after);
    }

    private void open(Stage after) {
        // 窗口、面板都走正式工厂；换维度会把窗口关掉，回主世界以后照样重开一次。
        // 末地没有灵气，这里只管开窗，不等当地环境。
        if (!command.isDone() || !ClientProgression.canGather() || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        command.join();
        var runtime = InventoryUiClient.runtime();
        runtime.motion(false /* enabled */);
        runtime.uiVersion(BreathClipTools.version());
        runtime.openWorkspace();
        window = runtime.open("meridian_ui:cultivation", null);
        startClicked = false;
        automaticClicked = false;
        next(after);
    }

    private void start(Stage after) {
        // 和玩家一样：没勾「自动吐纳」就先勾上，再点开始；等服务端确认吐纳开始了再开拍。
        GatheringView view = module.gatheringView();
        if (module.cultivationPanel() == null || view == null || ticks - stageTick < SETTLE_TICKS) {
            return;
        }
        var breath = view.getBreathing();
        if (startClicked) {
            if (breath.getActive() && breath.getAutomatic()) {
                next(after);
            }
            return;
        }
        if (!breath.getAvailable() || breath.getActive()) {
            return;
        }
        if (!breath.getAutomatic() && !automaticClicked) {
            BreathClipTools.click(module, "breathing-automatic");
            automaticClicked = true;
        }
        // 窗口开着会定时查一次状态，查询在途时「开始」暂不可点；和玩家一样等它能点了再点，最多等 START_WAIT_TICKS。
        startClicked = BreathClipTools.tryClick(module, "breathing-start");
        checkState(startClicked || ticks - stageTick < SETTLE_TICKS + START_WAIT_TICKS,
                "「开始」一直点不上");
    }

    private void barren(Minecraft client) {
        // 末地：记下那一行第一次出现在第几 tick、写的什么；拍满 25 秒后核对，再回主世界。
        int elapsed = ticks - stageTick;
        String line = String.join(" / ", noticeLines());
        if (!line.isEmpty() && firstWritten < 0) {
            firstWritten = elapsed;
            written = line;
        }
        shoot(client, elapsed, "末地", line);
        if (elapsed < PART_TICKS) {
            return;
        }
        checkState(firstWritten >= QUIET_TICKS, "原因出现得太早或者没出现：第 " + firstWritten + " tick");
        checkState(line.startsWith("未纳入："), "拍完时窗口没写原因：" + line);
        next(Stage.LAYOUT);
    }

    private void layout(Minecraft client) {
        // 每组：换到 854×480、换版、重开窗口（最小那组再把窗口拉到最小），等排版落定；
        // 然后照服务端回执的样子把两条被拒依次交给正式模块，各拍一张、量一遍。
        int elapsed = ticks - stageTick;
        int perFailure = LAYOUT_SHOW_TICKS;
        int perCase = LAYOUT_SETTLE_TICKS + LAYOUT_FAILURES.size() * perFailure;
        int index = elapsed / perCase;
        if (index >= LAYOUT_CASES.size()) {
            // 排版问题先记着，撞号那段照样跑完，两边的问题一起报。
            var runtime = InventoryUiClient.runtime();
            runtime.uiVersion(BreathClipTools.version());
            GLFW.glfwSetWindowSize(client.getWindow().handle(), 1280, 960);
            client.options.guiScale().set(GUI_SCALE);
            client.resizeGui();
            command = BreathClipTools.run(client, HOME);
            next(Stage.RETURN);
            return;
        }
        LayoutCase scene = LAYOUT_CASES.get(index);
        int step = elapsed % perCase;
        var runtime = InventoryUiClient.runtime();
        if (step == 0) {
            sizeWaitTicks = 0;
            GLFW.glfwSetWindowSize(client.getWindow().handle(), VANILLA_WIDTH, VANILLA_HEIGHT);
            client.options.guiScale().set(0);
            client.resizeGui();
            runtime.uiVersion(scene.version());
            runtime.openWorkspace();
            window = runtime.open("meridian_ui:cultivation", null);
        }
        if (step > 0 && step < LAYOUT_SETTLE_TICKS && !vanillaSized(client)) {
            // 窗口管理器偶尔吞掉头一次改尺寸（上一轮头一组一直停在 1280×960）：没到 854×480 就停在这一步，
            // 每 5 tick 再要一次，到了再按真尺寸排；等太久就直接报。
            checkState(++sizeWaitTicks <= SIZE_WAIT_TICKS, "游戏窗口一直改不到 854×480，停在 "
                    + client.getWindow().getWidth() + "×" + client.getWindow().getHeight());
            if (sizeWaitTicks % 5 == 0) {
                GLFW.glfwSetWindowSize(client.getWindow().handle(), VANILLA_WIDTH, VANILLA_HEIGHT);
            }
            stageTick++;
            sizeWaiting = true;
            return;
        }
        if (sizeWaiting) {
            sizeWaiting = false;
            client.resizeGui();
        }
        if (step == 5) {
            // 改窗口大小是异步的：头一组时窗口事件晚到，开窗那一下还按旧尺寸排；落定后再按真尺寸排一遍。
            client.resizeGui();
        }
        if (step == 8 && scene.smallest()) {
            // 和玩家拖右下角一样走窗口管理器的改尺寸，填 1×1 由它夹到这个窗口允许的最小。
            checkState(runtime.workspace().windows().resize(window.key(), "1", "1"), "吐纳窗口改不了尺寸");
        }
        if (step < LAYOUT_SETTLE_TICKS) {
            return;
        }
        int shown = step - LAYOUT_SETTLE_TICKS;
        FailureCode code = LAYOUT_FAILURES.get(shown / perFailure);
        module.receiveGathering(GatheringResponse.newBuilder().setProtocolVersion(1).setRequestId("state")
                .setFailure(RequestFailure.newBuilder().setCode(code)).build());
        if (shown % perFailure != perFailure - 1) {
            return;
        }
        String label = String.format(Locale.ROOT, "%s%s窗口 %s", scene.version(), scene.smallest() ? "最小" : "默认",
                code);
        BreathClipTools.capture(client, String.format(Locale.ROOT, "layout_%02d_%s_%s_%s.png", layoutChecks++,
                scene.version().name().toLowerCase(Locale.ROOT), scene.smallest() ? "min" : "default",
                code.name().toLowerCase(Locale.ROOT)));
        String found = BreathNoticeLayout.problems(client, module.cultivationPanel(), label);
        if (!vanillaSized(client)) {
            found = (found.isEmpty() ? label : found) + "：游戏窗口不是 854×480，而是 " + client.getWindow().getWidth()
                    + "×" + client.getWindow().getHeight();
        }
        if (!found.isEmpty()) {
            layoutProblems.add(found);
        }
    }

    private static boolean vanillaSized(Minecraft client) {
        // 游戏窗口此刻是不是原版默认的 854×480。
        return client.getWindow().getWidth() == VANILLA_WIDTH && client.getWindow().getHeight() == VANILLA_HEIGHT;
    }

    private void restart() {
        // 回到主世界：等带当地环境的吐纳视图，再照开头那样重新开始吐纳。
        GatheringView view = module.gatheringView();
        if (!command.isDone() || view == null || !view.getEnvironment().getAvailable()) {
            stageTick = ticks;
            return;
        }
        storedAtHome = view.getBreathing().getStoredQi();
        start(Stage.HOME);
    }

    private void home(Minecraft client) {
        // 主世界：纳入量涨起来，那一行就该没了。
        int elapsed = ticks - stageTick;
        String line = String.join(" / ", noticeLines());
        shoot(client, elapsed, "主世界", line);
        if (elapsed < PART_TICKS) {
            return;
        }
        double gained = module.gatheringView().getBreathing().getStoredQi() - storedAtHome;
        checkState(gained >= VISIBLE_QI, "回到主世界以后纳入量没涨：" + gained);
        checkState(line.isEmpty(), "纳入量在涨，窗口还写着：" + line);
        next(Stage.CONFLICT);
    }

    private void conflict(Minecraft client) {
        // 撞号：服务端替玩家发了一条吐纳控制（像走动时替玩家结束吐纳那样，用掉下一个序号），玩家同一刻点了「自动」。
        // 玩家这一下的回执是序号冲突；窗口不能把内部码写出来，玩家取消自动的意图也不能丢。
        int elapsed = ticks - stageTick;
        GatheringView view = module.gatheringView();
        if (elapsed == SETTLE_TICKS) {
            var breath = view.getBreathing();
            checkState(breath.getActive() && breath.getAutomatic(), "撞号前应在自动吐纳：" + breath);
            long sequence = breath.getSequence() + 1;
            String body = view.getBody().getId();
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            // 在整合服线程上等它处理完，这一 tick 里客户端还收不到回执，接着点的那一下必然用同一个序号。
            CompletableFuture.runAsync(() -> server.getPlayerList().getPlayer(playerId).connection
                    .handleCustomPayload(new ServerboundCustomPayloadPacket(MeridianChannels.GATHERING_REQUEST.payload(
                            GatheringRequest.newBuilder().setProtocolVersion(1)
                                    .setRequestId(java.util.UUID.randomUUID().toString()).setBodyId(body)
                                    .setBreath(BreathControl.newBuilder().setAction(BreathAction.HOLD)
                                            .setSequence(sequence))
                                    .build().toByteArray()))), server).join();
            BreathClipTools.click(module, "breathing-automatic");
            conflictSequence = sequence;
            BreathClipTools.capture(client, "conflict_0_clicked.png");
            return;
        }
        if (elapsed <= SETTLE_TICKS) {
            return;
        }
        String line = String.join(" / ", noticeLines());
        if (!line.isEmpty() && !line.startsWith("未纳入：") && conflictShown.isEmpty()) {
            conflictShown = line;
            BreathClipTools.capture(client, "conflict_1_shown.png");
        }
        if (elapsed < SETTLE_TICKS + CONFLICT_TICKS) {
            return;
        }
        BreathClipTools.capture(client, "conflict_2_after.png");
        var breath = module.gatheringView().getBreathing();
        var problems = new java.util.ArrayList<String>();
        if (!layoutProblems.isEmpty()) {
            problems.add("吐纳窗口受阻那一行排版有问题：" + String.join(" || ", layoutProblems));
        }
        if (!conflictShown.isEmpty()) {
            problems.add("撞号后窗口写了被拒：" + conflictShown);
        }
        if (breath.getSequence() <= conflictSequence || breath.getAutomatic()) {
            problems.add("撞号后玩家取消自动的那一下没有生效：序号 " + breath.getSequence() + "（撞的是 "
                    + conflictSequence + "），自动 " + breath.getAutomatic());
        }
        finish(client, problems.isEmpty() ? null : String.join(" ### ", problems));
    }

    private List<String> noticeLines() {
        // 窗口里画原因的那个正式组件这会儿写的几行；两版窗口各有自己的组件。
        if (module.cultivationPanel() instanceof ModernCultivationPanel modern) {
            return modern.noticeLines();
        }
        return module.cultivationPanel().root().childById(BreathingMeters.RejectionNotice.class,
                "breathing-rejection").lines();
    }

    private void shoot(Minecraft client, int elapsed, String part, String line) {
        // 每 10 tick 拍一张，同时把这一刻吐纳视图里的数和窗口那一行记进事实表。
        if (elapsed % SHOT_EVERY != 0) {
            return;
        }
        BreathClipTools.capture(client, String.format(Locale.ROOT, "reject_%04d.png", screenshots));
        var breath = module.gatheringView().getBreathing();
        var environment = module.gatheringView().getEnvironment();
        shotFacts.append(String.format(Locale.ROOT, "%d\t%s\t%s\t%.2f\t%s\t%s\t%.3f\t%s%n", screenshots, part,
                breath.getActive(), breath.getStoredQi(), breath.getFailure(), environment.getAvailable(),
                environment.getConcentrationPerBlock(), line));
        screenshots++;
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
                    + "\nscreenshots=" + screenshots + "\nfirst_written_tick=" + firstWritten
                    + "\nwritten=" + written + "\nlayout_checks=" + layoutChecks
                    + "\nlayout_problems=" + String.join(" || ", layoutProblems)
                    + "\nconflict_shown=" + conflictShown + "\n");
            Files.writeString(FACTS, shotFacts);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        client.stop();
    }
}
