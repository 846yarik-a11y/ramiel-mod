package com.example.ramiel;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, RamielMod.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<RamielEntity>> RAMIEL =
            ENTITIES.register("ramiel", () ->
                    EntityType.Builder.of(RamielEntity::new, MobCategory.MONSTER)
                            .sized(16.0F, 16.0F)
                            .fireImmune()
                            .clientTrackingRange(32)
                            .updateInterval(1)
                            .build("ramiel"));
}
