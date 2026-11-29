package dev.kizuna.meridian.ui.client;

import dev.kizuna.inventoryui.client.ClientModule;
import dev.kizuna.inventoryui.client.InspectionWindowProbe;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.window.UiWindowManager.WindowState;
import dev.kizuna.inventoryui.workspace.UiVersion;
import dev.kizuna.meridian.progression.client.ClientProgression;
import dev.kizuna.meridian.progression.client.ScrollScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import static com.google.common.base.Preconditions.checkState;


/** 真客户端验证四卷阅读、锁定窗口、即时撤权和完整人体渲染接线。 */
public final class InnerVisionClientTest implements ClientModInitializer {
    private static final Path REPORT = Path.of("../inner-vision-results.txt");
    private static final int TIMEOUT_TICKS = 1_600;
    private static final int READY_TICKS = 60;
    private static final int FRAME_SETTLE_TICKS = 30;
    private static final int READING_TICKS = 280;
    private static final PermissionSet OP_PERMISSIONS = LevelBasedPermissionSet.OWNER;
    private static final int GUI_SCALE = 2;
    private static final Identifier SCROLL = Identifier.fromNamespaceAndPath("meridian_progression", "inner_vision_scroll");
    private enum Stage { PREPARE, LOCKED, READ, USE_SCROLL, SCROLL, OPEN, RESET, REOPEN, DONE }
    private Stage stage = Stage.PREPARE;
    private int ticks;
    private int stageTick;
    private CompletableFuture<Void> command;
    private BodyUiModule module;
    private WindowState window;
    private final boolean classic = "classic".equals(System.getProperty("meridian.uiVersion"));

    @Override
    public void onInitializeClient() {
        // 测试入口只在专用运行任务中加载，失败也写报告并退出。
        if (System.getProperty("backpack.e4") != null) {
            new BackpackJourney().register();
        } else if (System.getProperty("hud.width") != null) {
            new HudColumnJourney().register();
        } else if (System.getProperty("surface.width") != null) {
            new SurfaceWindowJourney().register();
        } else if (System.getProperty("breath.width") != null) {
            new BreathWindowJourney().register();
        } else if (System.getProperty("content.width") != null || System.getProperty("layout.width") != null) {
            new ContentWindowJourney().register();
        } else {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(Minecraft client) {
        // 按客户端收到的真实进度推进，不在客户端直接更改投影。
        if (stage == Stage.DONE) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT_TICKS, "内观客户端验收超时：" + stage);
            if (ticks < READY_TICKS || client.player == null || client.getSingleplayerServer() == null
                    || client.gui.overlay() != null || !ClientProgression.synchronizedWithServer()) {
                return;
            }
            switch (stage) {
                case PREPARE -> prepare(client);
                case LOCKED -> openLocked(client);
                case READ -> read(client);
                case USE_SCROLL -> useScroll(client);
                case SCROLL -> inspectScroll(client);
                case OPEN -> openInspection(client);
                case RESET -> verifyReset(client);
                case REOPEN -> verifyReopen(client);
                case DONE -> { }
            }
        } catch (Throwable failure) {
            finish(client, failure.toString());
        }
    }

    private void prepare(Minecraft client) {
        // 只操作从 GameTest 复制的世界，以正式命令设定札记已读、内观未读。
        module = FabricLoader.getInstance().getEntrypoints("kizuna_inventory_ui", ClientModule.class).stream()
                .filter(BodyUiModule.class::isInstance)
                .map(BodyUiModule.class::cast)
                .findFirst()
                .orElseThrow();
        client.options.guiScale().set(GUI_SCALE);
        client.resizeGui();
        command = serverCommands(client, "meridian progression unlock", "meridian progression reset inner_vision");
        next(Stage.LOCKED);
    }

    private void openLocked(Minecraft client) {
        // 未解锁入口仍在菜单，实际工厂返回 LockedNotice，不能生成体表面板。
        if (!command.isDone() || !ClientProgression.canCultivate() || ClientProgression.canInspect()) {
            return;
        }
        command.join();
        var runtime = InventoryUiClient.runtime();
        checkState(runtime.workspace().features("").stream()
                        .anyMatch(feature -> feature.id().equals("meridian_ui:body")),
                "未解锁检视入口从菜单消失");
        if (classic) {
            runtime.uiVersion(UiVersion.CLASSIC);
        } else {
            checkState(runtime.uiVersion() == UiVersion.MODERN, "内观未使用缺省新版");
        }
        runtime.openWorkspace();
        window = runtime.open("meridian_ui:body", null);
        checkState(InspectionWindowProbe.content(window.key()) instanceof LockedNotice, "未解锁没有显示锁定卡");
        checkState(module.panel() == null && module.surfacePanel() == null, "未解锁仍创建体表检视");
        next(Stage.READ);
    }

