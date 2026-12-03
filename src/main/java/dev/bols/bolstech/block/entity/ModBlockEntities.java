package dev.bols.bolstech.block.entity;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import dev.bols.bolstech.BolsTech;
import dev.bols.bolstech.block.ModBlocks;
import eu.pb4.polymer.core.api.block.PolymerBlockUtils;

public final class ModBlockEntities {
    public static final BlockEntityType<TechNodeBlockEntity> TECH_NODE = Registry.register(
        BuiltInRegistries.BLOCK_ENTITY_TYPE,
        BolsTech.id("tech_node"),
        FabricBlockEntityTypeBuilder.<TechNodeBlockEntity>create(
            TechNodeBlockEntity::new, ModBlocks.NODE_BLOCKS
        ).build()
    );

    private ModBlockEntities() {}
    public static void initialize() {
        // Block entity data stays server-side; clients only receive Polymer block disguises.
        PolymerBlockUtils.registerBlockEntity(TECH_NODE);
    }
}