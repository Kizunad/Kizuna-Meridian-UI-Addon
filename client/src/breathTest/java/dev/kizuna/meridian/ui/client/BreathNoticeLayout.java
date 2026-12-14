package dev.kizuna.meridian.ui.client;

import io.wispforest.owo.ui.core.UIComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;

/**
 * 吐纳窗口场景顶上那行受阻／被拒的字量出来的样子：每行不超过它那一块的宽度、不出屏幕、不压到窗口里别的控件，
 * 也不能把大写下划线的内部错误码写给玩家。字的位置照两版窗口各自的画法算（经典版从上往下、新版贴底往上，都居中）。
 */
final class BreathNoticeLayout {
    /** 内部错误码长这样：大写字母、数字和下划线，至少有一个下划线。 */
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9]*_[A-Z0-9_]+");
    private static final List<String> NEIGHBOURS = List.of("breathing-air", "breathing-reserve", "breathing-qi",
            "breathing-start", "breathing-automatic", "breathing-emblem");

    record Box(String name, int x, int y, int width, int height) {
        boolean overlaps(Box other) {
            return x < other.x + other.width && other.x < x + width && y < other.y + other.height
                    && other.y < y + height;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s[%d,%d %dx%d]", name, x, y, width, height);
        }
    }

    private BreathNoticeLayout() {
        // 只有静态方法。
    }

    /** 这会儿那一行写的字；两版窗口各有自己的组件。 */
    static List<String> lines(CultivationPanel panel) {
        if (panel instanceof ModernCultivationPanel modern) {
            return modern.noticeLines();
        }
        return notice(panel).lines();
    }

    private static BreathingMeters.RejectionNotice notice(CultivationPanel panel) {
        return panel.root().childById(BreathingMeters.RejectionNotice.class, "breathing-rejection");
    }

    /** 每行字实际画在哪：和两版组件 draw 里的算法一致。 */
    static List<Box> drawn(CultivationPanel panel) {
        var font = Minecraft.getInstance().font;
        UIComponent area = panel.root().childById(UIComponent.class, "breathing-rejection");
        List<String> lines = lines(panel);
        List<Box> boxes = new ArrayList<>();
        boolean modern = panel instanceof ModernCultivationPanel;
        int step = modern ? BreathSheet.LINE : font.lineHeight;
        int top = modern ? area.y() + area.height() - lines.size() * step : area.y();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            int width = font.width(line);
            boxes.add(new Box("受阻第" + (index + 1) + "行「" + line + "」", area.x() + (area.width() - width) / 2,
                    top, width, font.lineHeight - 1));
            top += step;
        }
        return boxes;
    }

    /** 查一遍；有问题返回说明，没有返回空串。 */
    static String problems(Minecraft client, CultivationPanel panel, String label) {
        var problems = new ArrayList<String>();
        UIComponent area = panel.root().childById(UIComponent.class, "breathing-rejection");
        int screenWidth = client.getWindow().getGuiScaledWidth();
        int screenHeight = client.getWindow().getGuiScaledHeight();
        List<String> lines = lines(panel);
        if (lines.isEmpty()) {
            problems.add("那一行没写字");
        }
        for (String line : lines) {
            if (CODE.matcher(line).find()) {
                problems.add("把内部错误码写给了玩家：" + line);
            }
        }
        var root = panel.root();
        var others = new ArrayList<Box>();
        for (String id : NEIGHBOURS) {
            UIComponent component = root.childById(UIComponent.class, id);
            if (component != null && inside(component, root)) {
                others.add(new Box(id, component.x(), component.y(), component.width(), component.height()));
            }
        }
        for (Box box : drawn(panel)) {
            if (box.width() > area.width()) {
                problems.add(box + " 超出可用宽度 " + area.width());
            }
            if (box.x() < 0 || box.y() < 0 || box.x() + box.width() > screenWidth
                    || box.y() + box.height() > screenHeight) {
                problems.add(box + " 出了屏幕 " + screenWidth + "x" + screenHeight);
            }
            if (box.x() < root.x() || box.x() + box.width() > root.x() + root.width()
                    || box.y() < root.y() || box.y() + box.height() > root.y() + root.height()) {
                problems.add(box + " 出了窗口内容区 " + new Box("内容区", root.x(), root.y(), root.width(), root.height()));
            }
            for (Box other : others) {
                if (box.overlaps(other)) {
                    problems.add(box + " 压到了 " + other);
                }
            }
        }
        String facts = String.format(Locale.ROOT, "%s 屏幕 %dx%d 内容区 %dx%d 那一块 %dx%d 行 %s 其他 %s", label,
                screenWidth, screenHeight, root.width(), root.height(), area.width(), area.height(), drawn(panel),
                others);
        System.out.println("BREATH_NOTICE_LAYOUT " + facts);
        if (problems.isEmpty()) {
            return "";
        }
        return facts + "：" + String.join("；", problems);
    }

    private static boolean inside(UIComponent component, UIComponent root) {
        // 放示范时读数挪到窗口外，不算在场。
        return component.y() < root.y() + root.height() && component.x() < root.x() + root.width();
    }
}
