package dev.kizuna.meridian.ui.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.kizuna.inventoryui.client.scene.SceneBackdrop;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.meridian.protocol.pb.BreathingMessages.*;
import dev.kizuna.meridian.protocol.pb.GatheringMessages.GatheringView;
import dev.kizuna.meridian.protocol.pb.PresentationMessages.*;
import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.UIComponent.FocusSource;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static dev.kizuna.meridian.protocol.pb.BreathingMessages.BreathAction.*;

/** 独立深度缓冲的三维吐纳场景；逐帧只插值展示，身体资源由宿主结算。 */
public final class BreathingCanvas extends BaseUIComponent {
    private static final int TEXT_PADDING = 12;
    private static final int HINT_BOTTOM = 18;
    private static final int TUTORIAL_WIDTH = 300;
    private static final int TUTORIAL_PADDING = 8;
    private static final int TUTORIAL_TOP = 48;
    private static final int TUTORIAL_LINE_GAP = 3;
    private static final int TIGHT_MARGIN = 3;
    private static final int TIGHT_LINE_GAP = 1;
    private static final double TIGHT_DISTANCE = 2.6;
    private static final int DEMO_MARGIN = 4;
    private static final int DEMO_TOGGLE_PADDING = 3;
    private static final float[] CIRCLE_X = new float[49];
    private static final float[] CIRCLE_Y = new float[49];

    static {
        // 光晕和地面共用固定圆周采样，避免每帧为每个粒子重复计算三角函数。
        for (int index = 0; index <= 48; index++) {
            double angle = index * Math.PI / 24;
            CIRCLE_X[index] = (float) Math.cos(angle);
            CIRCLE_Y[index] = (float) Math.sin(angle);
        }
    }

    private final BodyScene scene;
    private final Consumer<BreathControl> sender;
    private final BreathingCamera camera = new BreathingCamera();
    private final BreathingAudio audio = new BreathingAudio();
    private final Map<Integer, ParticleDisplay> particles = new HashMap<>();
    private final Map<String, Vector3f> centers = new HashMap<>();
    private final Map<String, BodyMesh> meshes = new HashMap<>();
    private BreathingView view = BreathingView.getDefaultInstance();
    private List<BodyVisual> organs = List.of();
    private final MeditationAvatar avatar;
    private final OpeningOverlay openingOverlay;
    private int openingParticles;
    private BodySceneRenderer renderer;
    private BreathAction held = HOLD;
    private Vector3f aim = new Vector3f(.5f, .4f, .75f);
    private long heartbeatNanos;
    private long frameNanos;
    private double shownAir;
    private double ageSeconds;
    private double frameSeconds;
    private boolean tutorial;
    private BreathingDemo demo;
    private Runnable demoToggle = () -> { };
    private Runnable demoChanged = () -> { };
    private Captions captions = Captions.ROOMY;
    private boolean rotating;

    public BreathingCanvas(BodyScene scene, Consumer<BreathControl> sender) {
        // 器官坐标和动画挂点由生物内容提供，UI 把口鼻对齐三维场景入口。
        this.scene = scene;
        openingOverlay = new OpeningOverlay(scene);
        this.sender = sender;
        sizing(Sizing.fill(100), Sizing.fill(100));
        id("breathing-scene");
        for (BodyVisual visual : scene.presentation().getVisualsList()) {
            Vector3f center = new Vector3f();
            for (ModelPoint point : visual.getVerticesList()) {
                center.add(point.getX(), point.getY(), point.getZ());
            }
            centers.put(visual.getId(), center.div(visual.getVerticesCount()));
        }
        BreathingPresentation presentation = scene.presentation().getBreathing();
        avatar = MeditationAvatar.create(presentation.getAnimationId());
    }

