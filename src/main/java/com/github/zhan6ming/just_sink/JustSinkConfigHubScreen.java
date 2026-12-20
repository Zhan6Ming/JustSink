package com.github.zhan6ming.just_sink;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import org.jetbrains.annotations.Nullable;

/**
 * JustSink 配置入口屏。
 * <p>
 * 设计取舍：<b>不继承</b> NeoForge 的内部界面类，只把 {@link ConfigurationScreen}
 * 当作“内置配置界面”在按钮里打开，因此对 NeoForge 内部实现零依赖 —— 升级 NeoForge 时
 * 本类不需要跟着改。
 * <p>
 * 提供三个按钮：
 * <ul>
 *     <li><b>打开配置</b> —— 进入 NeoForge 内置配置界面编辑 4 个配置项</li>
 *     <li><b>重载数据包</b> —— 让 {@code infinite_water} 相关的配方条件重新求值。
 *         单机直接重载集成服务器；联机需要权限等级 2，无权限时按钮置灰</li>
 *     <li><b>完成</b> —— 返回上一层界面</li>
 * </ul>
 */
public class JustSinkConfigHubScreen extends Screen {

    private static final int BUTTON_WIDTH = 200;
    private static final int BUTTON_HEIGHT = 20;
    private static final int SPACING = 8;
    /** 按钮组的垂直偏移（相对屏幕中心）。 */
    private static final int GROUP_OFFSET = 30;
    private static final int TITLE_Y = 24;

    private final ModContainer mod;

    /** 上一层界面（通常是模组列表）；关闭时返回。 */
    @Nullable
    private final Screen parent;

    public JustSinkConfigHubScreen(ModContainer mod, @Nullable Screen parent) {
        super(Component.translatable("just_sink.configuration.title"));
        this.mod = mod;
        this.parent = parent;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int y = this.height / 2 - GROUP_OFFSET;

        // 打开 NeoForge 内置配置界面（以本屏为父级，Done 后可返回）
        this.addRenderableWidget(Button.builder(
                        Component.translatable("just_sink.configuration.open"),
                        button -> Minecraft.getInstance().setScreen(new ConfigurationScreen(this.mod, this)))
                .bounds(centerX - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());

        // 重载数据包（按权限启用/禁用）
        Button reloadButton = Button.builder(
                        Component.translatable("just_sink.configuration.reload"),
                        button -> reload())
                .tooltip(Tooltip.create(Component.translatable("just_sink.configuration.reload.tooltip")))
                .bounds(centerX - BUTTON_WIDTH / 2, y + BUTTON_HEIGHT + SPACING, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build();
        reloadButton.active = canReload();
        this.addRenderableWidget(reloadButton);

        // 返回上一层
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
                .bounds(centerX - BUTTON_WIDTH / 2, y + (BUTTON_HEIGHT + SPACING) * 2, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, TITLE_Y, 0xFFFFFF);
    }

    /**
     * 返回上一层界面。
     * <p>
     * 显式 {@code setScreen(parent)}，与 NeoForge 自己的 {@code ModListScreen} 一致；
     * 不依赖 {@code Screen#onClose()} 的 GUI 层级行为。
     */
    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 是否可执行重载。
     * <ul>
     *     <li>单机：客户端可直接让集成服务器重载数据包</li>
     *     <li>联机：{@code /reload} 需要权限等级 2（与原版 ReloadCommand 一致），
     *         客户端通过 {@code LocalPlayer#getPermissionLevel()} 获知自己的等级</li>
     * </ul>
     */
    private static boolean canReload() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.hasSingleplayerServer()) {
            return true;
        }
        return minecraft.player != null && minecraft.player.getPermissionLevel() >= 2;
    }

    /** 重载数据包，使配置相关的配方立即生效。 */
    private static void reload() {
        Minecraft minecraft = Minecraft.getInstance();

        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            // 单机：直接在服务器线程上重载数据包
            server.execute(() -> server.reloadResources(server.getPackRepository().getSelectedIds()));
        } else if (minecraft.player != null) {
            // 联机：交给服务器执行 /reload（需权限，按钮已按权限禁用）
            minecraft.player.connection.sendCommand("reload");
        }
    }
}
