package dev.kizuna.meridian.ui.client;

import static com.google.common.base.Preconditions.checkState;

import dev.kizuna.inventoryui.client.BackpackWindows;
import dev.kizuna.inventoryui.client.ClientRuntime;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.client.WindowLayer;
import dev.kizuna.inventoryui.client.mixin.ContainerScreenAccess;
import dev.kizuna.inventoryui.client.status.StatusLayout.Area;
import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.window.UiWindowManager.WindowState;
import dev.kizuna.inventoryui.workspace.IconStyle;
import dev.kizuna.inventoryui.workspace.UiVersion;
import dev.kizuna.meridian.progression.client.ClientProgression;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;

/**
 * 窗口挂进 E 背包的验收：两版界面、854×480 和 1280×720 两种窗口尺寸各走一遍；最后用最小的界面尺寸看新版入口列一格不少。
 * 按 E、开几个窗口叠在背包上、拿着物品从窗口上经过再放回格子、Esc 的先后、切换版本（新版窗口位置切回来还在）、
 * 新版按 I 打开背包并摆出开着的窗口、创造模式按 E 并点页签。鼠标和键盘都从 GLFW 回调进，和真人输入走同一条路。
 */
final class BackpackJourney {
    private static final String PREFIX = "meridian_ui:";
    private static final String SURFACE = PREFIX + "body";
    private static final String BREATH = PREFIX + "cultivation";
    private static final String MUSCLES = PREFIX + "muscles";
    /** 框架自带的「外观」格。 */
    private static final String APPEARANCE = "kiui:appearance";
    /** 新版入口列从上往下的格子，和各模块登记的排位一致；「外观」排在储备和设置之间。 */
    private static final List<String> RAIL = List.of(SURFACE, MUSCLES, PREFIX + "organs", BREATH,
            PREFIX + "practice", PREFIX + "meridians", PREFIX + "combat", "meridian_human_ui:reserves",
            APPEARANCE, PREFIX + "settings");
    private static final String INK_ROW = "icons:" + IconStyle.INK.id();
    private static final String LINE_ROW = "icons:" + IconStyle.GLASS_LINE.id();
    /** 实拍世界会刷史莱姆，玩家被打死会弹出死亡界面：和平难度清掉敌对生物，再给满级抗性。 */
    private static final List<String> PREPARE = List.of("meridian progression unlock", "meridian qi fill",
            "gamemode survival @s", "weather clear", "time set noon", "difficulty peaceful",
            "effect give @s minecraft:resistance infinite 255 true", "kill @e[type=!minecraft:player]", "clear @s");
    private static final List<String> SURVIVAL = List.of("gamemode survival @s");
    private static final List<String> CREATIVE = List.of("gamemode creative @s");
    private static final List<Size> SIZES = List.of(new Size(854, 480), new Size(1280, 720));
    /** 原版给界面留的最小尺寸是 320×240 个 GUI 像素，缩放 2 时就是这么大的窗口。 */
    private static final Size SMALLEST = new Size(640, 480);
    private static final List<UiVersion> VERSIONS = List.of(UiVersion.MODERN, UiVersion.CLASSIC);
    private static final int GUI_SCALE = 2;
    private static final int TIMEOUT = 24_000;
    private static final int SPAWN_SETTLE = 140;
    private static final int SETTLE = 20;
    private static final int CAPTURE_SETTLE = 30;
    /** 切换按钮：左边距、边长，GUI 像素；底下让出旧版底栏的高度。入口格的位置从框架查，不在这里写。 */
    private static final int SWITCH_LEFT = 4;
    private static final int SWITCH_SIZE = 20;
    private static final int SWITCH_BOTTOM_CLEARANCE = 30;
    /** 旧版顶栏「功能」按钮里的一点。 */
    private static final int CLASSIC_FEATURES_X = 20;
    private static final int CLASSIC_FEATURES_Y = 12;
    /** 物品格边长的一半：格子坐标是左上角，点中心。 */
    private static final int SLOT_HALF = 8;
    private static final int HOTBAR_SLOTS = 9;
    /** 旧版窗口的最小尺寸、旧版顶栏高度和窗口底边离快捷栏的空隙，GUI 像素。 */
    private static final int CLASSIC_MIN_WIDTH = 280;
    private static final int CLASSIC_MIN_HEIGHT = 180;
    private static final int TOOLBAR_FLOOR = 28;
    private static final int HOTBAR_GAP = 2;
    private static final int APPLES = 16;
    /** 抓标题栏时离窗口左上角的距离，避开右边的按钮。 */
    private static final int TITLE_GRAB_X = 24;
    private static final int TITLE_GRAB_Y = 5;
    private static final int TITLE_DRAG_X = 36;
    private static final int TITLE_DRAG_Y = 18;
    private static final int DRAG_STEPS = 4;
    /** 创造页顶上一排页签：每格 27 宽、32 高，贴在面板上沿外面；点格子中心。 */
    private static final int CREATIVE_TAB_PITCH = 27;
    private static final int CREATIVE_TAB_HALF_WIDTH = 13;
    private static final int CREATIVE_TAB_Y = -16;
    private static final double PICKUP_RADIUS = 8;
    /** 结果文件，相对运行目录；Gradle 的 runBackpackTest 按它判成败。 */
    private static final String REPORT = "../backpack-results.txt";
    /** 截图时指针停在屏幕上沿正中，背包和窗口都不在那里。 */
    private static final int PARK_Y = 1;

