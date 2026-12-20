package com.github.zhan6ming.just_sink;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 水槽各朝向的碰撞箱。
 * <p>
 * 以默认 SOUTH 朝向为基准按模型实体元素逐盒定义（不含装饰性水龙头），
 * 其余朝向由该形状绕方块中心 Y 轴旋转得到。
 * <p>
 * 旋转角度约定：0° = south，90° = west，180° = north，270° = east。
 */
public final class SinkShapes {

    /** 默认（SOUTH）朝向的碰撞箱。 */
    private static final VoxelShape SOUTH = Shapes.or(
            Block.box(0, 0, 0, 2, 14, 16),    // 左壁
            Block.box(14, 0, 0, 16, 14, 16),  // 右壁
            Block.box(2, 0, 0, 14, 14, 4),    // 后壁
            Block.box(2, 0, 14, 14, 14, 16),  // 前壁
            Block.box(2, 0, 4, 14, 10, 14)    // 盆底
    );

    /** 朝向 → 碰撞箱。 */
    private static final Map<Direction, VoxelShape> BY_FACING = Map.of(
            Direction.SOUTH, SOUTH,
            Direction.WEST, rotate(SOUTH, 1),
            Direction.NORTH, rotate(SOUTH, 2),
            Direction.EAST, rotate(SOUTH, 3)
    );

    private SinkShapes() {}

    /** @return 指定朝向的碰撞箱 */
    public static VoxelShape get(Direction facing) {
        return BY_FACING.getOrDefault(facing, SOUTH);
    }

    /**
     * 将一个 VoxelShape 绕方块中心（8,8）顺时针旋转。
     *
     * @param steps 顺时针步数：1 = 90°，2 = 180°，3 = 270°
     */
    private static VoxelShape rotate(VoxelShape shape, int steps) {
        if (steps == 0) {
            return shape;
        }
        VoxelShape result = Shapes.empty();
        for (AABB box : shape.toAabbs()) {
            double x1 = box.minX * 16, z1 = box.minZ * 16;
            double x2 = box.maxX * 16, z2 = box.maxZ * 16;
            for (int i = 0; i < steps; i++) {
                double nx1 = 16 - z2, nz1 = x1;
                double nx2 = 16 - z1, nz2 = x2;
                x1 = nx1;
                z1 = nz1;
                x2 = nx2;
                z2 = nz2;
            }
            result = Shapes.or(result, Block.box(x1, box.minY * 16, z1, x2, box.maxY * 16, z2));
        }
        return result;
    }
}
