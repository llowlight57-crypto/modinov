package com.example;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

public class CursedFingerItem extends Item {
	private static final double LENGTH = 12;
	private static final double DEPTH = 40;
	private static final double HALF_WIDTH = 1;
	private static final int DELAY = 20; // тиков до удара, 20 = 1 секунда

	private static class Cut {
		Vec3 eye;
		Vec3 look;
		Vec3[] lines;
		int tick;
		int removed;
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

			var data = PacketByteBufs.create();
			data.writeDouble(cut.eye.x).writeDouble(cut.eye.y).writeDouble(cut.eye.z);
			data.writeDouble(cut.look.x).writeDouble(cut.look.y).writeDouble(cut.look.z);
			data.writeInt(cut.lines.length);
			for (Vec3 l : cut.lines) {
				data.writeDouble(l.x).writeDouble(l.y).writeDouble(l.z);
			}
			for (ServerPlayer p : server.players()) {
				ServerPlayNetworking.send(p, ExampleMod.id("slash"), PacketByteBufs.copy(data));
			}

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
		int t = cut.tick++;
		if (t < DELAY) {
			return;
		}

		double step = (DEPTH - 3) / 10;
		for (Vec3 line : cut.lines) {
			if (t == DELAY) {
				hurt(server, player, cut, line);
			}
			slice(server, cut, line, 3 + (t - DELAY) * step, 3 + (t - DELAY + 1) * step);
		}

		if (t == DELAY) {
			Vec3 p = cut.eye.add(cut.look.scale(8));
			server.sendParticles(ParticleTypes.FLASH, p.x, p.y, p.z, 1, 0, 0, 0, 0);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8F, 0.5F);
		}
		if (t >= DELAY + 9) {
			cuts.remove(player.getUUID());
		}
	}

	private void slice(ServerLevel level, Cut cut, Vec3 line, double from, double to) {
		Vec3 side = cut.look.cross(line).normalize();
		for (double d = from; d < to; d += 0.5) {
			for (double s = -LENGTH; s <= LENGTH; s += 0.5) {
				for (double w = -HALF_WIDTH; w <= HALF_WIDTH; w += 0.5) {
					Vec3 p = cut.eye.add(cut.look.scale(d)).add(line.scale(s)).add(side.scale(w));
					BlockPos pos = BlockPos.containing(p);
					BlockState state = level.getBlockState(pos);
					if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) {
						continue;
					}
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
					if (++cut.removed % 25 == 0) {
						level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
								p.x, p.y, p.z, 12, 0.3, 0.3, 0.3, 0.2);
						level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 2, 0.3, 0.3, 0.3, 0.02);
					}
				}
			}
		}
	}

	private void hurt(ServerLevel level, Player player, Cut cut, Vec3 line) {
		Vec3 side = cut.look.cross(line).normalize();
		AABB area = new AABB(cut.eye, cut.eye).inflate(DEPTH + LENGTH);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, v -> v != player)) {
			Vec3 rel = e.getBoundingBox().getCenter().subtract(cut.eye);
			double d = rel.dot(cut.look);
			if (d > 0 && d <= DEPTH && Math.abs(rel.dot(line)) <= LENGTH
					&& Math.abs(rel.dot(side)) <= 1.5 + e.getBbWidth() / 2) {
				e.hurt(player.damageSources().playerAttack(player), 40.0F);
			}
		}
	}
}
