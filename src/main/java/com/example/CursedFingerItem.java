package com.example;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class CursedFingerItem extends Item {
	private static final double LENGTH = 12; // половина длины разреза
	private static final double DEPTH = 40; // дальность

	private static class Cut {
		Vec3 eye;
		Vec3 look;
		Vec3[] lines;
		int ticks = 10;
	}

	private final Map<UUID, Cut> cuts = new HashMap<>();

	public CursedFingerItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (level instanceof ServerLevel server) {
			Cut cut = new Cut();
			cut.eye = player.getEyePosition();
			cut.look = player.getLookAngle();
			Vec3 right = cut.look.cross(new Vec3(0, 1, 0));
			right = right.lengthSqr() < 0.001 ? new Vec3(1, 0, 0) : right.normalize();
			Vec3 up = right.cross(cut.look);
			Vec3 first = right.add(up).normalize();
			boolean cross = player.isShiftKeyDown();
			cut.lines = cross ? new Vec3[] { first, right.subtract(up).normalize() } : new Vec3[] { first };
			cuts.put(player.getUUID(), cut);

			drawLines(server, cut);
			player.getCooldowns().addCooldown(this, cross ? 160 : 40);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.5F, 0.5F);
		}

		return InteractionResultHolder.consume(stack);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity owner, int slot, boolean selected) {
		if (!(level instanceof ServerLevel server) || !(owner instanceof Player player)) {
			return;
		}
		Cut cut = cuts.get(player.getUUID());
		if (cut == null) {
			return;
		}
		if (--cut.ticks > 0) {
			drawLines(server, cut);
			return;
		}
		cuts.remove(player.getUUID());
		slash(server, player, cut);
	}

	private void drawLines(ServerLevel level, Cut cut) {
		Vec3 center = cut.eye.add(cut.look.scale(8));
		DustParticleOptions red = new DustParticleOptions(new Vector3f(0.9F, 0.0F, 0.05F), 1.5F);
		DustParticleOptions black = new DustParticleOptions(new Vector3f(0.02F, 0.0F, 0.0F), 1.0F);
		for (Vec3 line : cut.lines) {
			for (double s = -7; s <= 7; s += 0.25) {
				Vec3 p = center.add(line.scale(s));
				level.sendParticles(red, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
				level.sendParticles(black, p.x, p.y, p.z, 1, 0, 0, 0, 0);
			}
		}
	}

	private void slash(ServerLevel level, Player player, Cut cut) {
		int removed = 0;
		for (Vec3 line : cut.lines) {
			for (double d = 3; d <= DEPTH; d += 0.5) {
				for (double s = -LENGTH; s <= LENGTH; s += 0.5) {
					Vec3 p = cut.eye.add(cut.look.scale(d)).add(line.scale(s));
					BlockPos pos = BlockPos.containing(p);
					BlockState state = level.getBlockState(pos);
					if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) {
						continue;
					}
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
					if (removed++ % 20 == 0) {
						level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
								p.x, p.y, p.z, 12, 0.3, 0.3, 0.3, 0.1);
						level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 2, 0.3, 0.3, 0.3, 0.02);
					}
				}
			}
			hurt(level, player, cut, line);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.6F);
	}

	private void hurt(ServerLevel level, Player player, Cut cut, Vec3 line) {
		Vec3 normal = cut.look.cross(line).normalize();
		AABB area = new AABB(cut.eye, cut.eye).inflate(DEPTH + LENGTH);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, v -> v != player)) {
			Vec3 rel = e.getBoundingBox().getCenter().subtract(cut.eye);
			double d = rel.dot(cut.look);
			if (d > 0 && d <= DEPTH && Math.abs(rel.dot(line)) <= LENGTH
					&& Math.abs(rel.dot(normal)) <= 1 + e.getBbWidth() / 2) {
				e.hurt(player.damageSources().playerAttack(player), 40.0F);
			}
		}
	}
}
