package dev.bols.bolstech.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import dev.bols.bolstech.block.ModBlocks;
import dev.bols.bolstech.block.TechNodeBlock;
import dev.bols.bolstech.network.TechNetworks;

public final class TechNodeBlockEntity extends BlockEntity {
    public static final int GENERATOR_CAPACITY = 20_000;
    public static final int BATTERY_CAPACITY = 1_000_000;
    private static final int MAX_FUEL_TICKS = 72_000;
    private static final String[] CHANNELS = {"main", "alpha", "beta", "gamma"};

    private int energy;
    private int fuelTicks;
    private String channel = "main";
    private String filterItem = "";
    private boolean active;
    private boolean previousWirelessSignal;
    private long ticks;

    public TechNodeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TECH_NODE, pos, state);
        this.active = state.getBlock() == ModBlocks.WIRELESS_TRANSMITTER;
    }

    public TechNodeBlock.Mode getMode() {
        if (getBlockState().getBlock() instanceof TechNodeBlock block) return block.getMode();
        return TechNodeBlock.Mode.ITEM_PIPE;
    }

    public int getEnergy() { return energy; }
    public int getFuelTicks() { return fuelTicks; }
    public String getChannel() { return channel; }
    public boolean isActive() { return active; }
    public String getFilterItem() { return filterItem; }

    public boolean addFuel(int ticksToAdd) {
        if (getMode() != TechNodeBlock.Mode.GENERATOR || fuelTicks >= MAX_FUEL_TICKS) return false;
        fuelTicks = Math.min(MAX_FUEL_TICKS, fuelTicks + ticksToAdd);
        setChanged();
        return true;
    }

    public void setActive(boolean active) {
        this.active = active;
        setChanged();
        if (level != null && getMode() == TechNodeBlock.Mode.TRANSMITTER) {
            TechNetworks.pulseWireless(level, worldPosition, channel, active);
        }
    }

    public void cycleChannel() {
        String oldChannel = channel;
        int index = 0;
        for (int i = 0; i < CHANNELS.length; i++) {
            if (CHANNELS[i].equals(channel)) {
                index = i;
                break;
            }
        }
        channel = CHANNELS[(index + 1) % CHANNELS.length];
        setChanged();
        if (level != null && getMode() == TechNodeBlock.Mode.TRANSMITTER) {
            TechNetworks.removeWireless(level, worldPosition, oldChannel);
            TechNetworks.pulseWireless(level, worldPosition, channel, active);
        }
    }

    public void setFilterItem(String filterItem) {
        this.filterItem = filterItem == null ? "" : filterItem;
        setChanged();
    }

    public int receiveEnergy(int offered) {
        if (getMode() != TechNodeBlock.Mode.BATTERY || offered <= 0) return 0;
        int accepted = Math.min(offered, BATTERY_CAPACITY - energy);
        if (accepted > 0) {
            energy += accepted;
            setChanged();
        }
        return accepted;
    }

    public int extractEnergy(int requested) {
        int extracted = Math.min(Math.max(0, requested), energy);
        if (extracted > 0) {
            energy -= extracted;
            setChanged();
        }
        return extracted;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TechNodeBlockEntity node) {
        if (level.isClientSide()) return;
        node.ticks++;

        switch (node.getMode()) {
            case GENERATOR -> {
                if (node.fuelTicks > 0 && node.energy < GENERATOR_CAPACITY) {
                    node.fuelTicks--;
                    node.energy = Math.min(GENERATOR_CAPACITY, node.energy + 12);
                    if (node.ticks % 20 == 0) node.setChanged();
                }
                if (node.ticks % 10 == 0 && node.energy > 0) {
                    TechNetworks.distributeEnergy(level, node);
                }
            }
            case TRANSMITTER -> TechNetworks.pulseWireless(level, pos, node.channel, node.active);
            case RECEIVER -> {
                if (node.ticks % 5 == 0) {
                    boolean signal = TechNetworks.isWirelessActive(level, node.channel);
                    if (signal != node.previousWirelessSignal) {
                        node.previousWirelessSignal = signal;
                        level.updateNeighborsAt(pos, state.getBlock());
                    }
                }
            }
            case ITEM_PIPE -> {
                if (node.ticks % 20 == 0) TechNetworks.transferItems(level, pos);
            }
            case ENERGY_CABLE, BATTERY -> {
                // Passive network nodes.
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        output.putInt("energy", energy);
        output.putInt("fuel_ticks", fuelTicks);
        output.putString("channel", channel);
        output.putString("filter_item", filterItem);
        output.putBoolean("active", active);
        output.putBoolean("previous_wireless_signal", previousWirelessSignal);
        super.saveAdditional(output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        energy = Math.max(0, input.getIntOr("energy", 0));
        fuelTicks = Math.max(0, Math.min(MAX_FUEL_TICKS, input.getIntOr("fuel_ticks", 0)));
        channel = input.getStringOr("channel", "main");
        filterItem = input.getStringOr("filter_item", "");
        active = input.getBooleanOr("active", false);
        previousWirelessSignal = input.getBooleanOr("previous_wireless_signal", false);
    }
}