    public void update(GatheringView gathering) {
        // 按实际接收间隔估计展示速度；重复快照不重置轨迹，重生不跨旧位置插值。
        BreathingView incoming = gathering.getBreathing();
        openingOverlay.update(gathering.getBody());
        if (!view.getParticlesList().equals(incoming.getParticlesList())) {
            long now = System.nanoTime();
            for (BreathParticle particle : incoming.getParticlesList()) {
                particles.computeIfAbsent(particle.getId(), id -> new ParticleDisplay()).receive(particle, now);
            }
            particles.keySet().removeIf(id -> incoming.getParticlesList().stream().noneMatch(particle -> particle.getId() == id));
        }
        view = incoming;
        organs = scene.presentation().getVisualsList().stream()
                .filter(node -> node.getTargetKind() == BodyTargetKind.ORGAN
                        && view.getOrganIdsList().contains(node.getTargetId()) && BodyScene.exists(gathering.getBody(), node))
                .toList();
        if (!view.getActive()) {
            held = HOLD;
        }
        audio.update(view, view.getAutomatic() ? view.getAction() : held, tutorial || rotating || !Minecraft.getInstance().isWindowActive());
    }

    public void tutorial(boolean visible) {
        // 教学阻断呼吸做功，相机仍可观察模型。教学是一段演在这幅画面上的示范；示范数据读不到时退回三行字。
        tutorial = visible;
        held = HOLD;
        audio.stop();
        closeDemo();
        if (visible) {
            demo = BreathingDemo.open(new DemoStage()).orElse(null);
        }
        demoChanged.run();
    }

    /** 示范开始放或者收起以后要做的事：窗口这时要重排，放示范时把地方让给画面。 */
    void demoChanged(Runnable listener) {
        demoChanged = listener;
    }

    /** 画布右上角「示范」那两个字被点了以后做什么；由管教学开关的一方给。 */
    void demoToggle(Runnable toggle) {
        demoToggle = toggle;
    }

    /** 正在放的吐纳示范；没在教学或者示范数据读不到时为空。 */
    java.util.Optional<BreathingDemo> demo() {
        return java.util.Optional.ofNullable(demo);
    }

    private void closeDemo() {
        if (demo != null) {
            demo.close();
            demo = null;
        }
    }

    /** 示范面板把画面交回来画：照示范这一刻摆出来的呼吸状态画同一具身体。 */
    private final class DemoStage implements SceneBackdrop {
        @Override
        public void paint(GuiGraphicsExtractor graphics, ScreenRectangle area, SceneFrame frame) {
            Shown shown = demo.shown(frame, view, frameSeconds);
            submit(graphics, shown, area);
        }

        @Override
        public void drag(double dx, double dy) {
            camera.orbit(dx, dy);
        }

        @Override
        public void zoom(double notches) {
            camera.zoom(notches);
        }
    }

    /**
     * 画面照着什么画：平时是服务端发来的吐纳视图，示范时是示范摆出来的那一刻。
     *
     * @param action 这会儿显示成吸、呼还是停
     * @param airRatio 肺里的气占肺活量的比例
     * @param displays 各粒子显示在哪，键是粒子编号
     */
    record Shown(BreathingView view, BreathAction action, double airRatio, Map<Integer, ParticleDisplay> displays) { }

    public BreathingView breathingView() {
        // 附属与交互验收只读服务端投影，不暴露可写身体或粒子模拟器。
        return view;
    }

    public void stopInput() {
        // 关窗和失焦立即结束操作，短输入租约另作断线保护。
        held = HOLD;
        audio.stop();
        if (view.getActive()) {
            send(END_BREATHING);
        }
    }

    public void dispose() {
        // 窗口拥有自己的画中画纹理，关闭时释放，反复练习不会积累显存。
        meshes.clear();
        closeDemo();
        audio.close();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }

    private void send(BreathAction action) {
        // 上传三维目标而非屏幕位置，服务端不会误用相机旋转前的投影。
        sender.accept(BreathControl.newBuilder().setAction(action).setAimX(aim.x).setAimY(aim.y).setAimZ(aim.z).build());
        heartbeatNanos = System.nanoTime();
    }

    public void tickInput() {
        // 自动由服务器持续驱动，无需手动心跳；切换桌面焦点不会结束自动练习。
        long now = System.nanoTime();
        audio.update(view, view.getAutomatic() ? view.getAction() : held, tutorial || rotating || !Minecraft.getInstance().isWindowActive());
        if (!view.getActive() || view.getAutomatic() || tutorial || now - heartbeatNanos < 250_000_000L) {
            return;
        }
        if (!Minecraft.getInstance().isWindowActive()) {
            stopInput();
        } else {
            send(held);
        }
    }

