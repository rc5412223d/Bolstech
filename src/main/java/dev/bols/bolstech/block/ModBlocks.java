package dev.bols.bolstech.block;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import dev.bols.bolstech.BolsTech;

public final class ModBlocks {
    public static final TechNodeBlock ITEM_PIPE = register("item_pipe", TechNodeBlock.Mode.ITEM_PIPE);
    public static final TechNodeBlock ENERGY_CABLE = register("energy_cable", TechNodeBlock.Mode.ENERGY_CABLE);
    public static final TechNodeBlock GENERATOR = register("generator", TechNodeBlock.Mode.GENERATOR);
    public static final TechNodeBlock BATTERY = register("battery", TechNodeBlock.Mode.BATTERY);
    public static final TechNodeBlock ENERGY_LAMP = register("energy_lamp", TechNodeBlock.Mode.ENERGY_LAMP);
    public static final TechNodeBlock WIRELESS_TRANSMITTER = register("wireless_transmitter", TechNodeBlock.Mode.TRANSMITTER);
    public static final TechNodeBlock WIRELESS_RECEIVER = register("wireless_receiver", TechNodeBlock.Mode.RECEIVER);
    public static final Block[] NODE_BLOCKS = {ITEM_PIPE, ENERGY_CABLE, GENERATOR, BATTERY, ENERGY_LAMP, WIRELESS_TRANSMITTER, WIRELESS_RECEIVER};

    private ModBlocks() {}
    private static TechNodeBlock register(String path, TechNodeBlock.Mode mode) {
        Identifier id = BolsTech.id(path);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().strength(2.5F).setId(blockKey);
        if (mode == TechNodeBlock.Mode.ENERGY_LAMP) properties = properties.lightLevel(TechNodeBlock::getLuminance);
        TechNodeBlock block = new TechNodeBlock(mode, properties);
        Registry.register(BuiltInRegistries.BLOCK, blockKey, block);
        BlockItem item = new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(itemKey));
        Registry.register(BuiltInRegistries.ITEM, itemKey, item);
        return block;
    }
    public static void initialize() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(entries -> {
            for (Block block : NODE_BLOCKS) entries.accept(block.asItem());
        });
    }
}