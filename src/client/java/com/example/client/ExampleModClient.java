package com.example.client;

import java.util.ArrayList;
import java.util.List;

import com.example.ExampleMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public class ExampleModClient implements ClientModInitializer {
	private record Slash(Vec3 center, Vec3 line, long start) {
	}

	private static final List<Slash> SLASHES = new ArrayList<>();

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ExampleMod.id("slash"), (client, handler, buf, sender) -> {
			Vec3 eye = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
			Vec3 look = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
			int count = buf.readInt();
			List<Slash> added = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Vec3 line = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
				added.add(new Slash(eye.add(look.scale(8)), line, System.currentTimeMillis()));
			}
			client.execute(() -> SLASHES.addAll(added));
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(ExampleModClient::render);
	}

	private static void render(WorldRenderContext context) {
		long now = System.currentTimeMillis();
		SLASHES.removeIf(s -> now - s.start() > 2300);
		if (SLASHES.isEmpty()) {
			return;
		}

		Vec3 cam = context.camera().getPosition();
		Matrix4f m = context.matrixStack().last().pose();

		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.disableCull();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);

		for (Slash s : SLASHES) {
			float age = (now - s.start()) / 1000.0F;
			long seed = now / 60;
			RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);

			if (age < 0.2F) {
				// белая точка
				double size = 0.1 + age;
				ribbon(m, cam, s, size, size, 1, 1, 1, 1, 0, 0);
			} else if (age < 1.0F) {
				// тонкая острая линия
				double half = 0.3 + 13.7 * Math.min(1.0, (age - 0.2) / 0.25);
				ribbon(m, cam, s, half, 0.14, 1, 1, 1, 0.5F, 0, 0);
				ribbon(m, cam, s, half, 0.045, 1, 1, 1, 1, 1, 0);
			} else {
				// красно-чёрное свечение
				float a = age - 1.0F;
				double power = Math.max(0.1, 1.6 - a);
				float alpha = a < 0.8F ? 1.0F : Math.max(0, (1.3F - a) * 2);
				ribbon(m, cam, s, 14, 1.8 * power, 1.0F, 0.0F, 0.05F, 0.5F * alpha, 0, seed);
				ribbon(m, cam, s, 14, 0.7 * power, 1.0F, 0.1F, 0.1F, alpha, 0, seed);
				RenderSystem.defaultBlendFunc();
				ribbon(m, cam, s, 14, 0.28 * power, 0, 0, 0, alpha, alpha, seed);
			}
		}

		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	private static void ribbon(Matrix4f m, Vec3 cam, Slash slash, double half, double width,
			float r, float g, float b, float alpha, float edgeAlpha, long seed) {
		Tesselator tess = Tesselator.getInstance();
		BufferBuilder buf = tess.getBuilder();
		buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		int parts = 48;
		for (int i = 0; i < parts; i++) {
			Vec3[] a = point(cam, slash, half, width, i, parts, seed);
			Vec3[] c = point(cam, slash, half, width, i + 1, parts, seed);
			for (int sign = -1; sign <= 1; sign += 2) {
				vertex(buf, m, a[0], r, g, b, alpha);
				vertex(buf, m, a[0].add(a[1].scale(sign)), r, g, b, edgeAlpha);
				vertex(buf, m, c[0].add(c[1].scale(sign)), r, g, b, edgeAlpha);
				vertex(buf, m, c[0], r, g, b, alpha);
			}
		}
		tess.end();
	}

	private static Vec3[] point(Vec3 cam, Slash slash, double half, double width, int i, int parts, long seed) {
		double t = -1 + 2.0 * i / parts;
		Vec3 p = slash.center().add(slash.line().scale(t * half)).subtract(cam);
		Vec3 side = slash.line().cross(p).normalize();
		double noise = seed == 0 ? 0 : Math.sin(i * 12.9898 + seed * 78.233);
		p = p.add(side.scale(noise * 0.07));
		return new Vec3[] { p, side.scale(width * (1 - t * t) * (1 + noise * 0.25)) };
	}

	private static void vertex(BufferBuilder buf, Matrix4f m, Vec3 p, float r, float g, float b, float a) {
		buf.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
	}
}