    private void read(Minecraft client) {
        // 先保存锁定画面，再由服务端给物品；下一阶段从客户端实际右键发送使用包。
        if (ticks - stageTick < FRAME_SETTLE_TICKS) {
            return;
        }
        capture(client, "inner-vision-locked.png");
        client.gui.setScreen(null);
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        command = CompletableFuture.runAsync(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            player.getInventory().setSelectedSlot(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(SCROLL)));
            player.containerMenu.broadcastChanges();
        }, server);
        client.player.getInventory().setSelectedSlot(0);
        next(Stage.USE_SCROLL);
    }

    private void useScroll(Minecraft client) {
        // 等物品同步完成后只发送一次真实右键，不用重复输入促成成功。
        if (!command.isDone() || !client.player.getMainHandItem().is(BuiltInRegistries.ITEM.getValue(SCROLL))) {
            return;
        }
        command.join();
        client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
        next(Stage.SCROLL);
    }

    private void inspectScroll(Minecraft client) {
        // 等正文真实滚入纸面再截图，提前合卷不能撤销服务端已授予的权限。
        if (!ClientProgression.canInspect() || ticks - stageTick < READING_TICKS) {
            return;
        }
        checkState(client.gui.screen() instanceof ScrollScreen, "真实右键没有打开阅读画面");
        checkState(window.closed(), "读卷后旧锁定窗口未关闭");
        capture(client, "inner-vision-scroll.png");
        client.gui.screen().onClose();
        next(Stage.OPEN);
    }

    private void openInspection(Minecraft client) {
        // 授权后实际挂载人体面板，并验证内部骨架层可选。
        if (ticks - stageTick < FRAME_SETTLE_TICKS) {
            return;
        }
        var runtime = InventoryUiClient.runtime();
        runtime.openWorkspace();
        window = runtime.open("meridian_ui:body", null);
        checkState(!(InspectionWindowProbe.content(window.key()) instanceof LockedNotice), "解锁后仍显示锁");
        if (classic) {
            var panel = module.panel();
            checkState(panel != null, "解锁后未创建经典检视窗口");
            panel.layer("skeleton");
        } else {
            var panel = module.surfacePanel();
            checkState(panel != null, "解锁后未创建体表窗口");
            String layer = panel.layers().getFirst().id();
            panel.layer(layer);
            checkState(panel.visibleLayers().contains(layer), "体表窗口未显示已选图层");
        }
        next(Stage.RESET);
    }

    private void verifyReset(Minecraft client) {
        // 保留真实内部层截图，再通过正式单卷命令撤权。
        if (ticks - stageTick < FRAME_SETTLE_TICKS) {
            return;
        }
        capture(client, "inner-vision-unlocked.png");
        command = serverCommands(client, "meridian progression reset inner_vision");
        next(Stage.REOPEN);
    }

    private void verifyReopen(Minecraft client) {
        // 收到重置即关闭实际窗口并释放面板，重新打开只能看到锁。
        if (!command.isDone() || ClientProgression.canInspect()) {
            return;
        }
        command.join();
        checkState(window.closed() && module.panel() == null && module.surfacePanel() == null,
                "重置后内观窗口或渲染资源仍在");
        checkState(ClientProgression.canGather() && ClientProgression.canUseMiddleJiao(), "重置内观误撤其他卷");
        var reopened = InventoryUiClient.runtime().open("meridian_ui:body", null);
        checkState(InspectionWindowProbe.content(reopened.key()) instanceof LockedNotice, "重置后仍可打开体表");
        finish(client, null);
    }

    private static CompletableFuture<Void> serverCommands(Minecraft client, String... commands) {
        // 所有权威修改都提交到整合服务器主线程，不复用客户端实体。
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        return CompletableFuture.runAsync(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(OP_PERMISSIONS), command);
            }
        }, server);
    }

    private void next(Stage next) {
        // 记录阶段起点，为渲染和网络响应留出真实 tick。
        stage = next;
        stageTick = ticks;
    }

    private static void capture(Minecraft client, String name) {
        // 保存帧缓冲原图供人工复核，不用 OCR 推断授权状态。
        Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, message -> { });
    }

    private void finish(Minecraft client, String failure) {
        // 成败都结束隔离客户端，报告由 Gradle 验证。
        stage = Stage.DONE;
        try {
            Files.writeString(REPORT, "success=" + (failure == null) + "\nfailure=" + failure + "\n");
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        client.stop();
    }
}
