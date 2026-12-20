package com.github.zhan6ming.just_sink;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * 数据加载条件：当配置 {@code fluid.infinite_water} 为 {@code true} 时通过。
 * <p>
 * 用于按配置在「水桶版配方」与「空桶版配方」之间择一加载：
 * {@code recipe/sink.json} 用它做正向条件，{@code recipe/sink_no_water.json} 用内置的
 * {@code neoforge:not} 取反。配方中写作 {@code { "type": "just_sink:infinite_water" }}。
 * <p>
 * 无参条件，单例即可。
 */
public final class InfiniteWaterCondition implements ICondition {

    public static final InfiniteWaterCondition INSTANCE = new InfiniteWaterCondition();

    public static final MapCodec<InfiniteWaterCondition> CODEC = MapCodec.unit(INSTANCE).stable();

    private InfiniteWaterCondition() {}

    @Override
    public boolean test(ICondition.IContext context) {
        // 数据加载在 COMMON 配置加载之后，正常不会取不到值
        return JustSinkConfig.INFINITE_WATER.get();
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }
}
