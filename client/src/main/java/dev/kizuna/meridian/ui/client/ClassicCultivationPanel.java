package dev.kizuna.meridian.ui.client;

import dev.kizuna.meridian.protocol.pb.BreathingMessages.*;
import dev.kizuna.inventoryui.client.component.ResponsiveLayout;
import dev.kizuna.inventoryui.client.WindowInputHandler;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringView;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.parsing.UIModelLoader;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.client.input.KeyEvent;

/**
 * 旧版界面的吐纳窗口正文：整幅场景，控件叠在场景里。可重复进入；身体预览继续保持只读。
 * 放示范时场景让出底下一条，「自动吐纳」和主按钮并排摆在那一条里，读数先让开。
 */
public final class ClassicCultivationPanel implements CultivationPanel {
    private static final int NOTE_PADDING = 6;
    private static final int NOTE_TOP = 4;
    private static final int NOTE_LINES = 2;
    private static final int NOTE_LINE_HEIGHT = 11;
    private static final int NOTE_WIDTH = 420;
    private static final int NOTE_MIN_WIDTH = 120;
    private static final int NOTE_HEIGHT = 28;
    private static final int NOTE_MARGIN = 40;
    private static final int NOTE_BOTTOM = 94;
    private static final int COMPACT_NOTE_BOTTOM = 122;
    private static final int AUTOMATIC_WIDTH = 100;
    private static final int AUTOMATIC_HEIGHT = 27;
    private static final int AUTOMATIC_BOTTOM = 68;
    private static final int COMPACT_AUTOMATIC_BOTTOM = 60;
    /** 放示范时场景底下让出来摆按钮的那一条有多高。 */
    private static final int DEMO_FOOT = 34;
    private static final int DEMO_ACTION_WIDTH = 104;
    private static final int DEMO_ACTION_HEIGHT = 30;
    private static final int DEMO_GAP = 6;
    private static final int CENTER = 50;
    private static final int FULL = 100;
    private final FlowLayout root;
    private final BreathingCanvas canvas;
    private final BreathingMeters meters;
    private final BreathingSession session;
    private final ActionRow action;
    private final LayerToggle automatic;
    private final AutomaticNote automaticNote = new AutomaticNote();
    private int width;
    private int height;

    public ClassicCultivationPanel(BodyScene scene, Consumer<BreathControl> sender) {
        // XML 提供整幅场景；各控件随后叠加在同一场景内部。
        FlowLayout content = UIModelLoader.get(Identifier.fromNamespaceAndPath("meridian_ui", "cultivation"))
                .expandTemplate(FlowLayout.class, "cultivation-panel", Map.of());
        canvas = new BreathingCanvas(scene, sender);
        session = new BreathingSession(canvas, sender);
        content.child(canvas);
        canvas.demoChanged(this::rearrange);
        action = new ActionRow(session::actionLabel, session::canAct, session::act);
        action.id("breathing-start");
        meters = new BreathingMeters(content, action);
        automatic = new LayerToggle("自动吐纳", session::automaticSelected, session::toggleAutomatic);
        automatic.id("breathing-automatic");
        automatic.sizing(Sizing.fixed(AUTOMATIC_WIDTH), Sizing.fixed(AUTOMATIC_HEIGHT));
        automatic.positioning(Positioning.relative(CENTER, FULL));
        content.child(automatic);
        // 勾选后在复选框上方常显代价说明，不能只藏在悬浮提示里；复选框与说明最后加入，按子组件顺序绘制在最上层。
        automaticNote.positioning(Positioning.relative(CENTER, FULL));
        content.child(automaticNote);
        root = new BreathingRoot(content);
    }

    private void rearrange() {
        // 示范开了或者收了：照现在的窗口大小重排一遍。窗口还没排过版时不用管，第一次排版自己会看有没有示范。
        if (width > 0 && height > 0) {
            arrange(width, height);
        }
    }

    private void arrange(int nextWidth, int nextHeight) {
        // 紧凑窗口把说明移到纳入量上方，开关仍紧邻开始按钮。
        width = nextWidth;
        height = nextHeight;
        meters.arrange(width, height);
        if (canvas.demo().isPresent()) {
            arrangeDemo();
            return;
        }
        canvas.verticalSizing(Sizing.fill(FULL));
        boolean compact = width < BreathingMeters.COMPACT_WIDTH;
        automatic.positioning(Positioning.relative(CENTER, FULL));
        automatic.margins(Insets.bottom(compact ? COMPACT_AUTOMATIC_BOTTOM : AUTOMATIC_BOTTOM));
        int noteWidth = Math.max(NOTE_MIN_WIDTH, Math.min(NOTE_WIDTH, width - NOTE_MARGIN));
        automaticNote.horizontalSizing(Sizing.fixed(noteWidth));
        automaticNote.positioning(Positioning.relative(CENTER, FULL));
        automaticNote.margins(Insets.bottom(compact ? COMPACT_NOTE_BOTTOM : NOTE_BOTTOM));
    }

