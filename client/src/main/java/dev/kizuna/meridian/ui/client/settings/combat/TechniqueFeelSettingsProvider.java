package dev.kizuna.meridian.ui.client.settings.combat;

import dev.kizuna.meridian.ui.api.settings.SettingsPageCatalog;
import dev.kizuna.meridian.ui.api.settings.SettingsPageContext;
import dev.kizuna.meridian.ui.api.settings.SettingsPageProvider;
import dev.kizuna.meridian.ui.api.settings.SettingsPageSession;
import dev.kizuna.meridian.ui.api.settings.SettingsRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** 功法手感设置页：读写功法库的客户端手感配置，和架势页一样由 UI 附属登记，Combat 不依赖窗口框架。 */
public final class TechniqueFeelSettingsProvider implements SettingsRegistration, SettingsPageProvider {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("meridian_combat", "technique_feel");

    @Override
    public void register(SettingsPageCatalog catalog) {
        // 设置宿主冻结目录前显式登记页面，缺少 UI 接线时由宿主直接暴露错误。
        catalog.register(this);
    }

    @Override
    public Identifier id() {
        // 页面身份与 Combat 设置页使用同一命名空间，便于统一导航。
        return ID;
    }

    @Override
    public Component title() {
        // 标题交给资源语言表，页面内部只保留简短中性标签。
        return Component.translatable("settings.meridian_ui.technique_feel");
    }

    @Override
    public int order() {
        // 排在架势页之后。
        return 1;
    }

    @Override
    public SettingsPageSession create(SettingsPageContext context) {
        // 每次开页单独构造草稿。
        return new TechniqueFeelSettingsPage(context);
    }
}
