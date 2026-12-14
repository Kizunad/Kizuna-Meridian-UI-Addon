package dev.kizuna.meridian.ui.client;

/** 展示层错误集中定义，身体请求仍使用框架 Protobuf 失败码。 */
public final class UiErrors {
    public static final String INVALID_EFFECT_SETTINGS = "内观效果配置无效：粒子上限应为 0～384，减少动态应为 true/false";
    public static final String REQUIRED_OPENING_EFFECTS = "开脉表现需要唯一生物扩展及有效路线";
    public static final String REQUIRED_SCENE_EXTENSION = "内观需要唯一的生物场景扩展";
    public static final String REQUIRED_HOST_CHANNEL = "缺少必需的身体宿主操作通道：";
    public static final String MISSING_MEDITATION_ASSETS = "缺少必需的玩家骨架或吐纳动画资源：";
    public static final String INVALID_OPERATION = "经脉操作的命名空间、身体版本或进度数据无效";
    public static final String OPERATION_TUTORIAL_SAVE = "无法保存经脉操作指引偏好";

    public static String operationFailure(dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode code) {
        // 其他附属的错误不套用开脉专属解释，具体调整由其卡片 hint 补充。
        return switch (code) {
            case REVISION_CONFLICT ->
                    WindowText.get("failure.operation.revision_conflict", "身体状态已变化，等待此操作刷新后再试");
            case ACCESS_DENIED ->
                    WindowText.get("failure.operation.access_denied", "当前无法执行该操作");
            case BODY_DEAD ->
                    WindowText.get("failure.operation.body_dead", "身体已经死亡，无法操作");
            default -> unexplained("operation", code);
        };
    }
    public static final String TUTORIAL_SAVE = "无法保存吐纳指引已读偏好";
    public static final String GATHERING_UNAVAILABLE = "吐纳状态异常，请重新连接或刷新。";
    public static final String BREATHING_UNAVAILABLE = "当前角色暂不支持吐纳功能，请重新连接或重试。";
    public static final String OPENING_UNAVAILABLE = "该经脉暂不支持开脉操作。";
    public static final String OPENING_TIMEOUT = "操作暂未响应，请查看最新状态后再试。";
    public static final String SELECT_MERIDIAN = "还未选择经脉。";

    public static String openingFailure(dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode code) {
        // 公开失败码对应可采取的调整，不从异常字符串推断成功或失败。
        return switch (code) {
            case INSUFFICIENT_QI ->
                    WindowText.get("failure.opening.insufficient_qi", "全身内腔储量不足，请先吐纳补充真元。");
            case OPENING_BUSY ->
                    WindowText.get("failure.opening.opening_busy", "已有经脉正在操作，请先暂停当前任务。");
            case MERIDIAN_ALREADY_OPENED ->
                    WindowText.get("failure.opening.meridian_already_opened", "这条经脉已经开通。");
            case OPENING_REQUIREMENTS_UNMET ->
                    WindowText.get("failure.opening.opening_requirements_unmet", "开拓条件未满足，请检查储量、器官耐力和精力。");
            case OPENING_NOT_ACTIVE ->
                    WindowText.get("failure.opening.opening_not_active", "当前没有正在执行的开脉任务。");
            case OPENING_RULE_NOT_FOUND, OPENING_POLICY_UNAVAILABLE -> openingUnavailable();
            case REVISION_CONFLICT ->
                    WindowText.get("failure.opening.revision_conflict", "身体状态刚刚变化，请根据最新数值重新操作。");
            case ACCESS_DENIED ->
                    WindowText.get("failure.opening.access_denied", "当前没有操作这具身体的权限。");
            case BODY_DEAD ->
                    WindowText.get("failure.opening.body_dead", "身体已经死亡，无法操作经脉。");
            case MODULE_UNAVAILABLE, ROUTE_UNAVAILABLE ->
                    WindowText.get("failure.opening.module_unavailable", "经脉、器官或通路已失去功能，请查看身体状态。");
            case CAPACITY_EXCEEDED -> capacityExceeded();
            case ORGAN_BUSY, GATHERING_BUSY, TISSUE_LOAD_EXCEEDED, ACTION_ALREADY_ACTIVE, ACTION_LIMIT_EXCEEDED ->
                    organBusy();
            default -> unexplained("opening", code);
        };
    }

