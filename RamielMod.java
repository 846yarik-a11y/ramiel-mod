package com.example.ramiel;

import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

@Mod(RamielMod.MODID)
public class RamielMod {
    public static final String MODID = "ramiel";

    public RamielMod(IEventBus modBus) {
        ModEntities.ENTITIES.register(modBus);
        ModItems.ITEMS.register(modBus);

        modBus.addListener((EntityAttributeCreationEvent e) ->
                e.put(ModEntities.RAMIEL.get(), RamielEntity.createRamielAttributes().build()));

        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
                e.accept(ModItems.RAMIEL_SPAWN_EGG);
            }
        });
    }
}