    @Override
    public void draw(OwoUIGraphics context, int mouseX, int mouseY, float partialTicks, float delta) {
        // 三维场景提交到画布自己的画中画纹理，文字和教学随后按 GUI 顺序覆盖，界面不共享模型深度。
        long now = System.nanoTime();
        double seconds = frameNanos == 0 ? 0 : Math.min(.1, (now - frameNanos) / 1e9);
        frameNanos = now;
        frameSeconds = seconds;
        ageSeconds += seconds;
        for (ParticleDisplay particle : particles.values()) {
            particle.advance(seconds, now);
        }
        shownAir += (view.getAirLiters() - shownAir) * (1 - Math.exp(-seconds * 14));
        double airRatio = view.getCapacityLiters() > 0 ? shownAir / view.getCapacityLiters() : 0;
        context.fill(x, y, x + width, y + height,
                MeridianTheme.color(dev.kizuna.inventoryui.theme.ThemeTokens.PREVIEW_BACKGROUND));
        if (demo != null) {
            // 示范面板自己分出画面、说明和按钮几块，画面那一块再交回 DemoStage 画。
            demo.pane().extract(context, x + DEMO_MARGIN, y + DEMO_MARGIN, Math.max(1, width - DEMO_MARGIN * 2),
                    Math.max(1, height - DEMO_MARGIN * 2), mouseX, mouseY);
            drawDemoToggle(context, mouseX, mouseY);
            return;
        }
        BreathAction displayedAction = view.getAutomatic() ? view.getAction() : held;
        submit(context, new Shown(view, displayedAction, airRatio, particles), new ScreenRectangle(x, y, width, height));
        context.enableScissor(x, y, x + width, y + height);
        if (captions == Captions.ROOMY) {
            drawText(context);
        }
        if (tutorial) {
            drawTutorial(context);
        } else if (!view.getActive()) {
            drawDemoToggle(context, mouseX, mouseY);
        }
        context.disableScissor();
    }

    private void submit(GuiGraphicsExtractor graphics, Shown shown, ScreenRectangle area) {
        // 三维场景提交到画布自己的画中画纹理；平时铺满画布，示范时只占示范面板里画面那一块。
        if (area.width() <= 0 || area.height() <= 0) {
            return;
        }
        if (renderer == null) {
            renderer = new BodySceneRenderer();
        }
        graphics.guiRenderState.addPicturesInPictureState(BodySceneRenderer.State.of(renderer,
                breathingScene(shown, System.nanoTime()), true /* perspective */, area.left(), area.top(),
                area.right(), area.bottom(), new Matrix3x2f(graphics.pose()), graphics.scissorStack.peek()));
    }

    /** 右上角「示范」那两个字占的地方，界面坐标。 */
    ScreenRectangle demoToggleArea() {
        var font = Minecraft.getInstance().font;
        int labelWidth = font.width(demoToggleLabel()) + DEMO_TOGGLE_PADDING * 2;
        int labelHeight = font.lineHeight + DEMO_TOGGLE_PADDING * 2;
        return new ScreenRectangle(x + width - labelWidth - DEMO_MARGIN, y + DEMO_MARGIN, labelWidth, labelHeight);
    }

    private String demoToggleLabel() {
        return demo != null ? WindowText.get("breath.demo.hide", "收起示范") : WindowText.get("breath.demo.show", "示范");
    }

    private void drawDemoToggle(OwoUIGraphics context, int mouseX, int mouseY) {
        // 右上角两个字：没在吐纳时点一下看示范，示范放着时点一下收起。看过一遍以后也能再看。
        ScreenRectangle area = demoToggleArea();
        boolean hovered = area.containsPoint(mouseX, mouseY);
        MeridianTheme.panel(context, new MeridianTheme.Bounds(area.left(), area.top(), area.width(), area.height()));
        String token = hovered ? dev.kizuna.inventoryui.theme.ThemeTokens.ACCENT
                : dev.kizuna.inventoryui.theme.ThemeTokens.TEXT;
        context.text(Minecraft.getInstance().font, demoToggleLabel(), area.left() + DEMO_TOGGLE_PADDING,
                area.top() + DEMO_TOGGLE_PADDING, MeridianTheme.color(token), false /* shadow */);
    }

