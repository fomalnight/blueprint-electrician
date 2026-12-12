package com.eequickwire.client;

import com.eequickwire.AbstractStringerItem;
import com.eequickwire.QuickWire;
import com.george_vi.electroenergetics.CEEDataComponents;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws a small box around the node the player has selected with a stringer tool.
 */
@EventBusSubscriber(modid = QuickWire.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public final class QWClient {

    private QWClient() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        ItemStack stack = minecraft.player.getMainHandItem();
        if (!(stack.getItem() instanceof AbstractStringerItem)) {
            return;
        }
        InWorldNode node = stack.get(CEEDataComponents.SELECTED_NODE);
        if (node == null) {
            return;
        }
        Vec3 nodePos = node.getPosition(minecraft.level);
        if (nodePos == null) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);

        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(poseStack, consumer, AABB.ofSize(nodePos, 0.35, 0.35, 0.35),
                0.35F, 0.85F, 1.0F, 1.0F);
        buffers.endBatch(RenderType.lines());

        poseStack.popPose();
    }
}
