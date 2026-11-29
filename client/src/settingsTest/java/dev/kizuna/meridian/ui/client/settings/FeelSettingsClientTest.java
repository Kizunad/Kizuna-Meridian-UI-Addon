package dev.kizuna.meridian.ui.client.settings;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.client.SettingsWindowProbe;
import dev.kizuna.inventoryui.workspace.UiVersion;
import dev.kizuna.meridian.technique.fabric.client.TechniqueAimAssistClient;
import dev.kizuna.meridian.technique.fabric.client.TechniqueFeelSettings;
import dev.kizuna.meridian.technique.fabric.world.TechniqueAimAssist;
import dev.kizuna.meridian.ui.api.settings.MeridianSettings;
import dev.kizuna.meridian.ui.client.settings.combat.TechniqueFeelSettingsProvider;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.core.ParentUIComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;
import static com.google.common.base.Preconditions.checkState;

/**
 * 中央设置的功法手感页：新版工作台、旧版工作台、新版 E 背包三处各打开一次，开了以后过 20 刻还在；
 * 在页上切开关、保存，关掉重开还在；辅助瞄准切换后服务端的偏好跟着变。全部走真实 GLFW 输入（E 背包的窗口层
 * 挂在 Fabric 屏幕事件上，直接调 screen.mouseClicked 会绕过它）。
 * 只在 -PsettingsJourney=feel 时运行（系统属性 meridian.settings.journey），报告写姿态设置那一份结果文件。
 */
public final class FeelSettingsClientTest implements ClientModInitializer {
    static final String JOURNEY = "feel";
    private static final Path REPORT = Path.of("../stance-settings-results.txt");
    private static final int READY_TICKS = 80;
    private static final int SETTLE_TICKS = 20;
    private static final int TIMEOUT_TICKS = 2400;
    private static final String WINDOW_TYPE = "meridian_ui:settings_window";
    // 功法手感页组件的稳定 ID（页面类在 combat 子包里、只在包内可见，这里照抄）。
    private static final String SAVE_ID = "feel-save";
    private static final String FEEDBACK_ID = "feel-feedback";
    private final Minecraft game = Minecraft.getInstance();
    private final List<String> evidence = new ArrayList<>();
    private final List<Step> steps = List.of(this::prepare, this::baselineSent,
            this::modernOpen, this::modernStays, this::modernToggleFlash, this::modernSave, this::modernSaved,
            this::modernClose, this::modernReopen, this::modernReopened,
            this::classicOpen, this::classicStays, this::classicToggleAim, this::classicSave, this::classicSaved,
            this::classicClose, this::classicReopen, this::classicReopened,
            this::backpackOpen, this::backpackSettings, this::backpackStays, this::backpackToggleBoth,
            this::backpackSave, this::backpackSaved, this::backpackEscape, this::backpackEscaped,
            this::backpackReopen, this::backpackReopened, this::finish);
    private int ticks;
    private int stage;
    private int stageTick;
    private boolean finished;
    private String originalConfig;
    private CompletableFuture<TechniqueAimAssist.Preference> serverPreference;

    @FunctionalInterface
    private interface Step {
        boolean run(Minecraft client) throws Exception;
    }

