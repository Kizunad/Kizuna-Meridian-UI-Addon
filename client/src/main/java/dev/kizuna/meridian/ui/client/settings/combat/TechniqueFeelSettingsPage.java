package dev.kizuna.meridian.ui.client.settings.combat;

import dev.kizuna.meridian.technique.fabric.client.TechniqueFeelSettings;
import dev.kizuna.meridian.ui.api.settings.SettingsPageContext;
import dev.kizuna.meridian.ui.api.settings.SettingsPageSession;
import dev.kizuna.meridian.ui.client.settings.SettingsWidgets;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import net.minecraft.client.gui.screens.Screen;

/** 功法手感页只维护本页草稿，配置文件读写仍由功法库负责。 */
final class TechniqueFeelSettingsPage implements SettingsPageSession {
    private enum Option { SHAKE, VIEW_PUNCH, SLOW_MOTION, FLASH }

    private final SettingsPageContext context;
    private final FlowLayout root;
    private final LabelComponent feedback;
    private TechniqueFeelSettings baseline;
    private TechniqueFeelSettings draft;

    TechniqueFeelSettingsPage(SettingsPageContext context) {
        // 打开页面时复制一次客户端配置，控件变化不会立即写盘。
        this.context = context;
        baseline = TechniqueFeelSettings.load();
        draft = baseline;
        root = UIContainers.verticalFlow(Sizing.fill(SettingsWidgets.FULL), Sizing.content());
        root.gap(SettingsWidgets.GAP);
        root.child(SettingsWidgets.label(context.runtime(), "功法手感"));
        addToggle(Option.SHAKE, "命中震动");
        addToggle(Option.VIEW_PUNCH, "视角冲击");
        addToggle(Option.SLOW_MOTION, "破架慢动作");
        addToggle(Option.FLASH, "命中闪光");
        feedback = SettingsWidgets.label(context.runtime(), "");
        root.child(feedback);
        root.child(SettingsWidgets.label(context.runtime(), "使用 /meridian combat feel 打开可编辑设置"));
    }

    private void addToggle(Option option, String title) {
        // 每个开关只修改草稿，保存按钮统一提交四项设置。
        root.child(SettingsWidgets.label(context.runtime(), label(title, value(option))));
    }

    private void toggle(Option option) {
        // 通过具名选项切换，避免用裸布尔参数表达不同设置。
        draft = switch (option) {
            case SHAKE -> newSettings(!draft.cameraShake(), draft.viewPunch(), draft.slowMotion(), draft.flash());
            case VIEW_PUNCH -> newSettings(draft.cameraShake(), !draft.viewPunch(), draft.slowMotion(), draft.flash());
            case SLOW_MOTION -> newSettings(draft.cameraShake(), draft.viewPunch(), !draft.slowMotion(), draft.flash());
            case FLASH -> newSettings(draft.cameraShake(), draft.viewPunch(), draft.slowMotion(), !draft.flash());
        };
        refresh();
    }

    private TechniqueFeelSettings newSettings(boolean cameraShake, boolean viewPunch,
                                              boolean slowMotion, boolean flash) {
        // 粒子和血开关由原配置保留，页面只拥有四个手感选项。
        return new TechniqueFeelSettings(draft.hitParticles(), draft.blood(), cameraShake, viewPunch,
                slowMotion, flash);
    }

    private String label(String title, boolean enabled) {
        return title + "：" + (enabled ? "开" : "关");
    }

    private boolean value(Option option) {
        return switch (option) {
            case SHAKE -> draft.cameraShake();
            case VIEW_PUNCH -> draft.viewPunch();
            case SLOW_MOTION -> draft.slowMotion();
            case FLASH -> draft.flash();
        };
    }

    private void refresh() {
        // 重建按钮文本需要刷新页面树，状态仍只来自同一份草稿。
        root.clearChildren();
        root.child(SettingsWidgets.label(context.runtime(), "功法手感"));
        addToggle(Option.SHAKE, "命中震动");
        addToggle(Option.VIEW_PUNCH, "视角冲击");
        addToggle(Option.SLOW_MOTION, "破架慢动作");
        addToggle(Option.FLASH, "命中闪光");
        root.child(feedback);
        root.child(SettingsWidgets.label(context.runtime(), "使用 /meridian combat feel 打开可编辑设置"));
    }

    private void save() {
        // 配置写入失败保留页面和草稿，允许用户继续修正或重试。
        try {
            TechniqueFeelSettings.save(draft);
            baseline = draft;
            feedback.text(net.minecraft.network.chat.Component.literal("已保存"));
        } catch (RuntimeException failure) {
            feedback.text(net.minecraft.network.chat.Component.literal("未保存：" + failure.getMessage()));
        }
    }

    @Override
    public UIComponent component() {
        // 宿主只挂载组件树，不解释功法库配置字段。
        return root;
    }

    @Override
    public boolean dirty() {
        // 页面关闭前阻止静默丢弃未提交草稿。
        return !draft.equals(baseline);
    }

    @Override
    public void close() {
        // 页面没有持续输入或预览资源，关闭只释放自身引用。
    }

    @Override
    public boolean ownsScreen(Screen screen) {
        return false;
    }
}
