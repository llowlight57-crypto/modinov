package com.example;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class AdminGunItem extends Item {
	private static final int MAX_AMMO = 7;
	private static final int RELOAD_TICKS = 40;

	public AdminGunItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (level instanceof ServerLevel server) {
			int ammo = stack.getOrCreateTag().contains("Ammo") ? stack.getOrCreateTag().getInt("Ammo") : MAX_AMMO;

			if (player.isShiftKeyDown()) {
				if (ammo < MAX_AMMO) {
					reload(level, player, stack);
				}
				return InteractionResultHolder.consume(stack);
			}

			shoot(server, player);
			ammo--;

			if (ammo <= 0) {
				reload(level, player, stack);
			} else {
				stack.getOrCreateTag().putInt("Ammo", ammo);
				player.getCooldowns().addCooldown(this, 5);
				player.displayClientMessage(Component.literal("§6" + ammo + " / " + MAX_AMMO), true);
			}
		}

		return InteractionResultHolder.consume(stack);
	}

	private void reload(Level level, Player player, ItemStack stack) {
		stack.getOrCreateTag().putInt("Ammo", MAX_AMMO);
		player.getCooldowns().addCooldown(this, RELOAD_TICKS);
		player.displayClientMessage(Component.literal("§cПерезарядка..."), true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	private void shoot(ServerLevel level, Player player) {
		Vec3 start = player.getEyePosition();
		Vec3 end = player.pick(100, 1.0F, false).getLocation();
		AABB box = new AABB(start, end).inflate(1.0);

		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, start, end, box,
				e -> e instanceof LivingEntity && e.isAlive(), start.distanceToSqr(end));

		Vec3 boom = end;
		if (hit != null) {
			boom = hit.getEntity().getBoundingBox().getCenter();
			hit.getEntity().kill();
		}

		level.sendParticles(ParticleTypes.EXPLOSION, boom.x, boom.y, boom.z, 3, 0.5, 0.5, 0.5, 0);
		level.sendParticles(ParticleTypes.POOF, boom.x, boom.y, boom.z, 40, 0.5, 0.5, 0.5, 0.15);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5F, 2.0F);
	}
}