    public static String gatheringFailure(dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode code) {
        // 失败原因同时指向调整入口，不通过服务端异常文案猜测业务状态。
        return switch (code) {
            case CAPACITY_EXCEEDED -> capacityExceeded();
            case INSUFFICIENT_QI ->
                    WindowText.get("failure.gathering.insufficient_qi", "所选原料不足，请切换配方或更换修炼地点。");
            case ENVIRONMENT_BUDGET_EXCEEDED ->
                    WindowText.get("failure.gathering.environment_budget_exceeded", "区域供给已被占用，请稍后重试。");
            case ENVIRONMENT_UNAVAILABLE, ENVIRONMENT_INTERVAL_INVALID ->
                    WindowText.get("failure.gathering.environment_unavailable", "当前环境无法供给本轮灵气，请刷新后重试。");
            case MODULE_UNAVAILABLE, ROUTE_UNAVAILABLE ->
                    WindowText.get("failure.gathering.module_unavailable", "器官或通路已失去功能，请查看对应部位状态。");
            case MERIDIAN_UNOPENED ->
                    WindowText.get("failure.gathering.meridian_unopened", "起始经脉未通，无法主动抽调真元。");
            case REVISION_CONFLICT ->
                    WindowText.get("failure.gathering.revision_conflict", "身体状态已变化，请刷新并重新选择。");
            case ORGAN_BUSY, GATHERING_BUSY, TISSUE_LOAD_EXCEEDED, ACTION_ALREADY_ACTIVE, ACTION_LIMIT_EXCEEDED ->
                    organBusy();
            case THROUGHPUT_EXCEEDED ->
                    WindowText.get("failure.gathering.throughput_exceeded", "通路吞吐已被占用，请稍后重试。");
            case PENDING_TIME_EVENT, TIME_REQUIRES_SETTLEMENT ->
                    WindowText.get("failure.gathering.pending_time_event", "还有身体状态变化未处理完，请稍后重试。");
            case ACCESS_DENIED ->
                    WindowText.get("failure.gathering.access_denied", "当前没有操作这具身体的权限。");
            case BODY_DEAD ->
                    WindowText.get("failure.gathering.body_dead", "角色已死亡，无法继续吐纳。");
            case RECIPE_INCOMPATIBLE, RECIPE_NOT_FOUND ->
                    WindowText.get("failure.gathering.recipe_incompatible", "配方已不可用，请刷新选项。");
            default -> unexplained("gathering", code);
        };
    }

    private static String capacityExceeded() {
        return WindowText.get("failure.gathering.capacity_exceeded", "器官或目标经脉已满，等待真元转移或拓宽经脉。");
    }

    private static String organBusy() {
        // 身体被别的动作占着（器官、组织负荷、动作名额），玩家能做的都是等它做完。
        return WindowText.get("failure.gathering.organ_busy", "已有任务正在执行，请等待完成。");
    }

    /** 没有专门说明的失败码：内部码只进日志，玩家看到一句通用的提示。 */
    static String unexplained(String request, dev.kizuna.meridian.protocol.pb.MeridianMessages.FailureCode code) {
        org.slf4j.LoggerFactory.getLogger("meridian_ui").warn("{} 请求被拒，没有对应提示的失败码：{}", request, code);
        return WindowText.get("failure.generic", GENERIC_FAILURE);
    }

    public static final String GENERIC_FAILURE = "刚才没能生效，请再试一次。";
    public static final String INVALID_PRESENTATION = "身体模型资源无效：";
    public static final String INVALID_BREATHING_PRESENTATION = "吐纳展示的表层或气流入口缺失";
    public static final String INVALID_ANIMATION_BONE = "动画挂点不存在：";
    public static final String MISSING_BODY = "正在加载身体数据，请稍候";
    public static final String MISSING_TARGET = "该部位已不存在";
    public static final String RESOURCE_SIZE = "资源超过 2 MiB 或为空";
    public static final String DECODE_FAILED = "Protobuf 解码失败";
    public static final String MISSING_HEADER = "版本、模板或包围盒缺失";
    public static final String INVALID_BOUNDS = "包围盒范围必须为正";
    public static final String INVALID_LAYERS = "展示层缺失或重复";
    public static final String INVALID_COUNT = "展示层或节点数量不合法";
    public static final String INVALID_NODE = "节点身份、身体引用或颜色不合法：";
    public static final String INVALID_MESH = "三角网格为空或不完整：";
    public static final String INVALID_CONNECTION_PATH = "光迹扩展返回的路径为空、点数不合法或坐标无效";
    public static final String MISSING_CONNECTION_ENDPOINT = "光迹连接缺少端口绑定的模型";
    public static final String REQUIRED_ROUTE_PROVIDER = "内观必须装配唯一的光迹路线提供者";
    public static final String INVALID_TEXTURE = "贴图资源身份或 UV 无效：";
    public static final String OUTSIDE_BOUNDS = "顶点超出整体包围盒：";
    public static final String INVALID_INDEX = "三角面引用越界：";
    public static final String INVALID_COORDINATE = "坐标非有限或超出模型范围";
    public static final String TEMPLATE_MISMATCH = "模型与身体模板版本不匹配";
    public static final String STALE_BODY = "身体身份变更或快照版本倒退";
    public static final String WRONG_THREAD = "身体展示必须在客户端线程更新";
    public static final String WINDOW_OPEN = "更换身体或模型前请关闭身体与修炼窗口";
    public static final String RESOURCE_UNREADABLE = "无法读取模型资源 ";
    public static final String INVALID_UPDATE = "身体更新上下文不匹配";

    static String missingBody() {
        // 多个窗口工厂可在首份身体快照到达前被调用。
        return WindowText.get("notice.missing_body", MISSING_BODY);
    }

    static String openingUnavailable() {
        // 规则缺失和操作连接缺失共用同一条提示。
        return WindowText.get("notice.opening_unavailable", OPENING_UNAVAILABLE);
    }

    private UiErrors() {
        // 只存放展示错误，不另建服务端失败码。
    }

    public static IllegalArgumentException invalid(String detail) {
        // 保留资源定位信息，调用方显示后仍可重新加载修正后的资源。
        return new IllegalArgumentException(INVALID_PRESENTATION + detail);
    }
}
