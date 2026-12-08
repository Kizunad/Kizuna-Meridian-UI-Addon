package dev.kizuna.meridian.ui.client;

import dev.kizuna.inventoryui.client.scene.SceneActors;
import dev.kizuna.inventoryui.client.scene.SceneLibrary;
import dev.kizuna.inventoryui.client.scene.SceneScript;
import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.meridian.combat.fabric.client.CombatSlotAccess;
import dev.kizuna.playeranimation.client.PlayerAnimations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * 功法谱里各式的立体示范：玩家模型把这一式使一遍，标出按哪个键、什么时候打中。示范写在出这一式的模组的资源里，
 * 功法 `<命名空间>:<名字>` 对应示范 `<命名空间>:technique/<名字>`；没有写示范的式，书页上就没有「示范」这一行。
 */
final class CodexDemos {
    /** 示范数据里 pose 动作的 driver 写这个名字，就是用 Kizuna Players Animation 的全身动作。 */
    static final String DRIVER = "player_animation";
    private static final String FOLDER = "technique/";
    /** 示范数据里按键和按键下面的字这样写，放的时候换成这一式现在所在槽位的键和说法。 */
    static final String KEY_PLACEHOLDER = "$technique_key";
    static final String SLOT_PLACEHOLDER = "$technique_slot";

    private CodexDemos() {
        // 只有静态入口。
    }

    static void register() {
        // 界面框架不认识任何一套动画；这里把 PA 接上去，示范里的假人按进度摆出动作的某一刻。
        SceneActors.registerDriver(DRIVER, new SceneActors.Driver() {
            @Override
            public void pose(LivingEntity actor, String animation, float progress) {
                // PA 只管玩家模型，示范里别的生物保持站姿。
                if (actor instanceof AbstractClientPlayer player) {
                    PlayerAnimations.scrubPuppet(player, animation, progress);
                }
            }

            @Override
            public void release(LivingEntity actor) {
                if (actor instanceof AbstractClientPlayer player) {
                    PlayerAnimations.releasePuppet(player);
                }
            }
        });
    }

    /** 这一式的示范；功法 ID 不成形或者没有写示范时为空。 */
    static Optional<SceneDocument> find(String technique) {
        Identifier id = Identifier.tryParse(technique);
        if (id == null) {
            return Optional.empty();
        }
        return SceneLibrary.find(id.withPath(FOLDER + id.getPath()));
    }

    /**
     * 把这一式的示范配上当场的按键：装在某个槽里就画那个槽的键、写真实槽号，没装就只说「这一式的槽位」。
     * 每步的字里可以留一个 {@code %s}，填进去的是「第 3 槽的键」这样的说法。
     */
    static SceneScript script(SceneDocument scene, String technique) {
        // 槽位取战斗界面已同步的那份；断线时全是空槽，按没装处理。
        DemoSlot slot = DemoSlot.of(CombatSlotAccess.snapshot().slots(), technique);
        String key = slot.keyMapping().orElse(WindowText.get("codex.demo.loose_key", "槽位键"));
        String label = WindowText.get("codex.demo.loose_slot", "这一式的槽位");
        String wording = WindowText.get("codex.demo.loose_wording", "这一式的槽位键");
        if (slot.number().isPresent()) {
            int number = slot.number().getAsInt();
            label = WindowText.get("codex.demo.slot", "第 %s 槽", number);
            wording = WindowText.get("codex.demo.slot_wording", "第 %s 槽的键", number);
        }
        List<SceneDocument.Step> steps = new ArrayList<>();
        List<Component> captions = new ArrayList<>();
        List<Component> details = new ArrayList<>();
        for (SceneDocument.Step step : scene.steps()) {
            steps.add(step.bound(KEY_PLACEHOLDER, key).bound(SLOT_PLACEHOLDER, label));
            captions.add(worded(step.text(), wording));
            details.add(worded(step.detail(), wording));
        }
        var bound = new SceneDocument(scene.title(), scene.camera(), scene.structures(), scene.blocks(),
                scene.actors(), steps);
        return new SceneScript(bound, worded(scene.title(), wording), captions, details, Map.of());
    }

    private static Component worded(String key, String slotWording) {
        // 没写字的步骤留空；写了的按语言键取，句子里没有 %s 时多给的词不起作用。
        return key.isEmpty() ? Component.empty() : Component.translatable(key, slotWording);
    }
}
