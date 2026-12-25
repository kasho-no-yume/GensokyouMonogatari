package com.bitsson.gensokyou.client.renderer;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;

/** 八方归元：写入深度的玉核遮住背面汇流束，外层流云只混色。 */
public final class SpiritOrbRenderTypes extends RenderStateShard {
    public static ShaderInstance spiritOrbShader;
    public static ShaderInstance spiritCoreShader;
    public static Uniform timeUniform;
    public static Uniform fillUniform;
    public static Uniform densityUniform;
    public static Uniform coreTimeUniform;

    public static final RenderType ORB = RenderType.create("gensokyou_spirit_orb",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.QUADS, 4096, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> spiritOrbShader))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType CORE = RenderType.create("gensokyou_spirit_core",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.QUADS, 4096, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> spiritCoreShader))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setCullState(CULL)
                    .createCompositeState(false));

    private SpiritOrbRenderTypes() {
        super("gensokyou_orb_shard_stub", () -> {}, () -> {});
    }
}
