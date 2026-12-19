package dev.kizuna.meridian.ui.client;

import dev.kizuna.meridian.protocol.pb.OperationUiMessages.MeridianOperationMeter;
import dev.kizuna.meridian.protocol.pb.OperationUiMessages.MeridianOperationView;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 经脉窗口下方「开脉」指向哪条经脉：能开的优先；都开不了时指向选中的或最接近够的那条，好说清差什么。 */
final class OpeningEntry {
    private OpeningEntry() {
        // 只按服务端给的卡片挑选，不重新裁定开脉条件。
    }

    /** views 是当前境界还没开的经脉（含正在开的）的开脉卡片，按权威目录顺序；空表没有目标。 */
    static Optional<MeridianOperationView> pick(List<MeridianOperationView> views, String selectedId) {
        // 先照原来的顺序找能操作的：正在开的或已选中的，再到目录里头一条。
        var usable = views.stream().filter(view -> view.getEnabled() || view.getActive()).toList();
        var preferred = usable.stream()
                .filter(view -> view.getActive() || view.getMeridianId().equals(selectedId)).findFirst();
        if (preferred.isPresent()) {
            return preferred;
        }
        if (!usable.isEmpty()) {
            return Optional.of(usable.getFirst());
        }
        // 一条都开不了：玩家选中的那条优先，否则取条件最接近够的，一样近时取目录靠前的。
        var chosen = views.stream().filter(view -> view.getMeridianId().equals(selectedId)).findFirst();
        if (chosen.isPresent()) {
            return chosen;
        }
        return views.stream().min(Comparator.comparingDouble(view -> -readiness(view)));
    }

    private static double readiness(MeridianOperationView view) {
        // 主进度是开始以后才走的计时，不算准备情况。
        return view.getMetersList().stream()
                .filter(meter -> !meter.getId().equals(view.getPrimaryMeterId()))
                .mapToDouble(MeridianOperationMeter::getFraction).sum();
    }
}