    private boolean demoToggleHit(MouseButtonEvent click) {
        // owo 给的是相对画布左上角的位置。
        return click.button() == 0 && (demo != null || (!tutorial && !view.getActive()))
                && demoToggleArea().containsPoint((int) (x + click.x()), (int) (y + click.y()));
    }

    /** 画布里的字怎么摆。 */
    enum Captions {
        /** 大窗口：操作提示写在画布左下，教学框在画布上部。 */
        ROOMY(TEXT_PADDING, TUTORIAL_PADDING, TUTORIAL_LINE_GAP),
        /** 小窗口：操作提示由窗口自己写在画布外，教学框贴着画布底、边距收紧。 */
        TIGHT(TIGHT_MARGIN, TIGHT_MARGIN, TIGHT_LINE_GAP);

        private final int margin;
        private final int padding;
        private final int lineGap;

        Captions(int margin, int padding, int lineGap) {
            this.margin = margin;
            this.padding = padding;
            this.lineGap = lineGap;
        }
    }

    void captions(Captions next) {
        captions = next;
        if (next == Captions.TIGHT) {
            // 小画布里把镜头拉近，人还看得清。
            camera.distance(TIGHT_DISTANCE);
        }
    }

    /** 这会儿的操作提示。 */
    String hint() {
        // 自动和手动吐纳接受的输入不同。
        if (!view.getActive()) {
            return WindowText.get("breath.rotate", "中键旋转 · 滚轮缩放");
        }
        if (view.getAutomatic()) {
            return WindowText.get("breath.automatic_hint", "自动吐纳中 · 中键旋转 · 滚轮缩放");
        }
        return WindowText.get("breath.manual_hint", "左键吸气 · 右键呼气 · 中键旋转 · 滚轮缩放");
    }

    private BodySceneRenderer.Scene breathingScene(Shown shown, long now) {
        // 姿态、相机和器官矩阵在绘制时定下；场景稍后在透视投影下按相机空间提交。
        ModelPoint intake = scene.presentation().getBreathing().getIntakePoint();
        Vector3f mouth = new Vector3f(intake.getX(), intake.getY(), intake.getZ());
        // 自动呼吸的姿态跟随权威吸呼阶段，不能依赖未按下的手动键。
        double airRatio = shown.airRatio();
        BreathAction displayedAction = shown.action();
        avatar.sample(airRatio, displayedAction == EXHALE);
        avatar.attachment(scene.presentation().getBreathing().getIntakeBone()).transformPosition(mouth);
        Matrix4f viewMatrix = camera.view();
        Matrix4f bodyMatrix = new Matrix4f(viewMatrix).translate(-mouth.x, -mouth.y, -mouth.z);
        float floor = avatar.minimumY() - mouth.y;
        List<PlacedOrgan> placedOrgans = placeOrgans(bodyMatrix, airRatio);
        return (matrices, collector) -> {
            // 各层按序号先后绘制：底座、表层、器官、路线叠层、粒子与气流。
            // 底座先画且不测深度，任何角度都不会盖住身体；表层测试并写入深度，肺随后透视高亮。
            collector.order(0).submitCustomGeometry(matrices, BodyRenderTypes.TRIANGLES_FLAT,
                    (pose, buffer) -> drawFloor(buffer, viewMatrix, floor));
            collector.order(1).submitCustomGeometry(matrices, BodyRenderTypes.QUADS_DEPTH,
                    (pose, buffer) -> avatar.draw(buffer, bodyMatrix));
            collector.order(2).submitCustomGeometry(matrices, BodyRenderTypes.TRIANGLES_FLAT, (pose, buffer) -> {
                for (PlacedOrgan organ : placedOrgans) {
                    organ.mesh().emit(buffer, organ.matrix(), 0x8BE6D5, 1, 245);
                }
            });
            collector.order(3).submitCustomGeometry(matrices, BodyRenderTypes.QUADS_FLAT, (pose, buffer) ->
                    openingParticles = openingOverlay.draw(buffer, pose.pose(), bodyMatrix, avatar::attachment, null, now, .005f, true));
            // 粒子上限扣除路线光点；各层按序号依次写入，这里读到的 openingParticles 已是本帧路线叠层的结果。
            collector.order(4).submitCustomGeometry(matrices, BodyRenderTypes.TRIANGLES_TESTED,
                    (pose, buffer) -> drawParticles(buffer, viewMatrix, shown));
        };
    }

