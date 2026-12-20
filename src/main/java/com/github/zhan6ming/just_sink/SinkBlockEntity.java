package com.github.zhan6ming.just_sink;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 水槽方块实体 —— 实现 {@link IFluidHandler} 以提供自动化流体交互能力。
 * <p>
 * 核心逻辑：
 * <ul>
 *     <li>{@link #fill} —— 吞噬所有输入流体（垃圾箱功能）</li>
 *     <li>{@link #drain} —— 在 {@code infinite_water=true} 时永远返回水（无限水源）；
 *         为 {@code false} 时返回空（水槽为空且不产水）</li>
 *     <li>{@link #setWaterLevel} —— 设置水量（由空手 Shift+右键交互调用）</li>
 *     <li>{@link #getWaterLevelPercent} —— 返回 0.0~1.0 的水量百分比（供渲染器使用）</li>
 * </ul>
 * 主动输水由 {@link #serverTick()} 驱动，行为受配置 {@code mode} / {@code interval_ticks} /
 * {@code amount_mb} 控制；是否出水另受 {@code infinite_water} 开关影响。
 */
public class SinkBlockEntity extends BlockEntity implements IFluidHandler {

    /** 最大水量 —— 设为 int 上限表示"无限"（空手加水时的目标值） */
    public static final int MAX_WATER_LEVEL = Integer.MAX_VALUE;

    /** 当前水量（服务端权威值，通过 NBT 同步到客户端） */
    private int waterLevel = 0;

    /** 加水粒子计时器（服务端设置，NBT 同步到客户端，每 tick 递减，>0 时生成粒子） */
    private int particleTimer = 0;

    /**
     * 输水模式开关（红石锁存状态）。
     * 每次检测到一次红石信号脉冲（上升沿）就切换开/关；
     * 开启时水槽会向周围所有相邻流体容器主动输水。
     */
    private boolean active = false;

    /**
     * 上一 tick 的红石信号状态，用于检测上升沿。
     * 用 {@code null} 表示"尚未初始化"：首次 tick 只记录当前状态不触发切换，
     * 避免区块重载时因字段默认 false 而误判上升沿。
     */
    @Nullable
    private Boolean lastRedstonePowered = null;

    /** THROTTLED 模式的冷却计数（不持久化） */
    private int pushCooldown = 0;

    // ==================== 动画相关 ====================

    /** 当前显示的水量百分比（客户端，用于渐进式动画） */
    private float renderedWaterPercent = 0f;

    /** 动画总时长（tick 数），1 秒 = 20 ticks */
    private static final int ANIMATION_DURATION = 20;

    /** 当前动画进度（0.0 ~ 1.0），用于 ease-in-out 缓动 */
    private float animationProgress = 1.0f;

    /** 动画起始百分比 */
    private float animationStartPercent = 0f;

    /** 动画目标百分比 */
    private float animationTargetPercent = 0f;

    /** 是否已完成首次同步（首次直接贴合目标值，不播放涨水动画） */
    private boolean animationInitialized = false;

    public SinkBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModRegistries.SINK_BLOCK_ENTITY.get(), pos, blockState);
    }

    // ==================== 水量管理 ====================

    public int getWaterLevel() {
        return waterLevel;
    }

    /**
     * 设置水量并同步到客户端。
     * 水量增加并达到最大值时，启动粒子计时器（0.8s = 16 ticks）。
     */
    public void setWaterLevel(int newLevel) {
        int oldLevel = this.waterLevel;
        this.waterLevel = Math.max(0, Math.min(newLevel, MAX_WATER_LEVEL));
        // 水量加满时启动粒子计时器，放水时立即重置为 0
        if (this.waterLevel > oldLevel && this.waterLevel >= MAX_WATER_LEVEL) {
            this.particleTimer = 16;
        } else if (this.waterLevel < oldLevel) {
            this.particleTimer = 0;
        }
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /**
     * 是否处于输水模式（红石激活后开启）。
     */
    public boolean isActive() {
        return active;
    }

    /**
     * 设置输水模式开关。
     * <p>
     * 打开时重置冷却计数，保证立即输水一次；
     * 变更时标记区块脏数据，并触发 {@code sendBlockUpdated} 将新状态同步到客户端。
     *
     * @param active 是否开启输水模式
     */
    public void setActive(boolean active) {
        if (this.active != active) {
            this.active = active;
            if (active) {
                this.pushCooldown = 0;
            }
            setChanged();
            if (this.level != null && !this.level.isClientSide) {
                this.level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    /**
     * 获取当前水量百分比（0.0 ~ 1.0），供渲染器使用。
     * <p>
     * 关闭无限水时恒为 0（水槽为空、不渲染液面）。
     * 客户端使用 ease-in-out 缓动函数实现自然的液面动画。
     */
    public float getWaterLevelPercent() {
        if (!JustSinkConfig.infiniteWater()) {
            return 0f;
        }
        if (level != null && level.isClientSide) {
            return renderedWaterPercent;
        }
        return (float) waterLevel / MAX_WATER_LEVEL;
    }

    /**
     * 获取粒子计时器剩余 ticks（>0 时客户端应生成粒子）。
     */
    public int getParticleTimer() {
        return particleTimer;
    }

    /**
     * 递减粒子计时器（每 tick 调用一次，两端均调用）。
     */
    public void tickParticleTimer() {
        if (particleTimer > 0) {
            particleTimer--;
        }
    }

    /**
     * 方块实体每 tick 入口 —— 按逻辑端分派：
     * <ul>
     *     <li><b>客户端</b>：驱动液面动画 + 递减粒子计时器</li>
     *     <li><b>服务端</b>：红石信号检测（锁存开关）+ 主动向相邻容器输水</li>
     * </ul>
     */
    public void tick() {
        if (level == null) {
            return;
        }
        if (level.isClientSide) {
            tickParticleTimer();
            clientAnimationTick();
        } else {
            serverTick();
        }
    }

    /** 客户端液面动画（首次同步直接贴合目标，不播放涨水动画） */
    private void clientAnimationTick() {
        float target = JustSinkConfig.infiniteWater()
                ? (float) waterLevel / MAX_WATER_LEVEL
                : 0f;

        if (!animationInitialized) {
            renderedWaterPercent = target;
            animationStartPercent = target;
            animationTargetPercent = target;
            animationProgress = 1.0f;
            animationInitialized = true;
            return;
        }

        if (target != animationTargetPercent) {
            animationStartPercent = renderedWaterPercent;
            animationTargetPercent = target;
            animationProgress = 0f;
        }
        if (animationProgress < 1.0f) {
            animationProgress = Math.min(animationProgress + 1.0f / ANIMATION_DURATION, 1.0f);
            float t = animationProgress;
            float easedT = t * t * (3f - 2f * t);
            renderedWaterPercent = animationStartPercent + (animationTargetPercent - animationStartPercent) * easedT;
        }
    }

    /**
     * 服务端 tick：红石信号检测（锁存开关）+ 主动输水。
     * <p>
     * 通过 {@link net.minecraft.world.level.Level#getBestNeighborSignal} 检测方块是否被红石充能，
     * 仅在信号上升沿（false→true）时切换一次输水模式（锁存开关行为）。
     * 输水模式为 {@code DISABLED} 时忽略红石并强制关闭。
     */
    private void serverTick() {
        // 服务端也递减粒子计时器，避免陈旧值被反复同步到客户端
        tickParticleTimer();

        boolean pushEnabled = JustSinkConfig.PUSH_MODE.get() != JustSinkConfig.PushMode.DISABLED;
        boolean powered = level.getBestNeighborSignal(worldPosition) > 0;

        if (lastRedstonePowered == null) {
            // 首次 tick 只记录当前状态，避免区块重载时误判上升沿
            lastRedstonePowered = powered;
        } else {
            if (pushEnabled && powered && !lastRedstonePowered) {
                // 红石触发瞬间喷 0.4 秒水（8 ticks）作为视觉反馈
                this.particleTimer = 8;
                // 收到一次红石信号 → 切换输水模式开/关
                setActive(!active);
            }
            lastRedstonePowered = powered;
        }

        if (!pushEnabled) {
            setActive(false);
            return;
        }

        // 输水模式开启 → 按配置向周围流体容器输水
        if (active) {
            pushFluid();
        }
    }

    /** 按配置的输水模式向相邻容器输水 */
    private void pushFluid() {
        // 关闭无限水时水槽为空，不输出任何水
        if (!JustSinkConfig.infiniteWater()) {
            return;
        }
        switch (JustSinkConfig.PUSH_MODE.get()) {
            case DISABLED -> { /* 已在 serverTick 中处理 */ }
            case UNLIMITED -> pushFluidToNeighbors(Integer.MAX_VALUE);
            case THROTTLED -> {
                if (--pushCooldown <= 0) {
                    pushFluidToNeighbors(JustSinkConfig.PUSH_AMOUNT_MB.get());
                    pushCooldown = JustSinkConfig.PUSH_INTERVAL_TICKS.get();
                }
            }
        }
    }

    /**
     * 向 6 个相邻方向的所有流体容器方块主动输水。
     * <p>
     * 水槽是无限水源，不消耗自身 {@code waterLevel}。
     *
     * @param amount 每个相邻容器最多填充的量（mB）
     */
    private void pushFluidToNeighbors(int amount) {
        if (level == null || amount <= 0) {
            return;
        }
        FluidStack water = new FluidStack(Fluids.WATER, amount);
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(direction);
            // 从邻居面向水槽的那一面查询其流体能力（返回 null 表示无流体容器）
            IFluidHandler neighborHandler = level.getCapability(
                    Capabilities.FluidHandler.BLOCK, neighborPos, direction.getOpposite());
            if (neighborHandler != null) {
                neighborHandler.fill(water.copy(), IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    // ==================== NBT 持久化 ====================

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("WaterLevel", waterLevel);
        // 持久化输水模式开关（重启后保持红石锁存状态）
        tag.putBoolean("Active", active);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.waterLevel = tag.getInt("WaterLevel");
        if (tag.contains("ParticleTimer")) {
            this.particleTimer = tag.getInt("ParticleTimer");
        }
        // 兼容旧存档：缺失时默认关闭输水模式
        this.active = tag.getBoolean("Active");
    }

    // ==================== 网络同步 ====================

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.putInt("ParticleTimer", particleTimer);
        return tag;
    }

    // ==================== IFluidHandler 接口实现 ====================

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        // 关闭无限水时水槽恒为空
        if (!JustSinkConfig.infiniteWater()) {
            return FluidStack.EMPTY;
        }
        if (waterLevel > 0) {
            return new FluidStack(Fluids.WATER, waterLevel);
        }
        return new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME);
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return true;
    }

    @Override
    public int getTankCapacity(int tank) {
        return MAX_WATER_LEVEL;
    }

    /**
     * 向水槽注入流体（垃圾箱功能）。
     * <p>
     * 永远接受全部输入（模拟和执行结果相同），但不增加水量。
     * 水量只能通过手动 Shift+右键 设置。
     */
    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource.isEmpty()) {
            return 0;
        }
        // 不增加水量 —— 水槽是"无底洞"，吞噬流体但水量由手动操作控制
        return resource.getAmount();
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !JustSinkConfig.infiniteWater()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(Fluids.WATER, resource.getAmount());
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        if (maxDrain <= 0 || !JustSinkConfig.infiniteWater()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(Fluids.WATER, maxDrain);
    }
}
