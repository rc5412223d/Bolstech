package dev.bols.bolstech.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import org.jspecify.annotations.Nullable;
import eu.pb4.polymer.blocks.api.BlockModelType;
import eu.pb4.polymer.blocks.api.PolymerBlockModel;
import eu.pb4.polymer.blocks.api.PolymerBlockResourceUtils;
import eu.pb4.polymer.blocks.api.PolymerTexturedBlock;
import dev.bols.bolstech.BolsTech;
import dev.bols.bolstech.block.entity.ModBlockEntities;
import dev.bols.bolstech.block.entity.TechNodeBlockEntity;
import dev.bols.bolstech.network.TechNetworks;

public final class TechNodeBlock extends BaseEntityBlock implements PolymerTexturedBlock {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public enum Mode { ITEM_PIPE, ENERGY_CABLE, GENERATOR, BATTERY, ENERGY_LAMP, TRANSMITTER, RECEIVER }
    private final Mode mode;
    private final @Nullable BlockState polymerBlockState;
    private final @Nullable BlockState polymerLitBlockState;

    public TechNodeBlock(Mode mode, Properties properties) {
        super(properties);
        this.mode = mode;
        this.polymerBlockState = requestTexturedState(modelName(mode));
        this.polymerLitBlockState = mode == Mode.ENERGY_LAMP
            ? requestTexturedState("energy_lamp_on")
            : null;
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    private static @Nullable BlockState requestTexturedState(String model) {
        return PolymerBlockResourceUtils.requestBlock(
            BlockModelType.FULL_BLOCK,
            PolymerBlockModel.of(BolsTech.id("block/" + model))
        );
    }

    private static String modelName(Mode mode) {
        return switch (mode) {
            case ITEM_PIPE -> "item_pipe";
            case ENERGY_CABLE -> "energy_cable";
            case GENERATOR -> "generator";
            case BATTERY -> "battery";
            case ENERGY_LAMP -> "energy_lamp_off";
            case TRANSMITTER -> "wireless_transmitter";
            case RECEIVER -> "wireless_receiver";
        };
    }

    public Mode getMode() { return mode; }

    @Override
    public BlockState getPolymerBlockState(BlockState state, @Nullable PacketContext context) {
        if (mode == Mode.ENERGY_LAMP) {
            if (state.getValue(LIT) && polymerLitBlockState != null) return polymerLitBlockState;
            if (!state.getValue(LIT) && polymerBlockState != null) return polymerBlockState;
            return Blocks.REDSTONE_LAMP.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, state.getValue(LIT));
        }
        if (polymerBlockState != null) return polymerBlockState;

        // Safe fallback if Polymer has no free textured block state.
        return switch (mode) {
            case ITEM_PIPE -> Blocks.NOTE_BLOCK.defaultBlockState();
            case ENERGY_CABLE -> Blocks.IRON_BLOCK.defaultBlockState();
            case GENERATOR -> Blocks.FURNACE.defaultBlockState();
            case BATTERY -> Blocks.GOLD_BLOCK.defaultBlockState();
            case ENERGY_LAMP -> Blocks.REDSTONE_LAMP.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, state.getValue(LIT));
            case TRANSMITTER -> Blocks.OBSERVER.defaultBlockState()
                .setValue(ObserverBlock.FACING, Direction.SOUTH);
            case RECEIVER -> Blocks.TARGET.defaultBlockState();
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    public static int getLuminance(BlockState state) { return state.getValue(LIT) ? 15 : 0; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TechNodeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.TECH_NODE, TechNodeBlockEntity::tick);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof TechNodeBlockEntity node)) return InteractionResult.PASS;

        switch (mode) {
            case GENERATOR -> {
                if (!stack.is(ItemTags.COALS)) return InteractionResult.PASS;
                if (node.addFuel(1600)) {
                    stack.consume(1, player);
                    player.sendSystemMessage(Component.literal("BolsTech：已加入燃料 1600 ticks。"));
                } else {
                    player.sendSystemMessage(Component.literal("BolsTech：燃料槽已滿。"));
                }
                return InteractionResult.SUCCESS;
            }
            case ITEM_PIPE -> {
                if (stack.isEmpty()) return InteractionResult.PASS;
                String itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(stack.getItem()).toString();
                node.setFilterItem(itemId);
                player.sendSystemMessage(Component.literal(
                    "物品管道：過濾項目已設為 " + stack.getHoverName().getString()));
                return InteractionResult.SUCCESS;
            }
            default -> {
                return InteractionResult.PASS;
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof TechNodeBlockEntity node)) return InteractionResult.PASS;

        switch (mode) {
            case GENERATOR -> player.sendSystemMessage(Component.literal(
                "發電機｜能源 " + node.getEnergy() + " / " + TechNodeBlockEntity.GENERATOR_CAPACITY
                    + " EU｜燃料 " + node.getFuelTicks() + " ticks"));
            case BATTERY -> player.sendSystemMessage(Component.literal(
                "能源電池｜" + node.getEnergy() + " / " + TechNodeBlockEntity.BATTERY_CAPACITY + " EU"));
            case ENERGY_LAMP -> player.sendSystemMessage(Component.literal(
                "科技燈｜" + node.getEnergy() + " / " + TechNodeBlockEntity.LAMP_CAPACITY
                    + " EU｜" + (state.getValue(LIT) ? "運作中" : "沒有電力")));
            case ITEM_PIPE -> {
                if (player.isShiftKeyDown()) {
                    node.setFilterItem("");
                    player.sendSystemMessage(Component.literal("物品管道：已清除過濾器。"));
                } else {
                    node.cyclePipeRole();
                    String roleName = switch (node.getPipeRole()) {
                        case AUTO -> "自動（未設定時使用座標排序入口）";
                        case INPUT -> "輸入（只從相鄰箱取物）";
                        case OUTPUT -> "輸出（只送入相鄰箱）";
                    };
                    player.sendSystemMessage(Component.literal("物品管道角色：" + roleName));
                }
            }
            case ENERGY_CABLE -> player.sendSystemMessage(Component.literal(
                "能源線：連接發電機、電池與科技燈即可傳輸能源。"));
            case TRANSMITTER -> {
                if (player.isShiftKeyDown()) {
                    node.cycleChannel();
                    player.sendSystemMessage(Component.literal("發射器頻道：" + node.getChannel()));
                } else {
                    node.setActive(!node.isActive());
                    player.sendSystemMessage(Component.literal(
                        "無線發射器：" + node.getChannel() + "｜" + (node.isActive() ? "已啟動" : "已關閉")));
                }
            }
            case RECEIVER -> {
                if (player.isShiftKeyDown()) node.cycleChannel();
                player.sendSystemMessage(Component.literal(
                    "無線接收器：" + node.getChannel() + "｜"
                        + (TechNetworks.isWirelessActive(level, node.getChannel()) ? "收到訊號" : "沒有訊號")));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isSignalSource(BlockState state) { return mode == Mode.RECEIVER; }

    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (mode == Mode.RECEIVER && level.getBlockEntity(pos) instanceof TechNodeBlockEntity node && level instanceof Level world && TechNetworks.isWirelessActive(world, node.getChannel())) return 15;
        return 0;
    }
}