    private List<PlacedOrgan> placeOrgans(Matrix4f matrix, double airRatio) {
        // 器官随动画骨骼移动，并按空气量绕自身中心伸缩。
        var placed = new ArrayList<PlacedOrgan>();
        for (BodyVisual organ : organs) {
            Vector3f center = centers.get(organ.getId());
            Matrix4f organMatrix = new Matrix4f(matrix);
            if (!organ.getAnimationBone().isEmpty()) {
                organMatrix.mul(avatar.attachment(organ.getAnimationBone()));
            }
            float expansion = (float) (.84 + .23 * airRatio);
            organMatrix.translate(center).scale(expansion, .92f + (float) airRatio * .12f, expansion)
                    .translate(-center.x, -center.y, -center.z);
            BodyMesh mesh = meshes.computeIfAbsent(organ.getId(), id -> new BodyMesh(organ, false));
            placed.add(new PlacedOrgan(mesh, organMatrix));
        }
        return placed;
    }

    /** 本帧器官网格与其相机空间矩阵。 */
    private record PlacedOrgan(BodyMesh mesh, Matrix4f matrix) { }

    private void drawFloor(VertexConsumer buffer, Matrix4f matrix, float floorY) {
        // 底座是真实水平地面，由多层半透明同心圆叠出由内向外的渐变。
        for (int ring = 5; ring >= 0; ring--) {
            float radius = .50f + ring * .08f;
            for (int point = 0; point < 48; point++) {
                buffer.addVertex(matrix, 0, floorY - .01f, 0).setColor(27, 48, 52, 12);
                buffer.addVertex(matrix, CIRCLE_X[point] * radius, floorY - .01f, CIRCLE_Y[point] * radius)
                        .setColor(27, 48, 52, 12);
                buffer.addVertex(matrix, CIRCLE_X[point + 1] * radius, floorY - .01f, CIRCLE_Y[point + 1] * radius)
                        .setColor(27, 48, 52, 12);
            }
        }
    }

    private void drawParticles(VertexConsumer buffer, Matrix4f viewMatrix, Shown shown) {
        // 粒子是三维位置上朝向相机的面片，深度测试负责身体前后遮挡。
        BreathingView view = shown.view();
        BreathAction displayedAction = shown.action();
        int drawnParticles = 0;
        for (BreathParticle particle : view.getParticlesList()) {
            // 真正捕获仍读取完整服务端粒子集合，上限只裁剪装饰绘制。
            if (drawnParticles++ >= Math.max(0, EffectSettings.particleLimit() - openingParticles)) {
                break;
            }
            ParticleDisplay display = shown.displays().get(particle.getId());
            if (display == null) {
                continue;
            }
            Vector3f world = new Vector3f(display.position);
            if (!view.getActive()) {
                // 未开始也有轻缓游离展示，偏移不上传、不参与摄入结算。
                float phase = particle.getId() * 1.7f;
                world.add((float) Math.sin(ageSeconds * .4 + phase) * .10f,
                        (float) Math.cos(ageSeconds * .3 + phase) * .07f, (float) Math.sin(ageSeconds * .5 + phase) * .10f);
            }
            Vector3f old = new Vector3f(world).fma(-.15f, display.velocity);
            Vector3f eye = viewMatrix.transformPosition(world);
            viewMatrix.transformPosition(old);
            int color = elementColor(particle.getAttribute());
            for (int trail = 1; trail <= 4; trail++) {
                Vector3f position = new Vector3f(eye).lerp(old, trail / 5f);
                disc(buffer, position, .012f, (28 - trail * 5) << 24 | color);
            }
            disc(buffer, eye, .06f, 0x0B000000 | color);
            disc(buffer, eye, .032f, 0x23000000 | color);
            disc(buffer, eye, .014f, 0xD0000000 | color);
            disc(buffer, eye, .005f, 0xE5FFFFFF);
        }
        boolean flowing = view.getActive() && displayedAction != HOLD && view.getAction() == displayedAction;
        if (!EffectSettings.reducedMotion() && flowing && ((displayedAction == INHALE && view.getAirLiters() < view.getCapacityLiters())
                || (displayedAction == EXHALE && view.getAirLiters() > 0))) {
            drawAirflow(buffer, viewMatrix, displayedAction, view.getAutomatic());
        }
    }

