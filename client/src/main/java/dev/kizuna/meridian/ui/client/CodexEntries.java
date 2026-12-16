package dev.kizuna.meridian.ui.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * 功法谱的外挂条目：不是功法卷轴、但也要在功法谱里收集的东西（例如真炁轻功），由各附属在客户端初始化时登记。
 *
 * <p>登记的书排在全部功法书之后，登记顺序即显示顺序；没人登记时功法谱和原来完全一样。
 * 是否已学由登记方在客户端提供；已学集合变了调 {@link #changed()}，学会的那一刻调 {@link #learned(String)} 弹小卡。</p>
 */
public final class CodexEntries {
    private static final List<Book> BOOKS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private CodexEntries() {
        // 只有静态入口，登记表整局不变。
    }

    /** 登记一本书；书身份或条目身份和已登记的重复会直接报错。须在第一次翻开功法谱前登记。 */
    public static void register(Book book) {
        // 目录第一次读取后就固定，晚到的登记进不来，直接报错比悄悄缺一本好查。
        if (CodexMoments.loaded()) {
            throw new IllegalStateException("功法谱目录已经读过，登记太晚：" + book.id());
        }
        for (Book known : BOOKS) {
            if (known.id().equals(book.id())) {
                throw new IllegalArgumentException("功法谱外挂书重复登记：" + book.id());
            }
            for (Entry entry : book.entries()) {
                if (known.entries().stream().anyMatch(other -> other.id().equals(entry.id()))) {
                    throw new IllegalArgumentException("功法谱外挂条目重复登记：" + entry.id());
                }
            }
        }
        BOOKS.add(book);
    }

    /** 登记方的已学集合或境界相关的显示变了：开着的功法谱重画。只在客户端主线程调用。 */
    public static void changed() {
        // 面板自己比较前后快照，没变就不重建。
        LISTENERS.forEach(Runnable::run);
    }

    /** 本机玩家刚学会某个条目：弹「新添一卷」小卡，并在格子上播一次点亮。只在客户端主线程调用。 */
    public static void learned(String entryId) {
        // 和读卷学会同一套点亮；认不出的身份不弹。
        CodexMoments.learnedEntry(entryId);
        changed();
    }

    static List<Book> books() {
        // 目录读取登记表的只读副本。
        return List.copyOf(BOOKS);
    }

    static AutoCloseable subscribe(Runnable listener) {
        // 功法谱面板开着时订阅，关窗解除。
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    /**
     * 一本外挂书。
     *
     * @param id 全局唯一身份，例如 {@code meridian_qinggong:arts}
     * @param name 书名，目录和右页标题用
     * @param entries 书里的条目，按显示顺序
     */
    public record Book(String id, Component name, List<Entry> entries) {
        public Book {
            // 书至少有一卷，条目列表外部改不了。
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            entries = List.copyOf(entries);
            if (entries.isEmpty()) {
                throw new IllegalArgumentException("功法谱外挂书没有条目：" + id);
            }
        }
    }

    /**
     * 外挂书里的一卷。
     *
     * @param id 全局唯一身份，例如 {@code meridian_qinggong:air_step}
     * @param name 卷名
     * @param icon 图标物品的注册身份
     * @param minimumRealm 最低境界（身体快照里的境界数值）；够不着时格子标境界要求
     * @param learned 本机玩家是否已学，客户端主线程上调用
     * @param description 说明：是什么、耗什么，一两句；已学和够不着时显示
     * @param source 未学时的来源暗示
     */
    public record Entry(String id, Component name, Identifier icon, int minimumRealm, BooleanSupplier learned,
                        Component description, Component source) {
        public Entry {
            // 每一项都要有，缺了在登记时就报错。
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(icon, "icon");
            Objects.requireNonNull(learned, "learned");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(source, "source");
        }
    }
}
