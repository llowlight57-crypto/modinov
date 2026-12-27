package com.example;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class GravityGunItem extends Item {
	private static class Throw {
		Entity entity;
		int age;
	}

	private final Map<UUID, Throw> thrown = new HashMap<>();

	public GravityGunItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (level instanceof ServerLevel server) {
			Entity held = getHeld(server, stack);

			if (held != null) {
				release(stack, held);
				if (!player.isShiftKeyDown()) {
					held.setDeltaMovement(player.getLookAngle().scale(2.5));
					held.hurtMarked = true;
					Throw t = new Throw();
					t.entity = held;
					thrown.put(player.getUUID(), t);
				}
			} else {
				grab(server, player, stack);
			}
		}

		return InteractionResultHolder.consume(stack);
	}

	private void grab(ServerLevel level, Player player, ItemStack stack) {
		Vec3 start = player.getEyePosition();
		HitResult block = player.pick(30, 1.0F, false);
		Vec3 end = block.getLocation();

		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, start, end,
				new AABB(start, end).inflate(1.0),
				e -> !(e instanceof Player) && e.isAlive(), start.distanceToSqr(end));

		Entity target = null;
		if (hit != null) {
			target = hit.getEntity();
		} else if (block instanceof BlockHitResult blockHit && block.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = blockHit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (!state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0) {
				target = FallingBlockEntity.fall(level, pos, state);
			}
		}

		if (target != null) {
			target.setNoGravity(true);
			stack.getOrCreateTag().putInt("Held", target.getId());
		}
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity owner, int slot, boolean selected) {
		if (!(level instanceof ServerLevel server) || !(owner instanceof Player player)) {
			return;
		}
		checkThrown(server, player);

		Entity held = getHeld(server, stack);
		if (held == null) {
			return;
		}
		if (!selected) {
			release(stack, held);
			return;
		}
		Vec3 target = player.getEyePosition().add(player.getLookAngle().scale(3.5))
				.subtract(0, held.getBbHeight() / 2, 0);
		held.setDeltaMovement(target.subtract(held.position()).scale(0.5));
		held.hurtMarked = true;
		held.fallDistance = 0;
		server.sendParticles(new DustParticleOptions(new Vector3f(1.0F, 0.55F, 0.05F), 1.2F),
				held.getX(), held.getY() + held.getBbHeight() / 2, held.getZ(), 6,
				held.getBbWidth() / 2, held.getBbHeight() / 2, held.getBbWidth() / 2, 0);
	}

	private void checkThrown(ServerLevel level, Player player) {
		Throw t = thrown.get(player.getUUID());
		if (t == null) {
			return;
		}
		Entity e = t.entity;
		t.age++;

		LivingEntity victim = level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(0.6),
				v -> v != e && v != player && v.isAlive()).stream().findFirst().orElse(null);
		boolean landed = t.age > 2 && (e.onGround() || e.horizontalCollision || !e.isAlive());

		if (victim == null && !landed) {
			if (t.age > 100) {
				thrown.remove(player.getUUID());
			}
			return;
		}
		thrown.remove(player.getUUID());

		if (e instanceof FallingBlockEntity falling && falling.getBlockState().is(Blocks.TNT)) {
			BlockPos pos = e.blockPosition();
			if (level.getBlockState(pos).is(Blocks.TNT)) {
				level.removeBlock(pos, false);
			}
			e.discard();
			if (victim != null) {
				victim.kill();
			}
			level.explode(null, e.getX(), e.getY(), e.getZ(), 4.0F, Level.ExplosionInteraction.TNT);
		} else if (victim != null) {
			victim.hurt(player.damageSources().playerAttack(player), 10.0F);
			if (e instanceof LivingEntity living) {
				living.hurt(player.damageSources().playerAttack(player), 5.0F);
			}
		}
	}

	private Entity getHeld(ServerLevel level, ItemStack stack) {
		if (!stack.hasTag() || !stack.getTag().contains("Held")) {
			return null;
		}
		Entity entity = level.getEntity(stack.getTag().getInt("Held"));
		return entity != null && entity.isAlive() ? entity : null;
	}

	private void release(ItemStack stack, Entity held) {
		held.setNoGravity(false);
		stack.removeTagKey("Held");
	}
}
