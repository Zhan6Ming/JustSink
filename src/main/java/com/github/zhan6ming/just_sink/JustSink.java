package com.github.zhan6ming.just_sink;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.slf4j.Logger;

/**
 * JustSink 模组主类 —— 只负责初始化与注册，不含游戏逻辑。
 * <p>
 * 职责划分：
 * <ul>
 *     <li>{@link ModRegistries} —— 全部延迟注册器与注册项</li>
 *     <li>{@link ModCapabilities} —— 流体 Capability 注册</li>
 *     <li>{@link JustSinkConfig} / {@link JustSinkClient} —— 配置与配置界面</li>
 *     <li>{@link SinkEvents} —— 游戏总线事件（经 {@code @EventBusSubscriber} 自动注册）</li>
 * </ul>
 */
@Mod(JustSink.MODID)
public class JustSink {

    /** 模组命名空间 ID，所有注册名都以此为前缀 */
    public static final String MODID = "just_sink";

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 模组构造函数 —— 由 NeoForge 自动调用。
     * FML 会自动注入 {@link IEventBus} 与 {@link ModContainer}。
     */
    public JustSink(IEventBus modEventBus, ModContainer modContainer) {
        // 通用生命周期回调
        modEventBus.addListener(this::commonSetup);

        // 配置（COMMON：既改文件也可在游戏内配置界面修改）
        modContainer.registerConfig(ModConfig.Type.COMMON, JustSinkConfig.SPEC);

        // 流体 Capability（RegisterCapabilitiesEvent 在所有注册完成后触发）
        modEventBus.addListener(ModCapabilities::registerCapabilities);

        // 客户端方块实体渲染器
        modEventBus.addListener(this::registerRenderers);

        // 绑定全部 DeferredRegister
        ModRegistries.register(modEventBus);
    }

    /** 通用设置阶段回调 */
    private void commonSetup(final FMLCommonSetupEvent event) {
        LOGGER.info("JustSink 模组通用设置完成！");
    }

    /** 注册客户端渲染器（仅客户端会触发） */
    private void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModRegistries.SINK_BLOCK_ENTITY.get(), SinkBlockEntityRenderer::new);
    }
}
