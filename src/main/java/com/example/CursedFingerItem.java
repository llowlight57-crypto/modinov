package com.example;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
	private static final double DEPTH = 40;
	private static final int DELAY = 20;

	private static class Cut {
		Vec3 eye;
		List<Vec3[]> rays = new ArrayList<>(); // {направление, ширина, сдвиг}
		int tick;
		int removed;
	}

	private final Map<UUID, Cut> cuts = new HashMap<>();

	public CursedFingerItem(Properties properties) {
		super(properties);

		ServerPlayNetworking.registerGlobalReceiver(ExampleMod.id("draw"), (server, player, handler, buf, sender) -> {
			int n = Math.min(buf.readInt(), 150);
			List<Vec3> dirs = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				dirs.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()).normalize());
			}
			server.execute(() -> {
				if (dirs.size() < 2 || !player.getMainHandItem().is(this)
						|| player.getCooldowns().isOnCooldown(this)) {
					return;
				}
				Vec3 eye = player.getEyePosition();
				List<Vec3> points = new ArrayList<>();
				for (Vec3 d : dirs) {
					points.add(eye.add(d.scale(8)));
				}
				Cut cut = new Cut();
				cut.eye = eye;
				for (int i = 1; i < points.size(); i++) {
					Vec3 from = points.get(i - 1);
					Vec3 to = points.get(i);
					int steps = (int) Math.ceil(from.distanceTo(to) / 0.12);
					for (int k = 0; k <= steps && cut.rays.size() < 600; k++) {
						Vec3 dir = from.lerp(to, (double) k / Math.max(1, steps)).subtract(eye).normalize();
						Vec3 side = dir.cross(to.subtract(from)).normalize();
						cut.rays.add(new Vec3[] { dir, side, Vec3.ZERO });
					}
				}
				start(player, List.of(points), cut, 100);
			});
		});
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (player instanceof ServerPlayer serverPlayer) {
			Vec3 look = player.getLookAngle();
			Vec3 right = look.cross(new Vec3(0, 1, 0));
			right = right.lengthSqr() < 0.001 ? new Vec3(1, 0, 0) : right.normalize();
			Vec3 up = right.cross(look);
			boolean cross = player.isShiftKeyDown();
			Vec3 first = right.add(up).normalize();
			Vec3[] lines = cross ? new Vec3[] { first, right.subtract(up).normalize() } : new Vec3[] { first };

			Cut cut = new Cut();
			cut.eye = player.getEyePosition();
			Vec3 center = cut.eye.add(look.scale(8));
			List<List<Vec3>> strokes = new ArrayList<>();
			for (Vec3 line : lines) {
				strokes.add(List.of(center.subtract(line.scale(14)), center, center.add(line.scale(14))));
				Vec3 side = look.cross(line).normalize();
				for (double s = -12; s <= 12; s += 0.5) {
					cut.rays.add(new Vec3[] { look, side, line.scale(s) });
				}
			}
			start(serverPlayer, strokes, cut, cross ? 160 : 40);
		}

		return InteractionResultHolder.consume(stack);
	}

	private void start(ServerPlayer player, List<List<Vec3>> strokes, Cut cut, int cooldown) {
		ServerLevel level = player.serverLevel();
		var data = PacketByteBufs.create();
		data.writeInt(strokes.size());
		for (List<Vec3> points : strokes) {
			data.writeInt(points.size());
			for (Vec3 p : points) {
				data.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z);
			}
		}
		for (ServerPlayer p : level.players()) {
			ServerPlayNetworking.send(p, ExampleMod.id("slash"), PacketByteBufs.copy(data));
		}

		cuts.put(player.getUUID(), cut);
		player.getCooldowns().addCooldown(this, cooldown);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.5F, 0.5F);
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
		if (t == DELAY) {
			hurt(server, player, cut);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8F, 0.5F);
		}

		double step = (DEPTH - 3) / 10;
		slice(server, cut, 3 + (t - DELAY) * step, 3 + (t - DELAY + 1) * step);
		if (t >= DELAY + 9) {
			cuts.remove(player.getUUID());
		}
	}

	private void slice(ServerLevel level, Cut cut, double from, double to) {
		for (double d = from; d < to; d += 0.5) {
			for (Vec3[] ray : cut.rays) {
				for (double w = -1; w <= 1; w += 0.5) {
					Vec3 p = cut.eye.add(ray[2]).add(ray[0].scale(d)).add(ray[1].scale(w));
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

	private void hurt(ServerLevel level, Player player, Cut cut) {
		AABB area = new AABB(cut.eye, cut.eye).inflate(DEPTH + 12);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, v -> v != player)) {
			Vec3 center = e.getBoundingBox().getCenter().subtract(cut.eye);
			boolean hit = cut.rays.stream().anyMatch(ray -> {
				Vec3 rel = center.subtract(ray[2]);
				double d = rel.dot(ray[0]);
				return d > 0 && d <= DEPTH && rel.subtract(ray[0].scale(d)).length() <= 1.5 + e.getBbWidth() / 2;
			});
			if (hit) {
				e.hurt(player.damageSources().playerAttack(player), 40.0F);
			}
		}
	}
} 
