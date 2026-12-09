package dev.strangequark.stashlight.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.strangequark.stashlight.Stashlight;
import dev.strangequark.stashlight.mixin.RenderTypeInvoker;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

public class HighlightRenderLayer {

    private static final DepthStencilState XRAY_DEPTH_STATE = new DepthStencilState(CompareOp.ALWAYS_PASS, false);

    public static final RenderPipeline XRAY_PIPELINE =
            RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(Stashlight.MOD_ID, "xray"))
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withVertexShader("core/position_color")
                    .withFragmentShader("core/position_color")
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                    .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withDepthStencilState(XRAY_DEPTH_STATE)
                    .build();

    public static final RenderType XRAY_LAYER = RenderTypeInvoker.create(
            "chestfinder_xray",
            RenderSetup.nonOitBuilder(XRAY_PIPELINE).createRenderSetup()
    );
}