    private void drawAirflow(VertexConsumer buffer, Matrix4f viewMatrix, BreathAction displayedAction,
                             boolean automatic) {
        // 自动模式固定朝正前方，与权威气流一致；手动模式跟随玩家瞄准。
        Vector3f direction = automatic ? new Vector3f(0, 0, 1) : BreathingCamera.world(aim.x, aim.y, aim.z);
        if (direction.lengthSquared() < .0001f) {
            direction.set(0, 0, 1);
        }
        direction.normalize();
        Vector3f side = new Vector3f(direction).cross(0, 1, 0);
        if (side.lengthSquared() < .0001f) {
            side.set(1, 0, 0);
        }
        side.normalize();
        Vector3f up = new Vector3f(side).cross(direction).normalize();
        for (int strand = 0; strand < 5; strand++) {
            double angle = strand * Math.PI * 2 / 5;
            double travel = (ageSeconds * .65 + strand * .19) % 1;
            double start = displayedAction == INHALE ? .82 - travel * .55 : .06 + travel * .55;
            Vector3f previous = null;
            for (int segment = 0; segment <= 6; segment++) {
                double along = start + segment * .035;
                float spread = (float) (.015 + along * along * .22);
                Vector3f point = new Vector3f(direction).mul((float) (.035 + along * .58));
                point.add(new Vector3f(side).mul((float) Math.cos(angle) * spread));
                point.add(new Vector3f(up).mul((float) Math.sin(angle) * spread));
                viewMatrix.transformPosition(point);
                if (previous != null) {
                    int alpha = (int) (95 * Math.sin(segment * Math.PI / 7));
                    line(buffer, previous, point, .0018f, alpha << 24 | 0xB8DAD5);
                }
                previous = point;
            }
        }
    }

    private void drawText(OwoUIGraphics context) {
        // 当前输入模式放在左下角，不与开始按钮争用中心位置。
        var font = Minecraft.getInstance().font;
        String caption = font.plainSubstrByWidth(hint(), Math.max(0, width - TEXT_PADDING * 2));
        context.text(font, caption, x + TEXT_PADDING, y + height - HINT_BOTTOM,
                MeridianTheme.color(dev.kizuna.inventoryui.theme.ThemeTokens.MUTED_TEXT), false /* shadow */);
    }

    private void drawTutorial(OwoUIGraphics context) {
        // 三条操作说明沿左侧排布，不遮暗整幅模型；窄窗口按实际宽度折行。
        var font = Minecraft.getInstance().font;
        int textWidth = Math.max(1, Math.min(TUTORIAL_WIDTH, width - (captions.margin + captions.padding) * 2));
        String instructions = "左键吸气，右键呼气，松开停气。\n"
                + "中键旋转、滚轮缩放；近处灵气受气流影响更强。\n"
                + "肺满时先呼气，留意耐力与精力。";
        String tutorial = WindowText.get("breath.instructions", instructions);
        var lines = font.split(Component.literal(tutorial), textWidth);
        int lineHeight = font.lineHeight + captions.lineGap;
        int left = x + captions.margin;
        int boxHeight = lines.size() * lineHeight + captions.padding * 2;
        int top = y + TUTORIAL_TOP;
        if (captions == Captions.TIGHT) {
            top = y + height - captions.margin - boxHeight;
        }
        var bounds = new MeridianTheme.Bounds(left, top, textWidth + captions.padding * 2, boxHeight);
        MeridianTheme.panel(context, bounds);
        int textColor = MeridianTheme.color(dev.kizuna.inventoryui.theme.ThemeTokens.TEXT);
        for (int index = 0; index < lines.size(); index++) {
            context.text(font, lines.get(index), left + captions.padding,
                    top + captions.padding + index * lineHeight, textColor, false /* shadow */);
        }
    }

