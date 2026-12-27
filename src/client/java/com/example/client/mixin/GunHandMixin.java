package com.example.client.mixin;

import com.example.AdminGunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class GunHandMixin {
	@Shadow
	private void renderPlayerArm(PoseStack pose, MultiBufferSource buffer, int light,
			float equip, float swing, HumanoidArm arm) {
	}

	@Shadow
	public abstract void renderItem(net.minecraft.world.entity.LivingEntity entity, ItemStack stack,
			ItemDisplayContext context, boolean leftHand, PoseStack pose, MultiBufferSource buffer, int light);

	@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
	private void modid$gunHands(AbstractClientPlayer player, float partialTicks, float pitch,
			InteractionHand hand, float swing, ItemStack stack, float equip,
			PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
		if (!(player.getMainHandItem().getItem() instanceof AdminGunItem gun) || player.isInvisible()) {
			return;
		}
		ci.cancel();
		if (hand != InteractionHand.MAIN_HAND) {
			return;
		}

		float kick = player.getCooldowns().getCooldownPercent(gun, partialTicks);

		pose.pushPose();
		pose.translate(0.0F, -0.6F * equip - 0.12F * kick, 0.08F * kick);

		modid$arm(pose, buffer, light, HumanoidArm.RIGHT, 0.40F, -0.45F, -0.71F, 30.0F, -0.69F);
		modid$arm(pose, buffer, light, HumanoidArm.LEFT, 0.32F, -0.49F, -0.73F, -60.0F, 0.69F);

		pose.pushPose();
		pose.translate(0.28F, -0.52F, -0.876F);
		this.renderItem(player, stack, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, false, pose, buffer, light);
		pose.popPose();

		pose.popPose();
	}

	private void modid$arm(PoseStack pose, MultiBufferSource buffer, int light, HumanoidArm arm,
			float x, float y, float z, float angle, float backX) {
		pose.pushPose();
		pose.translate(x, y, z);
		pose.mulPose(Axis.YP.rotationDegrees(angle));
		pose.translate(backX, 0.54F, 1.04F);
		this.renderPlayerArm(pose, buffer, light, 0.0F, 0.0F, arm);
		pose.popPose();
	}
}