    @Override
    public void onInitializeClient() {
        if (!JOURNEY.equals(System.getProperty("meridian.settings.journey"))) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (finished) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT_TICKS, "超时 stage=%s", stage);
            if (ticks < READY_TICKS || client.player == null || client.gui.overlay() != null) {
                return;
            }
            stageTick++;
            if (steps.get(stage).run(client)) {
                evidence.add("stage=" + stage + " PASS tick=" + ticks);
                stage++;
                stageTick = 0;
            }
        } catch (Throwable failure) {
            report(failure);
        }
    }

    // ---------------------------------------------------------------- 起点
    private boolean prepare(Minecraft client) throws Exception {
        // 记下原配置，结束时原样写回；从四个开关全开、辅助瞄准开起。
        Path config = FabricLoader.getInstance().getConfigDir().resolve("meridian-technique-feel.toml");
        originalConfig = Files.exists(config) ? Files.readString(config) : null;
        var start = TechniqueFeelSettings.load();
        TechniqueFeelSettings.save(new TechniqueFeelSettings(start.hitParticles(), start.blood(), true, true, true, true));
        TechniqueAimAssistClient.save(true);
        evidence.add("起点配置 " + TechniqueFeelSettings.load() + " aim_assist=" + TechniqueAimAssistClient.load());
        serverPreference = askServer(client);
        return true;
    }

    private boolean baselineSent(Minecraft client) {
        if (!serverPreference.isDone()) {
            return false;
        }
        checkState(serverPreference.join() == TechniqueAimAssist.Preference.ON, "起点服务端辅助瞄准不是开");
        return true;
    }

    // ---------------------------------------------------------------- 新版工作台
    private boolean modernOpen(Minecraft client) {
        runtime().uiVersion(UiVersion.MODERN);
        client.gui.setScreen(null);
        return open("新版工作台");
    }

    private boolean modernStays(Minecraft client) {
        return stays(client, "新版工作台", "modern-feel-page");
    }

    private boolean modernToggleFlash(Minecraft client) {
        return clickAndExpect(client, "feel-flash", "命中闪光：关");
    }

    private boolean modernSave(Minecraft client) {
        return clickButton(client, SAVE_ID);
    }

    private boolean modernSaved(Minecraft client) {
        if (stageTick < 3) {
            return false;
        }
        checkState(!TechniqueFeelSettings.load().flash(), "新版：保存后配置里的命中闪光没关");
        checkState(feedback().contains("已保存"), "新版：没有显示已保存：%s", feedback());
        evidence.add("新版保存后配置 " + TechniqueFeelSettings.load());
        return capture(client, "modern-flash-off-saved");
    }

    private boolean modernClose(Minecraft client) {
        // 离开工作区，设置窗口跟着关掉。
        if (stageTick == 1) {
            client.gui.setScreen(null);
            return false;
        }
        if (stageTick < 5) {
            return false;
        }
        checkState(settingsWindows() == 0, "离开新版工作台后设置窗口还在");
        return true;
    }

    private boolean modernReopen(Minecraft client) {
        return open("新版工作台（重开）");
    }

    private boolean modernReopened(Minecraft client) {
        if (stageTick < SETTLE_TICKS) {
            return false;
        }
        checkState(label("feel-flash").equals("命中闪光：关"), "新版重开后命中闪光不是关：%s", label("feel-flash"));
        return capture(client, "modern-reopened");
    }

    // ---------------------------------------------------------------- 旧版工作台
    private boolean classicOpen(Minecraft client) {
        runtime().uiVersion(UiVersion.CLASSIC);
        client.gui.setScreen(null);
        return open("旧版工作台");
    }

    private boolean classicStays(Minecraft client) {
        return stays(client, "旧版工作台", "classic-feel-page");
    }

    private boolean classicToggleAim(Minecraft client) {
        return clickAndExpect(client, "feel-aim-assist", "辅助瞄准：关");
    }

    private boolean classicSave(Minecraft client) {
        return clickButton(client, SAVE_ID);
    }

    private boolean classicSaved(Minecraft client) {
        // 保存后客户端把偏好发给服务端，服务端那份跟着变关。
        if (stageTick == 3) {
            checkState(!TechniqueAimAssistClient.load(), "旧版：保存后配置里的辅助瞄准没关");
            serverPreference = null;
        }
        if (stageTick < 3 || !serverReached(client, TechniqueAimAssist.Preference.OFF, "旧版")) {
            return false;
        }
        evidence.add("旧版保存后 aim_assist=" + TechniqueAimAssistClient.load() + " 服务端=" + serverPreference.join());
        return capture(client, "classic-aim-off-saved");
    }

    private boolean classicClose(Minecraft client) {
        if (stageTick == 1) {
            client.gui.setScreen(null);
            return false;
        }
        if (stageTick < 5) {
            return false;
        }
        checkState(settingsWindows() == 0, "离开旧版工作台后设置窗口还在");
        return true;
    }

    private boolean classicReopen(Minecraft client) {
        return open("旧版工作台（重开）");
    }

    private boolean classicReopened(Minecraft client) {
        if (stageTick < SETTLE_TICKS) {
            return false;
        }
        checkState(label("feel-aim-assist").equals("辅助瞄准：关"), "旧版重开后辅助瞄准不是关：%s",
                label("feel-aim-assist"));
        checkState(label("feel-flash").equals("命中闪光：关"), "旧版重开后命中闪光不是关：%s", label("feel-flash"));
        return capture(client, "classic-reopened");
    }

    // ---------------------------------------------------------------- 新版 E 背包
    private boolean backpackOpen(Minecraft client) {
        // 新版、不开工作台：切到生存（姿态设置的世界里玩家是创造，按 E 开的是创造物品栏），按 E 开背包，窗口层挂在背包上。
        if (stageTick == 1) {
            runtime().uiVersion(UiVersion.MODERN);
            client.gui.setScreen(null);
            var id = client.player.getUUID();
            var server = client.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayer(id).setGameMode(GameType.SURVIVAL));
            return false;
        }
        if (stageTick == 5) {
            pressKey(client, GLFW.GLFW_KEY_E);
            return false;
        }
        if (stageTick < 15) {
            return false;
        }
        checkState(client.gui.screen() instanceof InventoryScreen, "按 E 没开背包：%s", client.gui.screen());
        checkState(runtime().layer(client.gui.screen()).isPresent(), "E 背包上没挂窗口层");
        return true;
    }

    private boolean backpackSettings(Minecraft client) {
        return open("新版 E 背包");
    }

    private boolean backpackStays(Minecraft client) {
        if (!stays(client, "新版 E 背包", "backpack-feel-page")) {
            return false;
        }
        checkState(client.gui.screen() instanceof InventoryScreen, "在背包里开设置把背包换成了别的屏幕：%s",
                client.gui.screen());
        return true;
    }

    private boolean backpackToggleBoth(Minecraft client) {
        if (stageTick == 1) {
            clickButton(client, "feel-flash");
            return false;
        }
        if (stageTick == 4) {
            clickButton(client, "feel-aim-assist");
            return false;
        }
        if (stageTick < 7) {
            return false;
        }
        checkState(label("feel-flash").equals("命中闪光：开"), "背包里命中闪光没切回开：%s", label("feel-flash"));
        checkState(label("feel-aim-assist").equals("辅助瞄准：开"), "背包里辅助瞄准没切回开：%s", label("feel-aim-assist"));
        return true;
    }

    private boolean backpackSave(Minecraft client) {
        return clickButton(client, SAVE_ID);
    }

    private boolean backpackSaved(Minecraft client) {
        if (stageTick == 3) {
            checkState(TechniqueFeelSettings.load().flash(), "背包：保存后配置里的命中闪光没开");
            checkState(TechniqueAimAssistClient.load(), "背包：保存后配置里的辅助瞄准没开");
            serverPreference = null;
        }
        if (stageTick < 3 || !serverReached(client, TechniqueAimAssist.Preference.ON, "背包")) {
            return false;
        }
        evidence.add("背包保存后配置 " + TechniqueFeelSettings.load() + " aim_assist=" + TechniqueAimAssistClient.load()
                + " 服务端=" + serverPreference.join());
        return capture(client, "backpack-restored-saved");
    }

    private boolean backpackEscape(Minecraft client) {
        // Esc 先关最上面的窗口（设置），背包还开着（E 键第 4 步的约定）。
        pressKey(client, GLFW.GLFW_KEY_ESCAPE);
        return true;
    }

    private boolean backpackEscaped(Minecraft client) {
        if (stageTick < 5) {
            return false;
        }
        checkState(settingsWindows() == 0, "Esc 后设置窗口还在");
        checkState(client.gui.screen() instanceof InventoryScreen, "Esc 把背包也关了：%s", client.gui.screen());
        return true;
    }

    private boolean backpackReopen(Minecraft client) {
        return open("新版 E 背包（重开）");
    }

    private boolean backpackReopened(Minecraft client) {
        if (stageTick < SETTLE_TICKS) {
            return false;
        }
        checkState(label("feel-flash").equals("命中闪光：开"), "背包重开后命中闪光不是开：%s", label("feel-flash"));
        checkState(label("feel-aim-assist").equals("辅助瞄准：开"), "背包重开后辅助瞄准不是开：%s",
                label("feel-aim-assist"));
        return capture(client, "backpack-reopened");
    }

    private boolean finish(Minecraft client) throws Exception {
        client.gui.setScreen(null);
        report(null);
        return true;
    }

    // ---------------------------------------------------------------- 工具
    private boolean open(String place) {
        var result = MeridianSettings.open(TechniqueFeelSettingsProvider.ID);
        evidence.add(place + "：打开中央设置的功法手感页 " + result.status() + " 屏幕 "
                + simpleName(game.gui.screen()));
        checkState(result.status() == MeridianSettings.Status.OPENED, "%s：打开结果 %s", place, result.status());
        return true;
    }

    private boolean stays(Minecraft client, String place, String screenshot) {
        // 开了以后过 20 刻：设置窗口还在、当前屏幕挂着窗口层、页面是功法手感。
        if (stageTick < SETTLE_TICKS) {
            return false;
        }
        checkState(settingsWindows() == 1, "%s：开了 %s 刻后设置窗口没了（屏幕 %s）", place, SETTLE_TICKS,
                simpleName(client.gui.screen()));
        checkState(runtime().layer(client.gui.screen()).isPresent(), "%s：当前屏幕没挂窗口层", place);
        checkState(settingsRoot().childById(ButtonComponent.class, "feel-aim-assist") != null, "%s：不在功法手感页", place);
        evidence.add(place + "：过 " + SETTLE_TICKS + " 刻设置窗口还在，屏幕 " + simpleName(client.gui.screen())
                + "，页上 " + buttonLabels());
        return capture(client, screenshot);
    }

    private boolean clickAndExpect(Minecraft client, String id, String expected) {
        if (stageTick == 1) {
            clickButton(client, id);
            return false;
        }
        if (stageTick < 4) {
            return false;
        }
        checkState(label(id).equals(expected), "点 %s 后按钮是 %s，应为 %s", id, label(id), expected);
        return true;
    }

    private boolean clickButton(Minecraft client, String id) {
        var button = settingsRoot().childById(ButtonComponent.class, id);
        checkState(button != null, "找不到按钮 %s", id);
        click(client, button.x() + button.width() / 2.0, button.y() + button.height() / 2.0);
        return true;
    }

    private String label(String id) {
        return settingsRoot().childById(ButtonComponent.class, id).getMessage().getString();
    }

    private String feedback() {
        return settingsRoot().childById(LabelComponent.class, FEEDBACK_ID).text().getString();
    }

    private List<String> buttonLabels() {
        var labels = new ArrayList<String>();
        for (String id : List.of("feel-shake", "feel-view-punch", "feel-slow-motion", "feel-flash", "feel-aim-assist")) {
            labels.add(label(id));
        }
        return labels;
    }

    private ParentUIComponent settingsRoot() {
        var windows = runtime().workspace().windows().snapshot().stream()
                .filter(window -> window.key().windowType().equals(WINDOW_TYPE)).toList();
        checkState(windows.size() == 1, "设置窗口不是唯一实例：%s", windows.size());
        return SettingsWindowProbe.content(windows.getFirst().key());
    }

    private long settingsWindows() {
        return runtime().workspace().windows().snapshot().stream()
                .filter(window -> window.key().windowType().equals(WINDOW_TYPE)).count();
    }

    private static dev.kizuna.inventoryui.client.ClientRuntime runtime() {
        return InventoryUiClient.runtime();
    }

    private static String simpleName(Object screen) {
        return screen == null ? "无" : screen.getClass().getSimpleName();
    }

    private boolean serverReached(Minecraft client, TechniqueAimAssist.Preference expected, String place) {
        // 客户端发的包和这里提交的读取在服务端谁先谁后不一定，每刻再问一次，3 秒内要变过去。
        if (serverPreference != null && serverPreference.isDone() && serverPreference.join() == expected) {
            evidence.add(place + "：保存后第 " + stageTick + " 刻服务端辅助瞄准 = " + expected);
            return true;
        }
        checkState(stageTick < 60, "%s：保存后 3 秒服务端辅助瞄准还不是 %s", place, expected);
        if (serverPreference == null || serverPreference.isDone()) {
            serverPreference = askServer(client);
        }
        return false;
    }

    private CompletableFuture<TechniqueAimAssist.Preference> askServer(Minecraft client) {
        // 偏好表在服务端线程上读。
        var id = client.player.getUUID();
        var server = client.getSingleplayerServer();
        return CompletableFuture.supplyAsync(() -> TechniqueAimAssist.preference(id), server);
    }

    private static void click(Minecraft client, double guiX, double guiY) {
        // 和真鼠标一样走 GLFW 回调：光标移过去，按下、松开。
        long handle = client.getWindow().handle();
        double scale = client.getWindow().getGuiScale();
        GLFWCursorPosCallback cursor = GLFW.glfwSetCursorPosCallback(handle, null);
        GLFW.glfwSetCursorPosCallback(handle, cursor);
        cursor.invoke(handle, guiX * scale, guiY * scale);
        GLFWMouseButtonCallback button = GLFW.glfwSetMouseButtonCallback(handle, null);
        GLFW.glfwSetMouseButtonCallback(handle, button);
        button.invoke(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0);
        button.invoke(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0);
    }

    private static void pressKey(Minecraft client, int key) {
        long handle = client.getWindow().handle();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(handle, null);
        GLFW.glfwSetKeyCallback(handle, callback);
        callback.invoke(handle, key, 0, GLFW.GLFW_PRESS, 0);
        callback.invoke(handle, key, 0, GLFW.GLFW_RELEASE, 0);
    }

    private boolean capture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.gameRenderer.mainRenderTarget(), 1, message -> { });
        evidence.add("screenshot=" + name);
        return true;
    }

    private void report(Throwable failure) {
        finished = true;
        try {
            if (originalConfig != null) {
                Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("meridian-technique-feel.toml"),
                        originalConfig);
            }
            Files.writeString(REPORT, "success=" + (failure == null) + "\n" + String.join("\n", evidence)
                    + "\nerror=" + (failure == null ? "null" : failure) + "\n");
        } catch (Exception writeFailure) {
            throw new IllegalStateException(writeFailure);
        }
        game.stop();
    }
}