    private static void line(VertexConsumer buffer, Vector3f from, Vector3f to, float halfWidth, int color) {
        // 用窄面片代替依赖驱动宽度的 GL 线，端点保留三维深度与透视关系。
        float dx = to.x - from.x;
        float dy = to.y - from.y;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < .000001f) {
            return;
        }
        float offsetX = -dy / length * halfWidth;
        float offsetY = dx / length * halfWidth;
        buffer.addVertex(from.x - offsetX, from.y - offsetY, from.z).setColor(color);
        buffer.addVertex(to.x - offsetX, to.y - offsetY, to.z).setColor(color);
        buffer.addVertex(to.x + offsetX, to.y + offsetY, to.z).setColor(color);
        buffer.addVertex(from.x - offsetX, from.y - offsetY, from.z).setColor(color);
        buffer.addVertex(to.x + offsetX, to.y + offsetY, to.z).setColor(color);
        buffer.addVertex(from.x + offsetX, from.y + offsetY, from.z).setColor(color);
    }

    static final class ParticleDisplay {
        private final Vector3f position = new Vector3f();
        private final Vector3f target = new Vector3f();
        private final Vector3f velocity = new Vector3f();

        /** 示范用：直接摆到这个位置，拖尾按这个速度画；不走接收和外推。 */
        void place(Vector3f where, Vector3f speed) {
            position.set(where);
            target.set(where);
            velocity.set(speed);
        }

        Vector3f position() {
            return position;
        }

        private final Vector3f predicted = new Vector3f();
        private long receivedNanos;
        private int generation = -1;

        void receive(BreathParticle particle, long now) {
            // 新世代直接从真实出生位置显示，避免回收后的粒子横穿整个场景。
            Vector3f incoming = BreathingCamera.world(particle.getX(), particle.getY(), particle.getZ());
            if (generation != particle.getGeneration()) {
                generation = particle.getGeneration();
                position.set(incoming);
                velocity.zero();
            } else {
                double seconds = (now - receivedNanos) / 1e9;
                if (seconds > .005 && seconds < 1) {
                    incoming.sub(target, velocity).div((float) seconds);
                } else {
                    velocity.zero();
                }
            }
            target.set(incoming);
            receivedNanos = now;
        }

        void advance(double seconds, long now) {
            // 有界外推填平非固定接收间隔，再平滑校正；展示位置不参与权威捕获。
            double horizon = Math.min(.3, Math.max(0, (now - receivedNanos) / 1e9));
            if (horizon < .3) {
                position.fma((float) seconds, velocity);
            }
            predicted.set(target).fma((float) horizon, velocity);
            position.lerp(predicted, (float) (1 - Math.exp(-seconds * 12)));
        }
    }

    private static void disc(VertexConsumer buffer, Vector3f eye, float radius, int color) {
        // 相机空间面片保留真实 Z，透视矩阵负责远近大小。
        for (int point = 0; point < 12; point++) {
            int start = point * 4;
            int end = start + 4;
            buffer.addVertex(eye.x, eye.y, eye.z).setColor(color);
            buffer.addVertex(eye.x + CIRCLE_X[start] * radius, eye.y + CIRCLE_Y[start] * radius, eye.z).setColor(color);
            buffer.addVertex(eye.x + CIRCLE_X[end] * radius, eye.y + CIRCLE_Y[end] * radius, eye.z).setColor(color);
        }
    }

    private float aspect() {
        // 窗口缩放时渲染和瞄准使用同一比例。
        return width / (float) Math.max(1, height);
    }

    public Vector3f projectParticle(BreathParticle particle) {
        // 演示验收复用真实投影，不在验收代码保留二维公式。
        return camera.project(BreathingCamera.world(particle.getX(), particle.getY(), particle.getZ()), aspect());
    }

    private void aim(double mouseX, double mouseY) {
        // 反投影后按附近粒子细化深度，只选择方向，仍需气流将灵气运至入口。
        double screenX = mouseX / Math.max(1, width);
        double screenY = mouseY / Math.max(1, height);
        Vector3f target = camera.target(screenX, screenY, aspect());
        double nearestPixels = 16;
        for (BreathParticle particle : view.getParticlesList()) {
            Vector3f projected = projectParticle(particle);
            double distance = Math.hypot((projected.x - screenX) * width, (projected.y - screenY) * height);
            if (projected.z > -1 && projected.z < 1 && distance < nearestPixels) {
                nearestPixels = distance;
                target = BreathingCamera.world(particle.getX(), particle.getY(), particle.getZ());
            }
        }
        aim = BreathingCamera.local(target);
    }

    static int elementColor(String attribute) {
        // 五行采用固定色相，第三方属性保留完整身份并显示中性色。
        return switch (attribute) {
            case "meridian:metal" -> 0xF1DC9A;
            case "meridian:wood" -> 0x67D998;
            case "meridian:water" -> 0x66B9EE;
            case "meridian:fire" -> 0xEF877A;
            case "meridian:earth" -> 0xBD9761;
            default -> 0xD8E5E0;
        };
    }

    @Override
    public boolean onMouseDown(MouseButtonEvent click, boolean doubled) {
        // 中键随时旋转，未开始时左键也可观察；吸呼保持左右键操作。
        int button = click.button();
        if (demoToggleHit(click)) {
            demoToggle.run();
            return true;
        }
        if (demo != null) {
            return demo.pane().mouseClicked(x + click.x(), y + click.y(), button);
        }
        if (button == 2 || (!view.getActive() && !tutorial && button == 0)) {
            rotating = true;
            held = HOLD;
            audio.stop();
            if (view.getActive()) {
                send(HOLD);
            }
            return true;
        }
        if (!view.getActive() || view.getAutomatic() || tutorial || rotating || (button != 0 && button != 1)) {
            return false;
        }
        aim(click.x(), click.y());
        held = button == 0 ? INHALE : EXHALE;
        send(held);
        return true;
    }

    @Override
    public boolean onMouseDrag(MouseButtonEvent click, double dx, double dy) {
        // 观察旋转与引导分别处理，旋转不会改变已经发出的气流方向。
        if (demo != null) {
            return demo.pane().mouseDragged(dx, dy);
        }
        if (rotating) {
            camera.orbit(dx, dy);
            return true;
        }
        if (view.getActive() && !tutorial && (click.button() == 0 || click.button() == 1)) {
            aim(click.x(), click.y());
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseScroll(double mouseX, double mouseY, double amount) {
        // 缩放只调整观察距离，不影响呼吸能力或服务端频率。
        if (demo != null && demo.pane().mouseScrolled(x + mouseX, y + mouseY, amount)) {
            return true;
        }
        camera.zoom(amount);
        return true;
    }

    @Override
    public boolean onMouseUp(MouseButtonEvent click) {
        // 旋转和吸呼分别清理，双键交替不被旧按键释放打断。
        int button = click.button();
        if (demo != null) {
            demo.pane().mouseReleased();
        }
        if (rotating) {
            rotating = false;
            return true;
        }
        if ((button == 0 && held == INHALE) || (button == 1 && held == EXHALE)) {
            held = HOLD;
            audio.stop();
            send(HOLD);
        }
        return true;
    }

    @Override
    public boolean canFocus(FocusSource source) {
        // owo 将拖动和释放交给焦点组件，画布必须接收焦点才能完整处理吸呼与旋转。
        return true;
    }

    @Override
    public void onFocusLost() {
        // 组件切换与窗口切换共用释放语义，避免吸呼方向停留在旧控件。
        releaseInput();
        super.onFocusLost();
    }

    public void releaseInput() {
        // 手动输入归零后保留练习会话，自动活动始终由权威服务器推进。
        held = HOLD;
        rotating = false;
        audio.stop();
        if (view.getActive() && !view.getAutomatic()) {
            send(HOLD);
        }
    }
}
