package com.example.client;

import java.util.ArrayList;
import java.util.List;

import com.example.ExampleMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public class ExampleModClient implements ClientModInitializer {
	private record Slash(Vec3[] points, long start) {
	}

	private static final List<Slash> SLASHES = new ArrayList<>();
	private static final List<Vec3> DRAWING = new ArrayList<>();

	@Override
	public void onInitializeClient() {
		KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.modid.draw", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, "key.categories.gameplay"));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null || !client.player.getMainHandItem().is(ExampleMod.CURSED_FINGER)) {
				DRAWING.clear();
				return;
			}
			if (key.isDown()) {
				Vec3 dir = client.player.getViewVector(1.0F);
				if (DRAWING.size() < 150 && (DRAWING.isEmpty()
						|| DRAWING.get(DRAWING.size() - 1).distanceTo(dir) > 0.03)) {
					DRAWING.add(dir);
				}
			} else {
				if (DRAWING.size() > 1) {
					var buf = PacketByteBufs.create();
					buf.writeInt(DRAWING.size());
					for (Vec3 v : DRAWING) {
						buf.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
					}
					ClientPlayNetworking.send(ExampleMod.id("draw"), buf);
				}
				DRAWING.clear();
			}
		});

		ClientPlayNetworking.registerGlobalReceiver(ExampleMod.id("slash"), (client, handler, buf, sender) -> {
			int strokes = buf.readInt();
			List<Slash> added = new ArrayList<>();
			for (int i = 0; i < strokes; i++) {
				int n = buf.readInt();
				List<Vec3> points = new ArrayList<>();
				for (int j = 0; j < n; j++) {
					points.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
				}
				added.add(new Slash(resample(points), System.currentTimeMillis()));
			}
			client.execute(() -> SLASHES.addAll(added));
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(ExampleModClient::render);
	}

	private static Vec3[] resample(List<Vec3> in) {
		double total = 0;
		for (int i = 1; i < in.size(); i++) {
			total += in.get(i).distanceTo(in.get(i - 1));
		}
		Vec3[] out = new Vec3[64];
		int seg = 1;
		double passed = 0;
		for (int i = 0; i < out.length; i++) {
			double want = total * i / (out.length - 1);
			while (seg < in.size() - 1 && passed + in.get(seg).distanceTo(in.get(seg - 1)) < want) {
				passed += in.get(seg).distanceTo(in.get(seg - 1));
				seg++;
			}
			double len = in.get(seg).distanceTo(in.get(seg - 1));
			double u = len < 1.0E-6 ? 0 : Math.min(1, (want - passed) / len);
			out[i] = in.get(seg - 1).lerp(in.get(seg), u);
		}
		return out;
	}

	private static void render(WorldRenderContext context) {
		long now = System.currentTimeMillis();
		SLASHES.removeIf(s -> now - s.start() > 2300);
		if (SLASHES.isEmpty() && DRAWING.size() < 2) {
			return;
		}

		Vec3 cam = context.camera().getPosition();
		Matrix4f m = context.matrixStack().last().pose();

		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.disableCull();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);

		if (DRAWING.size() > 1 && Minecraft.getInstance().player != null) {
			Vec3 eye = Minecraft.getInstance().player.getEyePosition(context.tickDelta());
			List<Vec3> points = new ArrayList<>();
			for (Vec3 dir : DRAWING) {
				points.add(eye.add(dir.scale(8)));
			}
			ribbon(m, cam, resample(points), 1, 0.05, 1, 1, 1, 0.9F, 0.3F, 0);
		}

		for (Slash s : SLASHES) {
			// длинные прямые (обычный и крест) раскрываются из середины
			if (s.points()[0].distanceTo(s.points()[63]) > 27.9) {
				straight(m, cam, s, now);
				continue;
			}
			float age = (now - s.start()) / 1000.0F;
			long seed = 0; // без вибрации
			RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);

			if (age < 0.2F) {
				ribbon(m, cam, s.points(), 0.04, 0.1 + age, 1, 1, 1, 1, 0, 0);
			} else if (age < 1.0F) {
				double portion = Math.min(1.0, 0.04 + (age - 0.2) / 0.25);
				ribbon(m, cam, s.points(), portion, 0.14, 1, 1, 1, 0.5F, 0, 0);
				ribbon(m, cam, s.points(), portion, 0.045, 1, 1, 1, 1, 1, 0);
			} else {
				float a = age - 1.0F;
				double power = Math.max(0.1, 1.6 - a);
				float alpha = a < 0.8F ? 1.0F : Math.max(0, (1.3F - a) * 2);
				ribbon(m, cam, s.points(), 1, 1.4 * power, 1.0F, 0.0F, 0.05F, 0.5F * alpha, 0, seed);
				ribbon(m, cam, s.points(), 1, 0.55 * power, 1.0F, 0.1F, 0.1F, alpha, 0, seed);
				RenderSystem.defaultBlendFunc();
				ribbon(m, cam, s.points(), 1, 0.22 * power, 0, 0, 0, alpha, alpha, seed);
			}
		}

		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	private static void straight(Matrix4f m, Vec3 cam, Slash s, long now) {
		float age = (now - s.start()) / 1000.0F;
		long seed = 0; // без вибрации
		Vec3 c = s.points()[0].lerp(s.points()[63], 0.5);
		Vec3 dir = s.points()[63].subtract(s.points()[0]).normalize();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);

		if (age < 0.2F) {
			double size = 0.1 + age;
			ribbon(m, cam, line(c, dir, size), 1, size, 1, 1, 1, 1, 0, 0);
		} else if (age < 1.0F) {
			Vec3[] p = line(c, dir, 0.3 + 13.7 * Math.min(1.0, (age - 0.2) / 0.25));
			ribbon(m, cam, p, 1, 0.14, 1, 1, 1, 0.5F, 0, 0);
			ribbon(m, cam, p, 1, 0.045, 1, 1, 1, 1, 1, 0);
		} else {
			float a = age - 1.0F;
			double power = Math.max(0.1, 1.6 - a);
			float alpha = a < 0.8F ? 1.0F : Math.max(0, (1.3F - a) * 2);
			Vec3[] p = line(c, dir, 14);
			ribbon(m, cam, p, 1, 1.8 * power, 1.0F, 0.0F, 0.05F, 0.5F * alpha, 0, seed);
			ribbon(m, cam, p, 1, 0.7 * power, 1.0F, 0.1F, 0.1F, alpha, 0, seed);
			RenderSystem.defaultBlendFunc();
			ribbon(m, cam, p, 1, 0.28 * power, 0, 0, 0, alpha, alpha, seed);
		}
	}

	private static Vec3[] line(Vec3 center, Vec3 dir, double half) {
		Vec3[] out = new Vec3[49];
		for (int i = 0; i < out.length; i++) {
			out[i] = center.add(dir.scale(half * (-1 + i / 24.0)));
		}
		return out;
	}

	private static void ribbon(Matrix4f m, Vec3 cam, Vec3[] points, double portion, double width,
			float r, float g, float b, float alpha, float edgeAlpha, long seed) {
		Tesselator tess = Tesselator.getInstance();
		BufferBuilder buf = tess.getBuilder();
		buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		int n = Math.max(3, (int) (points.length * portion));
		for (int i = 0; i < n - 1; i++) {
			Vec3[] a = point(cam, points, i, n, width, seed);
			Vec3[] c = point(cam, points, i + 1, n, width, seed);
			for (int sign = -1; sign <= 1; sign += 2) {
				vertex(buf, m, a[0], r, g, b, alpha);
				vertex(buf, m, a[0].add(a[1].scale(sign)), r, g, b, edgeAlpha);
				vertex(buf, m, c[0].add(c[1].scale(sign)), r, g, b, edgeAlpha);
				vertex(buf, m, c[0], r, g, b, alpha);
			}
		}
		tess.end();
	}

	private static Vec3[] point(Vec3 cam, Vec3[] points, int i, int n, double width, long seed) {
		double t = -1 + 2.0 * i / (n - 1);
		Vec3 p = points[i].subtract(cam);
		Vec3 tangent = points[Math.min(i + 1, points.length - 1)].subtract(points[Math.max(i - 1, 0)]);
		Vec3 side = tangent.cross(p).normalize();
		double noise = seed == 0 ? 0 : Math.sin(i * 12.9898 + seed * 78.233);
		p = p.add(side.scale(noise * 0.07));
		return new Vec3[] { p, side.scale(width * Math.max(0, 1 - t * t) * (1 + noise * 0.25)) };
	}

	private static void vertex(BufferBuilder buf, Matrix4f m, Vec3 p, float r, float g, float b, float a) {
		buf.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
	}
}
