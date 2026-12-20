package com.github.zhan6ming.just_sink;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;

/**
 * 水槽的游戏总线事件处理。
 * <p>
 * 通过 {@link EventBusSubscriber} 自动注册到 {@link NeoForge#EVENT_BUS}（默认 {@code Bus.GAME}），
 * 因此处理器必须是 {@code static}。
 * <p>
 * 职责：
 * <ul>
 *     <li>扳手右键 —— 旋转朝向；Shift+扳手右键 —— 拆取方块</li>
 *     <li>空手 Shift+右键 —— 加满水 / 放空水</li>
 *     <li>服务器启动日志</li>
 * </ul>
 */
@EventBusSubscriber(modid = JustSink.MODID)
public final class SinkEvents {

    private static final Logger LOGGER = LogUtils.getLogger();

    private SinkEvents() {}

    /** 服务器启动日志 */
    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("JustSink 服务器启动！");
    }

    /**
     * 水槽的右键交互：
     * <ul>
     *     <li>手持扳手：Shift = 拆取，普通 = 顺时针旋转</li>
     *     <li>空手 + Shift：加满水 / 放空水</li>
     * </ul>
     * <p>
     * 使用 {@link EventPriority#HIGH} 在交互链的最早阶段拦截，这样即使扳手物品自身有
     * {@code useOn()} 处理器（如 Create 扳手），也能先处理方块交互。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);

        // 仅处理水槽方块
        if (!(state.getBlock() instanceof SinkBlock)) {
            return;
        }

        // 仅处理主手
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }

        // 通过 c:tools/wrench 通用标签检测扳手物品。
        // 说明：NeoForge 官方 javadoc 建议用 ItemAbilities 判定工具行为而非该标签；
        // 但自定义 ItemAbility 需要其它模组主动注册才能跨模组生效（Create / AE2 等不会注册
        // 本模组的私有 ability），所以跨模组兼容目前只能依赖这个标签。此处为有意为之。
        if (stack.is(Tags.Items.TOOLS_WRENCH)) {
            if (player.isSecondaryUseActive()) {
                // === Shift+扳手右键：拆取水槽 ===
                if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
                    // 发 BreakEvent 供防破坏/领地等模组拦截
                    BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(level, pos, state, player);
                    NeoForge.EVENT_BUS.post(breakEvent);
                    if (breakEvent.isCanceled()) {
                        event.setCanceled(true);
                        event.setCancellationResult(InteractionResult.sidedSuccess(false));
                        return;
                    }
                    // 遵守战利品表掉落，自动放入背包（满则掉落在地）
                    // 创造模式不出物品（与 Create 的 onSneakWrenched 一致）
                    if (!player.isCreative()) {
                        Block.getDrops(state, serverLevel, pos, level.getBlockEntity(pos), player, stack)
                                .forEach(itemStack -> player.getInventory().placeItemBackInInventory(itemStack));
                    }
                    state.spawnAfterBreak(serverLevel, pos, ItemStack.EMPTY, true);
                    // destroyBlock 内部会 levelEvent(2001) 播放方块自身的破坏音，无需再手动播放
                    level.destroyBlock(pos, false);
                }
            } else {
                // === 普通扳手右键：旋转水槽朝向 ===
                if (!level.isClientSide) {
                    Direction current = state.getValue(SinkBlock.FACING);
                    // 顺时针旋转：SOUTH → WEST → NORTH → EAST → SOUTH
                    Direction next = current.getClockWise();
                    level.setBlock(pos, state.setValue(SinkBlock.FACING, next), 3);
                    level.playSound(null, pos, ModRegistries.SINK_ROTATE.get(),
                            SoundSource.BLOCKS, 1.0F, 1.0F);
                }
            }
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        } else if (player.isSecondaryUseActive() && stack.isEmpty()) {
            // === 空手 Shift+右键：加满水 / 放空水 ===
            // 关闭无限水时水槽恒为空且不产水，禁用加水交互
            if (!JustSinkConfig.infiniteWater()) {
                return;
            }
            if (!(level.getBlockEntity(pos) instanceof SinkBlockEntity sinkEntity)) {
                return;
            }

            int waterLevel = sinkEntity.getWaterLevel();
            if (waterLevel < SinkBlockEntity.MAX_WATER_LEVEL) {
                // 水未满 → 加满水
                if (!level.isClientSide) {
                    sinkEntity.setWaterLevel(SinkBlockEntity.MAX_WATER_LEVEL);
                }
                level.playSound(player, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            } else if (waterLevel > 0) {
                // 水已满 → 放空至 0（液面消失）
                if (!level.isClientSide) {
                    sinkEntity.setWaterLevel(0);
                }
                level.playSound(player, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
            } else {
                // 已经是空的：无事可做，不拦截事件（避免“挥手但无任何反馈”）
                return;
            }

            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        }
    }
}