    private static final List<String> LANGUAGES = List.of("zh_cn", "en_us");
    /** 旧版顶栏三个菜单按钮：翻译键末段和最小宽度，GUI 像素；按钮间隔和文字左右留白也是。 */
    private static final List<ClassicMenu> CLASSIC_MENUS = List.of(new ClassicMenu("features", 44),
            new ClassicMenu("hud", 62), new ClassicMenu("appearance", 44));
    private static final String MENU_KEYS = "kizuna_inventory_ui.workspace.";
    private static final int CLASSIC_MENU_GAP = 4;
    private static final int CLASSIC_MENU_INSET = 6;

    private record ClassicMenu(String name, int width) {}

    private record Size(int width, int height) {}

    private interface Step {
        /** 做完返回 true；返回 false 下一刻再来。 */
        boolean run(Minecraft c);
    }

    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private ClientRuntime runtime;
    private CompletableFuture<Void> commands;
    private int ticks;
    private int since;
    private boolean finished;
    private Size size = SIZES.getFirst();
    private WindowState grabbed;
    private Area grabbedAt;
    private Rect grabbedFrom;
    private String movedFeature;
    private Rect movedBounds;
    private int from;
    private int to;

    void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        steps.add(this::join);
    }

    private void tick(Minecraft c) {
        // 每步做完先等几刻：GLFW 回调排进主线程队列，下一刻才真正作用到界面上。
        if (finished) {
            return;
        }
        try {
            checkState(++ticks < TIMEOUT, "验收超时，还剩 %s 步", steps.size());
            if (ticks - since < SETTLE || c.gui.overlay() != null || (commands != null && !commands.isDone())) {
                return;
            }
            // 先取下这一步再跑：它可能往队首插一个紧跟着的核对步骤。
            var step = steps.pollFirst();
            if (step == null) {
                finish(c, null);
                return;
            }
            if (step.run(c)) {
                since = ticks;
            } else {
                steps.addFirst(step);
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            finish(c, failure.toString());
        }
    }

    private boolean join(Minecraft c) {
        if (c.player == null || c.player.tickCount < SPAWN_SETTLE || !ClientProgression.synchronizedWithServer()) {
            return false;
        }
        runtime = InventoryUiClient.runtime();
        c.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        c.options.particles().set(ParticleStatus.MINIMAL);
        c.options.guiScale().set(GUI_SCALE);
        run(c, PREPARE);
        for (var each : SIZES) {
            steps.add(next -> resize(next, each));
            for (var version : VERSIONS) {
                plan(version);
            }
        }
        steps.add(next -> resize(next, SMALLEST));
        planSmallest();
        steps.add(next -> resize(next, SIZES.getLast()));
        for (String language : LANGUAGES) {
            planClassicMenus(language);
        }
        return true;
    }

    private void planClassicMenus(String language) {
        // 旧版顶栏三个菜单和窗口标题各拍一张：中文和以前逐像素一致，英文不剩中文标题。
        steps.add(c -> useLanguage(c, language));
        steps.add(c -> useVersion(c, UiVersion.CLASSIC));
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, InventoryScreen.class));
        for (int menu = 0; menu < CLASSIC_MENUS.size(); menu++) {
            int index = menu;
            steps.add(c -> click(c, classicMenuX(c, index), CLASSIC_FEATURES_Y));
            shot(UiVersion.CLASSIC, "menu-" + CLASSIC_MENUS.get(menu).name() + "-" + language);
            steps.add(c -> click(c, classicMenuX(c, index), CLASSIC_FEATURES_Y));
        }
        for (String feature : List.of(SURFACE, BREATH, PREFIX + "practice", "meridian_human_ui:reserves")) {
            steps.add(c -> {
                runtime.open(feature, null);
                return true;
            });
            shot(UiVersion.CLASSIC, "title-" + feature.substring(feature.indexOf(':') + 1) + "-" + language);
            steps.add(this::escapeAllWindows);
        }
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_ESCAPE));
        steps.add(c -> expectScreen(c, null));
    }

    private boolean useLanguage(Minecraft c, String language) {
        // 重载资源时有遮罩，tick 会等它收掉再走下一步。
        if (!c.options.languageCode.equals(language)) {
            c.options.languageCode = language;
            c.getLanguageManager().setSelected(language);
            c.reloadResourcePacks();
        }
        return true;
    }

    private static double classicMenuX(Minecraft c, int index) {
        // 按钮宽度至少是中文版式的宽度，译文更长时跟着加宽；返回第 index 个按钮的中点。
        double x = CLASSIC_MENU_GAP;
        for (var menu : CLASSIC_MENUS.subList(0, index)) {
            x += classicMenuWidth(c, menu) + CLASSIC_MENU_GAP;
        }
        return x + classicMenuWidth(c, CLASSIC_MENUS.get(index)) / 2.0;
    }

    private static int classicMenuWidth(Minecraft c, ClassicMenu menu) {
        String key = MENU_KEYS + menu.name();
        if (!Language.getInstance().has(key)) {
            return menu.width();
        }
        return Math.max(menu.width(), c.font.width(I18n.get(key)) + CLASSIC_MENU_INSET * 2);
    }

    private void planSmallest() {
        // 窗口再小，入口列也要一格不少；开一个窗口，它从入口列右边开始，不压住格子。
        steps.add(c -> useVersion(c, UiVersion.MODERN));
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, InventoryScreen.class));
        shot(UiVersion.MODERN, "1-e");
        steps.add(this::expectWholeRail);
        steps.add(c -> openOne(c, UiVersion.MODERN));
        shot(UiVersion.MODERN, "2-window");
        steps.add(this::expectRailUncovered);
        steps.add(this::escapeAllWindows);
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_ESCAPE));
        steps.add(c -> expectScreen(c, null));
    }

    private boolean expectWholeRail(Minecraft c) {
        for (String key : RAIL) {
            checkState(BackpackWindows.entryBounds(c.gui.screen(), key).isPresent(), "入口列没画出 %s", key);
        }
        return true;
    }

    private boolean expectRailUncovered(Minecraft c) {
        var window = topWindow(c);
        for (String key : RAIL) {
            var cell = BackpackWindows.entryBounds(c.gui.screen(), key).orElseThrow();
            checkState(cell.x() + cell.width() <= window.left(), "窗口压住了入口格 %s", key);
        }
        return true;
    }

    private void plan(UiVersion version) {
        // 每一版：按 E、开窗、拿物品经过窗口、Esc、切换、（新版）按 I、创造模式。
        steps.add(c -> useVersion(c, version));
        steps.add(c -> command(c, SURVIVAL));
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, InventoryScreen.class));
        shot(version, "1-e");
        steps.add(c -> hover(c, switchX(), switchY(c)));
        steps.add(c -> grab(c, version, "1-switch-hover"));
        if (version == UiVersion.MODERN) {
            steps.add(c -> hover(c, cellX(c, BREATH), cellY(c, BREATH)));
            steps.add(c -> grab(c, version, "1-rail-hover"));
            planAppearance();
        }
        steps.add(c -> openWindows(c, version));
        shot(version, "2-windows");
        steps.add(this::clearHotbar);
        steps.add(this::stageApples);
        steps.add(this::pickUpApples);
        steps.add(this::carryOverWindow);
        steps.add(c -> grab(c, version, "3-carry-over-window"));
        steps.add(this::clickWhileCarrying);
        steps.add(this::placeApples);
        steps.add(this::checkApplesMoved);
        if (version == UiVersion.MODERN) {
            planModernExtras();
        }
        planEscape(version);
        planSwitch(version);
        planCreative(version);
    }

    private void planAppearance() {
        // 点「外观」弹出菜单；选水墨图标，入口列换图；再点开选回琉璃细线。
        steps.add(c -> click(c, cellX(c, APPEARANCE), cellY(c, APPEARANCE)));
        steps.add(this::expectAppearanceMenu);
        steps.add(c -> grab(c, UiVersion.MODERN, "1-appearance-menu"));
        steps.add(c -> pickMenuRow(c, INK_ROW));
        steps.add(c -> expectIcons(IconStyle.INK));
        shot(UiVersion.MODERN, "1-icons-ink");
        steps.add(c -> click(c, cellX(c, APPEARANCE), cellY(c, APPEARANCE)));
        steps.add(this::expectAppearanceMenu);
        steps.add(c -> pickMenuRow(c, LINE_ROW));
        steps.add(c -> expectIcons(IconStyle.GLASS_LINE));
    }

    private boolean expectAppearanceMenu(Minecraft c) {
        checkState(runtime.contextMenu().isOpen(), "点外观没有弹出菜单");
        return true;
    }

    private boolean pickMenuRow(Minecraft c, String id) {
        var window = c.getWindow();
        var row = runtime.contextMenu().row(id, window.getGuiScaledWidth(), window.getGuiScaledHeight())
                .orElseThrow(() -> new IllegalStateException("外观菜单里没有这一项：" + id));
        click(c, row.left() + row.width() / 2.0, row.top() + row.height() / 2.0);
        return true;
    }

    private boolean expectIcons(IconStyle style) {
        checkState(runtime.iconStyle() == style, "外观菜单没把图标换成 %s", style);
        return true;
    }

    private void planModernExtras() {
        // 拖标题栏挪窗口（切换回来要还在这）；按 E 关背包、按 I 重开，开着的窗口照旧摆出来。
        steps.add(this::grabTitle);
        for (int i = 1; i <= DRAG_STEPS; i++) {
            int step = i;
            steps.add(c -> dragTitle(c, step));
        }
        steps.add(this::releaseTitle);
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, null));
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_I));
        steps.add(c -> expectScreen(c, InventoryScreen.class));
        steps.add(this::expectWindowsBack);
        shot(UiVersion.MODERN, "4-i-key");
    }

    private void planEscape(UiVersion version) {
        // 旧版先打开顶栏菜单：第一下 Esc 只收菜单。之后每下关一个窗口，窗口关完才关背包。
        if (version == UiVersion.CLASSIC) {
            steps.add(c -> click(c, CLASSIC_FEATURES_X, CLASSIC_FEATURES_Y));
            steps.add(c -> grab(c, version, "4-menu"));
            steps.add(c -> escapeKeeps(c, expandedCount()));
        }
        steps.add(c -> escapeKeeps(c, expandedCount() - 1));
        shot(version, "5-escape-one");
        steps.add(this::escapeAllWindows);
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_ESCAPE));
        steps.add(c -> expectScreen(c, null));
    }

    private void planSwitch(UiVersion version) {
        // 在背包里点切换按钮：同一块背包换成另一版；再点回来。新版那一遍顺带核对挪过的窗口位置。
        UiVersion other = UiVersion.CLASSIC;
        if (version == UiVersion.CLASSIC) {
            other = UiVersion.MODERN;
        }
        UiVersion target = other;
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, InventoryScreen.class));
        steps.add(this::clickSwitch);
        steps.add(c -> expectVersion(c, target));
        steps.add(c -> openOne(c, target));
        shot(version, "6-switched");
        steps.add(this::clickSwitch);
        steps.add(c -> expectVersion(c, version));
        if (version == UiVersion.MODERN) {
            steps.add(this::reopenMoved);
            steps.add(this::expectMovedWindow);
        } else {
            steps.add(c -> openOne(c, version));
        }
        shot(version, "7-switched-back");
        steps.add(this::escapeAllWindows);
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_ESCAPE));
        steps.add(c -> expectScreen(c, null));
    }

    private void planCreative(UiVersion version) {
        steps.add(c -> command(c, CREATIVE));
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_E));
        steps.add(c -> expectScreen(c, CreativeModeInventoryScreen.class));
        shot(version, "8-creative");
        // 先点页签再开窗：旧版窗口大，开着会盖住页签。
        steps.add(this::clickCreativeTab);
        steps.add(c -> openOne(c, version));
        shot(version, "9-creative-window");
        steps.add(this::escapeAllWindows);
        steps.add(c -> pressKey(c, GLFW.GLFW_KEY_ESCAPE));
        steps.add(c -> expectScreen(c, null));
        steps.add(c -> command(c, SURVIVAL));
    }

    private boolean resize(Minecraft c, Size next) {
        size = next;
        GLFW.glfwSetWindowSize(c.getWindow().handle(), next.width(), next.height());
        c.resizeGui();
        return true;
    }

    private boolean useVersion(Minecraft c, UiVersion version) {
        c.gui.setScreen(null);
        runtime.uiVersion(version);
        return runtime.uiVersion() == version;
    }

    private boolean command(Minecraft c, List<String> lines) {
        run(c, lines);
        return true;
    }

    private boolean openWindows(Minecraft c, UiVersion version) {
        // 新版点入口列的格子开三个窗口；旧版没有入口列，从正式入口开两个（旧版窗口大，两个就叠满）。
        if (version == UiVersion.MODERN) {
            expectWholeRail(c);
            for (String feature : List.of(SURFACE, BREATH, MUSCLES)) {
                click(c, cellX(c, feature), cellY(c, feature));
            }
            steps.addFirst(next -> expectExpanded(next, List.of(SURFACE, BREATH, MUSCLES)));
            return true;
        }
        runtime.open(SURFACE, null);
        runtime.open(BREATH, null);
        steps.addFirst(next -> expectExpanded(next, List.of(SURFACE, BREATH)));
        return true;
    }

    private boolean openOne(Minecraft c, UiVersion version) {
        if (version == UiVersion.MODERN) {
            click(c, cellX(c, SURFACE), cellY(c, SURFACE));
        } else {
            runtime.open(SURFACE, null);
        }
        steps.addFirst(next -> expectExpanded(next, List.of(SURFACE)));
        return true;
    }

    private boolean expectExpanded(Minecraft c, List<String> features) {
        // 入口点击排在主线程队列里，窗口下一刻才开。
        for (String feature : features) {
            String type = runtime.catalog().features().get(feature).windowType();
            boolean open = runtime.workspace().windowBar().stream()
                    .anyMatch(state -> state.key().windowType().equals(type) && !state.minimized());
            checkState(open, "窗口没开：%s", feature);
        }
        return true;
    }

    private boolean clearHotbar(Minecraft c) {
        // 窗口可以盖住快捷栏；拖物品那一段要用到没被盖住的格子，把压着快捷栏的窗口往上挪（旧版先缩到最小尺寸）。
        var windows = runtime.workspace().windows();
        int hotbarTop = (int) slotY(c, hotbar(c, 0)) - SLOT_HALF;
        for (var state : List.copyOf(runtime.workspace().windowBar())) {
            if (state.minimized()) {
                continue;
            }
            if (runtime.uiVersion() == UiVersion.CLASSIC) {
                windows.resize(state.key(), Integer.toString(CLASSIC_MIN_WIDTH), Integer.toString(CLASSIC_MIN_HEIGHT));
            }
            var bounds = state.bounds();
            int lifted = Math.max(TOOLBAR_FLOOR, hotbarTop - HOTBAR_GAP - bounds.height());
            if (bounds.y() + bounds.height() > hotbarTop - HOTBAR_GAP) {
                windows.beginDrag(state.key(), bounds.x(), bounds.y());
                windows.dragTo(bounds.x(), lifted);
                windows.endDrag();
            }
        }
        return true;
    }

    private boolean stageApples(Minecraft c) {
        // 取快捷栏里头两个没被窗口盖住的格子：前一个放苹果，后一个空着等放。
        var free = new ArrayList<Integer>();
        for (int index = 0; index < HOTBAR_SLOTS; index++) {
            var slot = hotbar(c, index);
            if (!BackpackWindows.blocksPointer(c.gui.screen(), slotX(c, slot), slotY(c, slot))) {
                free.add(index);
            }
        }
        checkState(free.size() >= 2, "快捷栏几乎全被窗口盖住：%s", free);
        from = free.get(0);
        to = free.get(1);
        run(c, List.of("clear @s", "item replace entity @s hotbar." + from + " with minecraft:apple " + APPLES));
        return true;
    }

    private boolean pickUpApples(Minecraft c) {
        // 左键点放苹果的格子，整组拿到指针上。
        var slot = hotbar(c, from);
        checkState(slot.getItem().is(Items.APPLE), "快捷栏第 %s 格不是苹果", from);
        click(c, slotX(c, slot), slotY(c, slot));
        steps.addFirst(next -> {
            checkState(menu(next).getCarried().getCount() == APPLES, "没把苹果拿起来");
            return true;
        });
        return true;
    }

    private boolean carryOverWindow(Minecraft c) {
        var top = topWindow(c);
        move(c, top.left() + top.width() / 2.0, top.top() + top.height() / 2.0);
        return true;
    }

    private boolean clickWhileCarrying(Minecraft c) {
        // 点在最上面窗口的标题栏上（不碰正文里的按钮）：窗口接住了，苹果还在指针上，没被当成点到界面外丢出去。
        var top = topWindow(c);
        click(c, top.left() + TITLE_GRAB_X, top.top() + TITLE_GRAB_Y);
        steps.addFirst(next -> {
            checkState(menu(next).getCarried().getCount() == APPLES, "点在窗口上时苹果离开了指针");
            checkState(droppedNearby(next) == 0, "点在窗口上时苹果被丢到了地上");
            return true;
        });
        return true;
    }

    private boolean placeApples(Minecraft c) {
        var slot = hotbar(c, to);
        click(c, slotX(c, slot), slotY(c, slot));
        return true;
    }

    private boolean checkApplesMoved(Minecraft c) {
        // 放进另一格：原格空了，地上没有掉落物。
        checkState(menu(c).getCarried().isEmpty(), "苹果还在指针上");
        checkState(hotbar(c, to).getItem().getCount() == APPLES, "第 %s 格没收到苹果", to);
        checkState(hotbar(c, from).getItem().isEmpty(), "第 %s 格还有苹果", from);
        checkState(droppedNearby(c) == 0, "地上有掉落的苹果");
        return true;
    }

    private boolean grabTitle(Minecraft c) {
        // 抓最上面那个窗口的标题栏左段，避开右边的收小、锁和关闭按钮。
        grabbedAt = topWindow(c);
        grabbed = topState();
        grabbedFrom = grabbed.bounds();
        move(c, grabbedAt.left() + TITLE_GRAB_X, grabbedAt.top() + TITLE_GRAB_Y);
        press(c, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        return true;
    }

    private boolean dragTitle(Minecraft c, int step) {
        double x = grabbedAt.left() + TITLE_GRAB_X + TITLE_DRAG_X * step / (double) DRAG_STEPS;
        double y = grabbedAt.top() + TITLE_GRAB_Y + TITLE_DRAG_Y * step / (double) DRAG_STEPS;
        move(c, x, y);
        return true;
    }

    private boolean releaseTitle(Minecraft c) {
        release(c, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        steps.addFirst(next -> {
            var moved = grabbed.bounds();
            // 靠边时位置会被夹在可用区里，只要求确实挪动了。
            checkState(!moved.equals(grabbedFrom), "标题栏拖动没有挪动窗口：%s", moved);
            movedFeature = RAIL.stream()
                    .filter(feature -> windowType(feature).equals(grabbed.key().windowType()))
                    .findFirst().orElseThrow();
            movedBounds = moved;
            return true;
        });
        return true;
    }

    private boolean expectWindowsBack(Minecraft c) {
        checkState(expandedCount() == List.of(SURFACE, BREATH, MUSCLES).size(), "按 I 重开后窗口没摆出来");
        return true;
    }

    private boolean reopenMoved(Minecraft c) {
        click(c, cellX(c, movedFeature), cellY(c, movedFeature));
        return true;
    }

    private boolean expectMovedWindow(Minecraft c) {
        // 切到旧版再切回来，新版挪过的窗口还在挪过的位置。
        var state = runtime.workspace().windowBar().stream()
                .filter(each -> each.key().windowType().equals(windowType(movedFeature)))
                .findFirst().orElseThrow();
        checkState(state.bounds().equals(movedBounds), "切换后新版窗口位置变了：%s → %s", movedBounds, state.bounds());
        return true;
    }

    private boolean escapeKeeps(Minecraft c, int expanded) {
        pressKey(c, GLFW.GLFW_KEY_ESCAPE);
        steps.addFirst(next -> {
            checkState(next.gui.screen() instanceof AbstractContainerScreen<?>, "Esc 关掉了背包");
            checkState(expandedCount() == expanded, "Esc 之后展开的窗口应剩 %s 个，实际 %s 个", expanded,
                    expandedCount());
            return true;
        });
        return true;
    }

    private boolean escapeAllWindows(Minecraft c) {
        // 每下 Esc 关一个展开窗；窗口没关完，背包一直开着。关完一个回来再看还有没有。
        if (expandedCount() == 0) {
            return true;
        }
        steps.addFirst(this::escapeAllWindows);
        return escapeKeeps(c, expandedCount() - 1);
    }

    private boolean clickSwitch(Minecraft c) {
        click(c, switchX(), switchY(c));
        return true;
    }

    private boolean expectVersion(Minecraft c, UiVersion version) {
        checkState(runtime.uiVersion() == version, "切换按钮没把界面换成 %s", version);
        checkState(c.gui.screen() instanceof InventoryScreen, "切换后不在背包里");
        return true;
    }

    private boolean clickCreativeTab(Minecraft c) {
        // 创造页签照常能点：点顶上一排第二个页签，它已经选中（上一遍点过）就点第三个；选中的页签要换掉。
        var before = selectedTab();
        int column = 1;
        if (before.row() == CreativeModeTab.Row.TOP && before.column() == column) {
            column = 2;
        }
        var panel = (ContainerScreenAccess) c.gui.screen();
        double x = panel.inventoryUi$leftPos() + column * CREATIVE_TAB_PITCH + CREATIVE_TAB_HALF_WIDTH;
        double y = panel.inventoryUi$topPos() + CREATIVE_TAB_Y;
        checkState(!BackpackWindows.blocksPointer(c.gui.screen(), x, y), "创造页签被窗口层盖住");
        click(c, x, y);
        steps.addFirst(next -> {
            checkState(selectedTab() != before, "点创造页签没有换页");
            return true;
        });
        return true;
    }

    private boolean expectScreen(Minecraft c, Class<? extends Screen> type) {
        if (type == null) {
            checkState(c.gui.screen() == null, "界面没关：%s", c.gui.screen());
            return true;
        }
        checkState(type.isInstance(c.gui.screen()), "应打开 %s，实际 %s", type.getSimpleName(), c.gui.screen());
        return true;
    }

    /** 把指针挪到不压任何东西的地方再截图，悬停提示和高亮不进图。 */
    private void shot(UiVersion version, String name) {
        steps.add(c -> hover(c, c.getWindow().getGuiScaledWidth() / 2.0, PARK_Y));
        steps.add(c -> grab(c, version, name));
    }

    private boolean hover(Minecraft c, double guiX, double guiY) {
        move(c, guiX, guiY);
        return true;
    }

    private boolean grab(Minecraft c, UiVersion version, String name) {
        // 截图前多等几帧，软件渲染下窗口动画和小窗的只读数据都到位。
        if (ticks - since < CAPTURE_SETTLE) {
            return false;
        }
        String file = "e4-" + size.width() + "-" + version.name().toLowerCase(Locale.ROOT) + "-" + name + ".png";
        Screenshot.grab(c.gameDirectory, file, c.gameRenderer.mainRenderTarget(), 1, message -> { });
        return true;
    }

    private int expandedCount() {
        return (int) runtime.workspace().windowBar().stream().filter(state -> !state.minimized()).count();
    }

    private WindowState topState() {
        var bar = runtime.workspace().windowBar();
        return bar.getLast();
    }

    private Area topWindow(Minecraft c) {
        // 窗口层给出的屏幕矩形按画的先后排，最后一个是最上面的窗口。
        WindowLayer layer = runtime.layer(c.gui.screen()).orElseThrow();
        return layer.blockedAreas().getLast();
    }

    private String windowType(String feature) {
        return runtime.catalog().features().get(feature).windowType();
    }

    private static net.minecraft.world.inventory.AbstractContainerMenu menu(Minecraft c) {
        return ((AbstractContainerScreen<?>) c.gui.screen()).getMenu();
    }

    private static Slot hotbar(Minecraft c, int index) {
        return menu(c).slots.stream()
                .filter(slot -> slot.container == c.player.getInventory() && slot.getContainerSlot() == index)
                .findFirst().orElseThrow();
    }

    private static double slotX(Minecraft c, Slot slot) {
        return ((ContainerScreenAccess) c.gui.screen()).inventoryUi$leftPos() + slot.x + SLOT_HALF;
    }

    private static double slotY(Minecraft c, Slot slot) {
        return ((ContainerScreenAccess) c.gui.screen()).inventoryUi$topPos() + slot.y + SLOT_HALF;
    }

    private static int droppedNearby(Minecraft c) {
        var around = c.player.getBoundingBox().inflate(PICKUP_RADIUS);
        return c.level.getEntitiesOfClass(ItemEntity.class, around).size();
    }

    private static Rect cell(Minecraft c, String key) {
        return BackpackWindows.entryBounds(c.gui.screen(), key)
                .orElseThrow(() -> new IllegalStateException("入口列里找不到 " + key));
    }

    private static double cellX(Minecraft c, String key) {
        var bounds = cell(c, key);
        return bounds.x() + bounds.width() / 2.0;
    }

    private static double cellY(Minecraft c, String key) {
        var bounds = cell(c, key);
        return bounds.y() + bounds.height() / 2.0;
    }

    private static double switchX() {
        return SWITCH_LEFT + SWITCH_SIZE / 2.0;
    }

    private static double switchY(Minecraft c) {
        return c.getWindow().getGuiScaledHeight() - SWITCH_BOTTOM_CLEARANCE - SWITCH_SIZE / 2.0;
    }

    private static CreativeModeTab selectedTab() {
        try {
            Field field = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
            field.setAccessible(true);
            return (CreativeModeTab) field.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private boolean pressKey(Minecraft c, int key) {
        // 按下再松开，和键盘一样走 KeyboardHandler，Fabric 的屏幕按键事件照常先发。
        long handle = c.getWindow().handle();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(handle, null);
        GLFW.glfwSetKeyCallback(handle, callback);
        callback.invoke(handle, key, 0, GLFW.GLFW_PRESS, 0);
        callback.invoke(handle, key, 0, GLFW.GLFW_RELEASE, 0);
        return true;
    }

    private static boolean click(Minecraft c, double guiX, double guiY) {
        move(c, guiX, guiY);
        press(c, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        release(c, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        return true;
    }

    private static void move(Minecraft c, double guiX, double guiY) {
        long handle = c.getWindow().handle();
        double scale = c.getWindow().getGuiScale();
        GLFWCursorPosCallback callback = GLFW.glfwSetCursorPosCallback(handle, null);
        GLFW.glfwSetCursorPosCallback(handle, callback);
        callback.invoke(handle, guiX * scale, guiY * scale);
    }

    private static void press(Minecraft c, int button) {
        mouseButton(c, button, GLFW.GLFW_PRESS);
    }

    private static void release(Minecraft c, int button) {
        mouseButton(c, button, GLFW.GLFW_RELEASE);
    }

    private static void mouseButton(Minecraft c, int button, int action) {
        long handle = c.getWindow().handle();
        GLFWMouseButtonCallback callback = GLFW.glfwSetMouseButtonCallback(handle, null);
        GLFW.glfwSetMouseButtonCallback(handle, callback);
        callback.invoke(handle, button, action, 0);
    }

    private void run(Minecraft c, List<String> lines) {
        // 命令在服务端线程执行，不往聊天栏回显，截图里没有命令反馈。
        var server = c.getSingleplayerServer();
        var id = c.player.getUUID();
        commands = CompletableFuture.runAsync(() -> {
            var source = server.getPlayerList().getPlayer(id).createCommandSourceStack()
                    .withPermission(LevelBasedPermissionSet.OWNER)
                    .withSuppressedOutput();
            for (String command : lines) {
                server.getCommands().performPrefixedCommand(source, command);
            }
        }, server);
    }

    private void finish(Minecraft c, String failure) {
        finished = true;
        try {
            Files.writeString(Path.of(REPORT),
                    "success=" + (failure == null) + "\nfailure=" + failure + "\n");
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
        c.stop();
    }
}
