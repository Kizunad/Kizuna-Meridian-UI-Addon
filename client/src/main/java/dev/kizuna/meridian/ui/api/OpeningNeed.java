package dev.kizuna.meridian.ui.api;

import java.util.Objects;

/**
 * 开一条经脉还差的一项储量，都是占自己容量的百分数；现有的向下取整，差一点也不写成已经够了。
 *
 * @param meterId 操作卡里对应的那一项条件，操作窗口按它把「还差多少」写到那一行上
 * @param subject 说的是什么：全身真元，或者某条经脉的名字
 * @param percent 现有百分之几
 * @param required 要到百分之几
 */
public record OpeningNeed(String meterId, String subject, int percent, int required) {
    public OpeningNeed {
        // 已经够了的不该出现在这里，否则会写出「还差 0%」。
        Objects.requireNonNull(meterId);
        Objects.requireNonNull(subject);
        if (percent < 0 || percent >= required) {
            throw new IllegalArgumentException("开脉还差的储量无效：" + percent + " / " + required);
        }
    }

    /** 还差百分之几。 */
    public int missing() {
        return required - percent;
    }
}
