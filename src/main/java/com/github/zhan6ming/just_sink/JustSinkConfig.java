package com.github.zhan6ming.just_sink;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * JustSink 配置定义（COMMON 类型）。
 * <p>
 * 所有配置项都处于顶层（不再分子分类），打开配置界面即可直接编辑。
 * 同时支持修改 {@code config/just_sink-common.toml} 文件，以及在游戏内
 * 「模组列表 → JustSink → 配置」界面编辑（界面注册见 {@link JustSinkClient}）。
 */
public final class JustSinkConfig {

    /** 主动输水模式 */
    public enum PushMode {
        /** 关闭：红石不再能激活主动输水 */
        DISABLED,
        /** 限速：激活后每隔 N tick 向相邻容器输出固定水量 */
        THROTTLED,
        /** 不限速：激活后每 tick 尽可能灌满相邻容器（旧行为） */
        UNLIMITED
    }

    public static final ModConfigSpec SPEC;

    /** 主动输水模式 */
    public static final ModConfigSpec.EnumValue<PushMode> PUSH_MODE;
    /** THROTTLED 模式的间隔（tick） */
    public static final ModConfigSpec.IntValue PUSH_INTERVAL_TICKS;
    /** THROTTLED 模式每次向每个相邻容器输出的水量（mB） */
    public static final ModConfigSpec.IntValue PUSH_AMOUNT_MB;
    /** 是否无限供水 */
    public static final ModConfigSpec.BooleanValue INFINITE_WATER;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        // 所有配置项都在顶层，无需 push/pop 分区。
        // 定义顺序 = 界面显示顺序：infinite_water 置顶。
        INFINITE_WATER = b
                .comment("水槽是否无限供水：true=无限水源（现有行为）；false=水槽为空且不产水，不输出任何水")
                .translation("just_sink.configuration.infinite_water")
                .define("infinite_water", true);
        PUSH_MODE = b
                .comment("主动输水模式：DISABLED=红石不可激活；THROTTLED=按间隔输水；UNLIMITED=每 tick 输水")
                .translation("just_sink.configuration.mode")
                .defineEnum("mode", PushMode.THROTTLED);
        PUSH_INTERVAL_TICKS = b
                .comment("THROTTLED 模式：每隔多少 tick 输一次水")
                .translation("just_sink.configuration.interval_ticks")
                .defineInRange("interval_ticks", 20, 1, 72000);
        PUSH_AMOUNT_MB = b
                .comment("THROTTLED 模式：每次向每个相邻容器输出多少 mB 水（1000 mB = 1 桶）")
                .translation("just_sink.configuration.amount_mb")
                .defineInRange("amount_mb", 1000, 1, 1_000_000);

        SPEC = b.build();
    }

    private JustSinkConfig() {}

    /** @return 当前是否无限供水 */
    public static boolean infiniteWater() {
        return INFINITE_WATER.get();
    }
}
