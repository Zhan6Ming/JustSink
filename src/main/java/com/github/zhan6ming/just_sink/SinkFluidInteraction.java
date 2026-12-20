package com.github.zhan6ming.just_sink;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import org.jetbrains.annotations.Nullable;

/**
 * 手持物品与水槽的流体交互。
 * <p>
 * 两条路径：
 * <ol>
 *     <li><b>玻璃瓶</b> —— 硬编码为水瓶：玻璃瓶没有 {@link IFluidHandlerItem}，
 *         且水瓶需要 {@link DataComponents#POTION_CONTENTS} 数据组件</li>
 *     <li><b>通用流体容器</b> —— 参考 Mekanism 的 {@code FluidUtils.handleTankInteraction()}，
 *         通过 {@link IFluidHandlerItem} Capability 自动兼容原版桶、模组容器等</li>
 * </ol>
 * 通用容器流程：先尝试把容器里的流体倒入水槽（垃圾桶），否则从水槽装水到容器（无限水源）。
 */
public final class SinkFluidInteraction {

    private SinkFluidInteraction() {}

    /**
     * 手持物品右键水槽的入口。
     *
     * @param sink 水槽方块实体；理论上不会为 null（方块自带实体），仅为防御
     * @return 本次交互结果；{@code PASS_TO_DEFAULT_BLOCK_INTERACTION} 表示未处理
     */
    public static ItemInteractionResult handle(ItemStack stack, Level level, BlockPos pos,
                                               Player player, InteractionHand hand,
                                               @Nullable SinkBlockEntity sink) {
        // ===== 路径 1：玻璃瓶 → 水瓶 =====
        if (stack.is(Items.GLASS_BOTTLE)) {
            return fillGlassBottle(stack, level, pos, player, hand);
        }

        // ===== 路径 2：通用流体容器 =====
        if (sink == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return handleContainer(stack, level, pos, player, hand, sink);
    }

    /** 空玻璃瓶 → 水瓶（关闭无限水时装不出水）。 */
    private static ItemInteractionResult fillGlassBottle(ItemStack stack, Level level, BlockPos pos,
                                                         Player player, InteractionHand hand) {
        if (!JustSinkConfig.infiniteWater()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ItemStack waterBottle = new ItemStack(Items.POTION);
        waterBottle.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER));
        player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, waterBottle));
        level.playSound(player, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 通用流体容器（桶 / 模组容器）的双向交互。 */
    private static ItemInteractionResult handleContainer(ItemStack stack, Level level, BlockPos pos,
                                                         Player player, InteractionHand hand,
                                                         SinkBlockEntity sinkEntity) {
        ItemStack copyStack = stack.copyWithCount(1);
        IFluidHandlerItem handlerItem = copyStack.getCapability(Capabilities.FluidHandler.ITEM);
        if (handlerItem == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        boolean isCreative = player.getAbilities().instabuild;

        // ===== 步骤 1：尝试从容器 drain 流体（容器 → 水槽，垃圾桶功能）=====
        FluidStack fluidInItem = handlerItem.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
        if (!fluidInItem.isEmpty()) {
            FluidStack drained = handlerItem.drain(fluidInItem.getAmount(),
                    isCreative ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE);
            if (!drained.isEmpty()) {
                // 水槽吞噬流体
                sinkEntity.fill(drained, IFluidHandler.FluidAction.EXECUTE);

                if (!isCreative) {
                    replaceItemInHand(player, hand, stack, handlerItem.getContainer());
                }

                // 根据流体类型播放倒出音效
                level.playSound(player, pos, getFluidEmptySound(drained.getFluid()), SoundSource.BLOCKS, 1.0F, 1.0F);
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }

        // ===== 步骤 2：尝试从水槽装水（水槽 → 容器，无限水源功能）=====
        // 关闭无限水时水槽为空，不出水（步骤 1 的垃圾桶输入仍然有效）
        if (!JustSinkConfig.infiniteWater()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        FluidStack waterToFill = new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME);
        int filled = handlerItem.fill(waterToFill,
                isCreative ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE);
        if (filled > 0) {
            if (!isCreative) {
                replaceItemInHand(player, hand, stack, handlerItem.getContainer());
            }

            // 根据容器中最终的流体类型播放装水音效
            FluidStack resultFluid = handlerItem.getFluidInTank(0);
            if (!resultFluid.isEmpty()) {
                level.playSound(player, pos, getFluidFillSound(resultFluid.getFluid()), SoundSource.BLOCKS, 1.0F, 1.0F);
            } else {
                level.playSound(player, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * 将容器物品放回玩家手中或背包。
     * <ul>
     *     <li>手中只有 1 个：直接替换</li>
     *     <li>手中有多个：缩减数量，容器放入背包（满则掉落）</li>
     * </ul>
     */
    private static void replaceItemInHand(Player player, InteractionHand hand, ItemStack original, ItemStack container) {
        if (original.getCount() == 1) {
            player.setItemInHand(hand, container);
        } else {
            original.shrink(1);
            if (!player.getInventory().add(container)) {
                player.drop(container, false, true);
            }
        }
    }

    /** 根据流体类型获取倒出音效。 */
    private static SoundEvent getFluidEmptySound(Fluid fluid) {
        if (fluid == Fluids.LAVA) {
            return SoundEvents.BUCKET_EMPTY_LAVA;
        }
        return SoundEvents.BUCKET_EMPTY;
    }

    /** 根据流体类型获取装入音效。 */
    private static SoundEvent getFluidFillSound(Fluid fluid) {
        if (fluid == Fluids.LAVA) {
            return SoundEvents.BUCKET_FILL_LAVA;
        }
        return SoundEvents.BUCKET_FILL;
    }
}
