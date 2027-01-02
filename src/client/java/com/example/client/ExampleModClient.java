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

		ClientPlayNetworking.registerGlobalRec
