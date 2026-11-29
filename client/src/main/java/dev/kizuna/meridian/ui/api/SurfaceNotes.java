package dev.kizuna.meridian.ui.api;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * 新版体表窗口脚注的附加行：剧情这类不管身体的附属，按本人的身体快照给几行，接在生物附属的脚注之后。
 * 可以有多个提供方，按登记先后排；没有内容时返回空表，不占行。旧版界面不读这个入口。
 */
public interface SurfaceNotes {
    String ENTRYPOINT = "meridian_ui_surface_notes";

    List<Component> notes(BodySnapshot body);

    /** 所有登记的提供方，按登记先后；调用方取一次留着用，不要逐帧去读入口。 */
    static List<SurfaceNotes> providers() {
        return List.copyOf(FabricLoader.getInstance().getEntrypoints(ENTRYPOINT, SurfaceNotes.class));
    }

    /** 纯拼接：原脚注在前，各提供方的行按顺序接上；人形、受伤部位和说明行原样不动。 */
    static SurfaceReadout appended(SurfaceReadout readout, List<List<Component>> extra) {
        if (extra.stream().allMatch(List::isEmpty)) {
            return readout;
        }
        var footnotes = new ArrayList<>(readout.footnotes());
        extra.forEach(footnotes::addAll);
        return new SurfaceReadout(readout.figure(), readout.wounds(), readout.notes(), footnotes);
    }
}
