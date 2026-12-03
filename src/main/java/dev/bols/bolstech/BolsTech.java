package dev.bols.bolstech;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.resources.Identifier;
import net.fabricmc.api.ModInitializer;
import dev.bols.bolstech.block.ModBlocks;
import dev.bols.bolstech.block.entity.ModBlockEntities;

public final class BolsTech implements ModInitializer {
    public static final String MOD_ID = "bolstech";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModBlocks.initialize();
        ModBlockEntities.initialize();
        LOGGER.info("BolsTech initialized: logistics, energy and wireless redstone online.");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}