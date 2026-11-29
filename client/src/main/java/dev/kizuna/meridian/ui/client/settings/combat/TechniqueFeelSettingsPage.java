package dev.kizuna.meridian.ui.client.settings.combat;

import dev.kizuna.meridian.technique.fabric.client.TechniqueAimAssistClient;
import dev.kizuna.meridian.technique.fabric.client.TechniqueFeelSettings;
import dev.kizuna.meridian.ui.api.settings.SettingsPageContext;
import dev.kizuna.meridian.ui.api.settings.SettingsPageSession;
import dev.kizuna.meridian.ui.client.settings.SettingsWidgets;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static dev.kizuna.meridian.ui.client.WindowText.get;

/**
 * 功法手感页：四个打击反馈开关和辅助瞄准开关，改的是本页草稿，按保存才写。
 * 四个开关和 /meridian combat feel 写同一份 config/meridian-technique-feel.toml（读写由功法库负责）；
 * 辅助瞄准记在同一份文件里，保存时同时发给服务端。
 */
final class TechniqueFeelSettingsPage implements SettingsPageSession {
    /** 页面上的开关；稳定组件 ID 供键盘导航和真实客户端验收定位。 */
    enum Option {
        SHAKE("feel-shake", "settings.feel_shake", "命中震动"),
        VIEW_PUNCH("feel-view-punch", "settings.feel_view_punch", "视角冲击"),
        SLOW_MOTION("feel-slow-motion", "settings.feel_slow_motion", "破架慢动作"),
        FLASH("feel-flash", "settings.feel_flash", "命中闪光"),
        AIM_ASSIST("feel-aim-assist", "settings.feel_aim_assist", "辅助瞄准");

        final String componentId;
        final String key;
        final String fallback;

        Option(String componentId, String key, String fallback) {
            this.componentId = componentId;
            this.key = key;
            this.fallback = fallback;
        }
    }

    static final String SAVE_ID = "feel-save";
    static final String FEEDBACK_ID = "feel-feedback";
    private final SettingsPageContext context;
    private final FlowLayout root;
    private final LabelComponent feedback;
    private final Map<Option, ButtonComponent> buttons = new EnumMap<>(Option.class);
    private TechniqueFeelSettings baseline;
    private TechniqueFeelSettings draft;
    private boolean aimAssistBaseline;
    private boolean aimAssistDraft;

    TechniqueFeelSettingsPage(SettingsPageContext context) {
        // 打开页面时读一次客户端配置，开关只改草稿，不立即写盘。
        this.context = context;
        baseline = TechniqueFeelSettings.load();
        draft = baseline;
        aimAssistBaseline = TechniqueAimAssistClient.load();
        aimAssistDraft = aimAssistBaseline;
        root = UIContainers.verticalFlow(Sizing.fill(SettingsWidgets.FULL), Sizing.content());
        root.gap(SettingsWidgets.GAP);
        root.child(SettingsWidgets.label(context.runtime(), get("settings.technique_feel", "功法手感")));
        for (Option option : Option.values()) {
            var button = SettingsWidgets.button(context.runtime(), "", () -> toggle(option));
            button.id(option.componentId);
            buttons.put(option, button);
            root.child(button);
        }
        buttons.get(Option.AIM_ASSIST).tooltip(Component.literal(get("settings.feel_aim_assist_hint",
                "一击按原规则没打到人时，把准星附近的一个人吸过来；关掉后完全按原判定")));
        var save = SettingsWidgets.button(context.runtime(), get("settings.save", "保存"), this::save);
        save.id(SAVE_ID);
        root.child(save);
        feedback = SettingsWidgets.label(context.runtime(), "");
        feedback.id(FEEDBACK_ID);
        root.child(feedback);
        refresh();
    }

    private void toggle(Option option) {
        // 通过具名选项切换，避免用裸布尔参数表达不同设置。
        switch (option) {
            case SHAKE -> draft = newSettings(!draft.cameraShake(), draft.viewPunch(), draft.slowMotion(), draft.flash());
            case VIEW_PUNCH -> draft = newSettings(draft.cameraShake(), !draft.viewPunch(), draft.slowMotion(), draft.flash());
            case SLOW_MOTION -> draft = newSettings(draft.cameraShake(), draft.viewPunch(), !draft.slowMotion(), draft.flash());
            case FLASH -> draft = newSettings(draft.cameraShake(), draft.viewPunch(), draft.slowMotion(), !draft.flash());
            case AIM_ASSIST -> aimAssistDraft = !aimAssistDraft;
        }
        refresh();
    }

    private TechniqueFeelSettings newSettings(boolean cameraShake, boolean viewPunch,
                                              boolean slowMotion, boolean flash) {
        // 粒子和血开关由原配置保留，页面只拥有四个手感选项。
        return new TechniqueFeelSettings(draft.hitParticles(), draft.blood(), cameraShake, viewPunch,
                slowMotion, flash);
    }

    private boolean value(Option option) {
        return switch (option) {
            case SHAKE -> draft.cameraShake();
            case VIEW_PUNCH -> draft.viewPunch();
            case SLOW_MOTION -> draft.slowMotion();
            case FLASH -> draft.flash();
            case AIM_ASSIST -> aimAssistDraft;
        };
    }

    private void refresh() {
        // 按钮文字只来自草稿：「名称：开/关」。
        for (var entry : buttons.entrySet()) {
            String title = get(entry.getKey().key, entry.getKey().fallback);
            String state = value(entry.getKey()) ? get("settings.feel_on", "开") : get("settings.feel_off", "关");
            entry.getValue().setMessage(Component.literal(get("settings.feel_toggle", "%s：%s", title, state)));
        }
    }

    private void save() {
        // 先写四个反馈开关，再写辅助瞄准（并发给服务端）；写盘失败保留草稿，允许重试。
        try {
            TechniqueFeelSettings.save(draft);
            baseline = draft;
            TechniqueAimAssistClient.save(aimAssistDraft);
            aimAssistBaseline = aimAssistDraft;
            feedback.text(Component.literal(get("settings.feel_saved", "已保存")));
        } catch (RuntimeException failure) {
            feedback.text(Component.literal(get("settings.feel_save_failed", "未保存：%s", failure.getMessage())));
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
        return !draft.equals(baseline) || aimAssistDraft != aimAssistBaseline;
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
