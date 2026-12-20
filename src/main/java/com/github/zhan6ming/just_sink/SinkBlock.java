package com.github.zhan6ming.just_sink;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 水槽方块 —— 实现 {@link EntityBlock} 以挂载 {@link SinkBlockEntity}。
 * <p>
 * 本类只负责方块定义本身（状态、形状、放置、ticker 与交互分发），其余逻辑按职责拆分：
 * <ul>
 *     <li>{@link SinkShapes} —— 各朝向的碰撞箱</li>
 *     <li>{@link SinkParticles} —— 水龙头滴水 / 盆底溅水粒子</li>
 *     <li>{@link SinkFluidInteraction} —— 手持物品的流体交互（玻璃瓶、桶、模组容器）</li>
 *     <li>{@link SinkBlockEntity} —— 流体能力与红石主动输水</li>
 *     <li>{@link SinkEvents} —— 扳手旋转 / 拆取、空手加放水（游戏总线事件）</li>
 * </ul>
 */
public class SinkBlock extends HorizontalDirectionalBlock implements EntityBlock {

    public SinkBlock(Properties properties) {
        super(properties);
        // 默认朝向 north（blockstate 中对应 y=180）
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return ModRegistries.SINK_CODEC.get();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 面向玩家（水平朝向取反）
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SinkShapes.get(state.getValue(FACING));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SinkBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        // 只为本方块的实体类型提供 ticker
        if (type != ModRegistries.SINK_BLOCK_ENTITY.get()) {
            return null;
        }
        // 服务端和客户端都需要 tick：服务端处理红石/输水逻辑，客户端驱动液面动画
        return (lvl, pos, st, be) -> {
            if (be instanceof SinkBlockEntity sinkEntity) {
                sinkEntity.tick();

                // 客户端：粒子计时器 > 0（红石触发瞬间 / 加满水瞬间）时喷水
                // 不做持续喷水，避免粒子效果过多造成卡顿
                if (lvl.isClientSide && sinkEntity.getParticleTimer() > 0) {
                    SinkParticles.spawnFaucetDrip(lvl, pos, st);
                }
            }
        };
    }

    /**
     * 玩家手持物品右键方块：统一交给 {@link SinkFluidInteraction} 处理。
     * <p>
     * 注意：Shift+右键加满水由 {@link SinkEvents} 在游戏总线上处理 —— 潜行持物时
     * {@code Block#useItemOn} 不会被调用，故此处不重复实现。
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        SinkBlockEntity sink = level.getBlockEntity(pos) instanceof SinkBlockEntity be ? be : null;
        return SinkFluidInteraction.handle(stack, level, pos, player, hand, sink);
    }
}