    private void arrangeDemo() {
        // 示范面板自己要摆画面、按键提示、步骤和翻步按钮，平时叠在场景里的控件不能再压在上面。
        // 场景让出底下一条，「自动吐纳」和主按钮并排居中摆在那一条里——首次示范是点主按钮点出来的，
        // 这时它写着「开始引导」，再点一下就开始。读数和代价说明挪到窗口下沿以外，收起示范再排回来；
        // 自动吐纳的代价在勾选框的悬浮提示里还看得到。
        canvas.verticalSizing(Sizing.fixed(Math.max(1, height - DEMO_FOOT)));
        meters.aside(height);
        int rowLeft = Math.max(0, (width - AUTOMATIC_WIDTH - DEMO_GAP - DEMO_ACTION_WIDTH) / 2);
        int footTop = Math.max(0, height - DEMO_FOOT);
        automatic.positioning(Positioning.absolute(rowLeft, footTop + (DEMO_FOOT - AUTOMATIC_HEIGHT) / 2));
        automatic.margins(Insets.none());
        action.sizing(Sizing.fixed(DEMO_ACTION_WIDTH), Sizing.fixed(DEMO_ACTION_HEIGHT));
        action.positioning(Positioning.absolute(rowLeft + AUTOMATIC_WIDTH + DEMO_GAP,
                footTop + (DEMO_FOOT - DEMO_ACTION_HEIGHT) / 2));
        action.margins(Insets.none());
        automaticNote.positioning(Positioning.absolute(0, height));
        automaticNote.margins(Insets.none());
    }

    private final class AutomaticNote extends io.wispforest.owo.ui.base.BaseUIComponent {
        AutomaticNote() {
            // 宽度由窗口布局调整，高度固定容纳两行说明。
            sizing(Sizing.fixed(NOTE_WIDTH), Sizing.fixed(NOTE_HEIGHT));
            id("breathing-automatic-note");
        }

        @Override
        public boolean isInBoundingBox(double x, double y) {
            // 说明条只展示文字，不参与命中；即使未显示或与其他控件相邻，也不能挡住纳入量悬浮和场景输入。
            return false;
        }

        @Override
        public void draw(io.wispforest.owo.ui.core.OwoUIGraphics context, int mouseX, int mouseY,
                         float partialTicks, float delta) {
            // 只在勾选自动或服务端正在自动时显示，未勾选不占用场景。
            if (!session.described() || !session.automaticSelected()) {
                return;
            }
            var font = net.minecraft.client.Minecraft.getInstance().font;
            var lines = font.split(net.minecraft.network.chat.Component.literal(session.automaticDescription()),
                    Math.max(1, width - NOTE_PADDING * 2));
            int color = MeridianTheme.color(dev.kizuna.inventoryui.theme.ThemeTokens.MUTED_TEXT);
            for (int line = 0; line < Math.min(NOTE_LINES, lines.size()); line++) {
                context.text(font, lines.get(line), x + NOTE_PADDING, y + NOTE_TOP + line * NOTE_LINE_HEIGHT,
                        color, false /* shadow */);
            }
        }
    }

    @Override
    public FlowLayout root() {
        // 宿主窗口只持有组件，资源和状态由模块更新。
        return root;
    }

    @Override
    public BreathingCanvas canvas() {
        // 演示验收通过真实组件定位鼠标位置。
        return canvas;
    }

    @Override
    public void update(GatheringView view, boolean pending, String error) {
        // 两个窗口共享同一权威快照，当前组件仅保存展示引用。
        session.update(view, pending);
        if (view != null) {
            // 悬浮提示与常显说明使用同一份权威停止线和效率。
            if (view.hasBreathing()) {
                automatic.tooltip(net.minecraft.network.chat.Component.literal(session.automaticDescription()));
            }
            canvas.update(view);
        }
        meters.update(view, error);
    }

    @Override
    public void tick() {
        canvas.tickInput();
    }

    @Override
    public void close() {
        session.close();
    }

    private final class BreathingRoot extends FlowLayout implements WindowInputHandler {
        BreathingRoot(FlowLayout content) {
            // 根组件接收工作区生命周期，画布仍拥有自己的透视镜头与打坐模型。
            super(Sizing.fill(FULL), Sizing.fill(FULL), Algorithm.VERTICAL);
            child(new ResponsiveLayout(content, ClassicCultivationPanel.this::arrange));
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            // 吐纳使用鼠标，未消费的键交回工作区。
            return false;
        }

        @Override
        public void keyReleased(KeyEvent event) {
            // 没有持续键盘输入需要释放。
        }

        @Override
        public void cancelInput() {
            // 切换窗口或最小化时只释放吸呼方向，自动吐纳继续运行。
            canvas.releaseInput();
        }
    }
}
