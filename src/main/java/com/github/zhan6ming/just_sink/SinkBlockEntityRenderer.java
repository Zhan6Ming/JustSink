package com.github.zhan6ming.just_sink;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * 水槽液面渲染器。
 * <p>
 * 只渲染水的<b>上表面</b>（单个 quad），其余 5 面全部剔除，以降低顶点数、填充率
 * 与 translucent 排序开销。
 * <p>
 * 内腔范围（基于模型几何）：
 * <ul>
 *     <li>x: 2/16 ~ 14/16（左右壁厚各 2 像素）</li>
 *     <li>z: 4/16 ~ 14/16（后壁厚 4 像素，前壁厚 2 像素）</li>
 *     <li>y: 盆底 10/16，满水液面 13/16</li>
 * </ul>
 */
public class SinkBlockEntityRenderer implements BlockEntityRenderer<SinkBlockEntity> {

    private static final ResourceLocation WATER_STILL =
            ResourceLocation.fromNamespaceAndPath("minecraft", "block/water_still");

    /** 内腔水平范围（单位：方块，0~1）。 */
    private static final float X_MIN = 2f / 16f;
    private static final float X_MAX = 14f / 16f;
    private static final float Z_MIN = 4f / 16f;
    private static final float Z_MAX = 14f / 16f;

    /** 液面高度范围（盆底 ~ 满水）。 */
    private static final float Y_BASE = 10f / 16f;
    private static final float Y_TOP = 13f / 16f;

    /** 水颜色（浅蓝，半透明）。 */
    private static final float R = 0.2f;
    private static final float G = 0.4f;
    private static final float B = 0.9f;
    private static final float A = 0.7f;

    public SinkBlockEntityRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SinkBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {

        float percent = blockEntity.getWaterLevelPercent();
        if (percent <= 0f) {
            return;
        }

        float yMax = Y_BASE + (Y_TOP - Y_BASE) * percent;

        // 相机在水面下方时只能看到背面，直接跳过（省一次顶点提交）
        double cameraY = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y;
        if (cameraY < blockEntity.getBlockPos().getY() + yMax) {
            return;
        }

        // 水纹理 Sprite
        TextureAtlasSprite waterSprite = Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(WATER_STILL);
        float u0 = waterSprite.getU0();
        float u1 = waterSprite.getU1();
        float v0 = waterSprite.getV0();
        float v1 = waterSprite.getV1();

        // 绕方块中心旋转到实际朝向（模型默认 SOUTH）
        Direction facing = blockEntity.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        float yRot = switch (facing) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> 270f;
            default -> 0f;
        };

        poseStack.pushPose();
        poseStack.translate(0.5f, 0f, 0.5f);
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-yRot));
        poseStack.translate(-0.5f, 0f, -0.5f);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.translucent());

        // 仅上表面
        PoseStack.Pose pose = poseStack.last();
        topVertex(consumer, pose, X_MIN, yMax, Z_MIN, u0, v0, packedLight, packedOverlay);
        topVertex(consumer, pose, X_MIN, yMax, Z_MAX, u0, v1, packedLight, packedOverlay);
        topVertex(consumer, pose, X_MAX, yMax, Z_MAX, u1, v1, packedLight, packedOverlay);
        topVertex(consumer, pose, X_MAX, yMax, Z_MIN, u1, v0, packedLight, packedOverlay);

        poseStack.popPose();
    }

    /** 写入上表面的一个顶点（法线固定为上）。 */
    private static void topVertex(VertexConsumer consumer, PoseStack.Pose pose,
                                  float x, float y, float z, float u, float v,
                                  int packedLight, int packedOverlay) {
        consumer.addVertex(pose.pose(), x, y, z)
                .setColor(R, G, B, A)
                .setUv(u, v)
                .setUv2(packedLight & 0xFFFF, packedLight >> 16 & 0xFFFF)
                .setOverlay(packedOverlay)
                .setNormal(pose, 0f, 1f, 0f);
    }
}
