package com.example;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ExampleMod implements ModInitializer {
	public static final String MOD_ID = "modid";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final Item ADMIN_GUN = new AdminGunItem(new Item.Properties().stacksTo(1));
	public static final Item GRAVITY_GUN = new GravityGunItem(new Item.Properties().stacksTo(1));
	public static final Item CURSED_FINGER = new CursedFingerItem(new Item.Properties().stacksTo(1));

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.ITEM, id("admin_gun"), ADMIN_GUN);
		Registry.register(BuiltInRegistries.ITEM, id("gravity_gun"), GRAVITY_GUN);
		Registry.register(BuiltInRegistries.ITEM, id("cursed_finger"), CURSED_FINGER);

		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.COMBAT)
				.register(entries -> {
					entries.accept(ADMIN_GUN);
					entries.accept(GRAVITY_GUN);
					entries.accept(CURSED_FINGER);
				});
	}

	public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
}
