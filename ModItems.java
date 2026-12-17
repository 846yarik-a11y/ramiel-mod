package com.example.ramiel;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RamielMod.MODID);

    public static final DeferredItem<Item> RAMIEL_SPAWN_EGG = ITEMS.register("ramiel_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.RAMIEL, 0x2F6BFF, 0xFF2A2A, new Item.Properties()));
}
