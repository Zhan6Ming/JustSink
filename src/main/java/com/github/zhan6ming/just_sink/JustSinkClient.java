package com.github.zhan6ming.just_sink;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * 客户端专用模组入口：注册配置入口屏。
 * <p>
 * 同一个 modId 允许存在多个 {@code @Mod} 类（一个通用 + 一个客户端专用），
 * 把客户端类隔离在此，避免服务端加载 {@code net.minecraft.client.*}。
 * <p>
 * 配置界面用自建的 {@link JustSinkConfigHubScreen}（内含「打开配置」与「重载数据包」），
 * 不继承 NeoForge 内部界面类，避免与内部实现耦合。
 */
@Mod(value = JustSink.MODID, dist = Dist.CLIENT)
public class JustSinkClient {

    public JustSinkClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new JustSinkConfigHubScreen(mod, parent));
    }
}
