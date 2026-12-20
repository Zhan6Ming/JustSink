package com.github.zhan6ming.just_sink;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 水龙头的滴水 / 盆底溅水粒子。
 * <p>
 * 仅由客户端调用（见 {@link SinkBlock#getTicker}），但只使用通用类，服务端不会加载。
 */
public final class SinkParticles {

    /** 出水口水平位置（默认 SOUTH 朝向，归一化到 0~1）。 */
    private static final double FAUCET_X = 10.22 / 16.0;
    private static final double FAUCET_Z = 6.7 / 16.0;

    /** 出水口高度（相对方块底部）。 */
    private static final double FAUCET_Y = 0.9;

    /** 水滴的水平随机抖动幅度。 */
    private static final double DRIP_SPREAD = 0.06;

    private SinkParticles() {}

    /**
     * 在出水口生成下落水滴，并在盆底按概率生成两种强度的溅水。
     * <p>
     * 出水口位置会根据方块朝向绕 Y 轴旋转。
     */
    public static void spawnFaucetDrip(Level level, BlockPos pos, BlockState state) {
        RandomSource random = level.random;
        Direction facing = state.getValue(SinkBlock.FACING);

        // 根据朝向旋转出水口位置
        double rx, rz;
        switch (facing) {
            case SOUTH -> { rx = FAUCET_X; rz = FAUCET_Z; }
            case WEST -> { rx = 1.0 - FAUCET_Z; rz = FAUCET_X; }
            case NORTH -> { rx = 1.0 - FAUCET_X; rz = 1.0 - FAUCET_Z; }
            case EAST -> { rx = FAUCET_Z; rz = 1.0 - FAUCET_X; }
            default -> { rx = FAUCET_X; rz = FAUCET_Z; }
        }

        // 水滴（从出水口落下）
        level.addParticle(ParticleTypes.FALLING_WATER,
                pos.getX() + rx + (random.nextFloat() - 0.5) * DRIP_SPREAD,
                pos.getY() + FAUCET_Y,
                pos.getZ() + rz + (random.nextFloat() - 0.5) * DRIP_SPREAD,
                0, -0.2, 0);

        // 盆底溅水（两种强度，各自独立概率）
        spawnSplash(level, pos, random, 0.3f, 0.05, 0.01, 0.0);
        spawnSplash(level, pos, random, 0.25f, 0.10, 0.02, 0.05);
    }

    /**
     * 在盆底随机位置生成一次溅水粒子。
     *
     * @param chance  触发概率
     * @param yOffset 相对方块底部的生成高度
     * @param ySpeed  竖直初速度
     * @param xzSpeed 水平初速度幅度（0 表示无横向初速度）
     */
    private static void spawnSplash(Level level, BlockPos pos, RandomSource random,
                                    float chance, double yOffset, double ySpeed, double xzSpeed) {
        if (random.nextFloat() >= chance) {
            return;
        }
        double vx = xzSpeed == 0.0 ? 0.0 : (random.nextFloat() - 0.5) * xzSpeed;
        double vz = xzSpeed == 0.0 ? 0.0 : (random.nextFloat() - 0.5) * xzSpeed;
        level.addParticle(ParticleTypes.SPLASH,
                pos.getX() + 0.2 + random.nextFloat() * 0.6,
                pos.getY() + yOffset,
                pos.getZ() + 0.4 + random.nextFloat() * 0.6,
                vx, ySpeed, vz);
    }
}
