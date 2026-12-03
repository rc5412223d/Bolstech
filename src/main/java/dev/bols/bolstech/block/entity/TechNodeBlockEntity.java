package dev.bols.bolstech.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import dev.bols.bolstech.block.TechNodeBlock;
import dev.bols.bolstech.network.TechNetworks;

public final class TechNodeBlockEntity extends BlockEntity {
    public static final int GENERATOR_CAPACITY = 20_000;
    public static final int BATTERY_CAPACITY = 1_000_000;
    public static final int LAMP_CAPACITY = 400;
    private static final int MAX_FUEL_TICKS = 72_000;
    private static final String[] CHANNELS = {"main", "alpha", "beta", "gamma"};
    private int energy, fuelTicks;
    public enum PipeRole { AUTO, INPUT, OUTPUT }
    private PipeRole pipeRole = PipeRole.AUTO;
    private String channel = "main", filterItem = "";
    private boolean active, previousWirelessSignal;
    private long ticks;

    public TechNodeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TECH_NODE, pos, state);
        active = false;
    }
    public TechNodeBlock.Mode getMode() {
        return getBlockState().getBlock() instanceof TechNodeBlock block ? block.getMode() : TechNodeBlock.Mode.ITEM_PIPE;
    }
    public int getEnergy() { return energy; }
    public int getFuelTicks() { return fuelTicks; }
    public String getChannel() { return channel; }
    public boolean isActive() { return active; }
    public String getFilterItem() { return filterItem; }
    public PipeRole getPipeRole() { return pipeRole; }
    public void cyclePipeRole() {
        pipeRole = switch (pipeRole) {
            case AUTO -> PipeRole.INPUT;
            case INPUT -> PipeRole.OUTPUT;
            case OUTPUT -> PipeRole.AUTO;
        };
        setChanged();
    }

    public boolean addFuel(int ticksToAdd) {
        if (getMode() != TechNodeBlock.Mode.GENERATOR || ticksToAdd <= 0 || fuelTicks >= MAX_FUEL_TICKS) return false;
        fuelTicks = (int) Math.min(MAX_FUEL_TICKS, (long) fuelTicks + ticksToAdd);
        setChanged();
        return true;
    }
    public void setActive(boolean active) {
        this.active = active;
        setChanged();
        if (level != null && getMode() == TechNodeBlock.Mode.TRANSMITTER) TechNetworks.pulseWireless(level, worldPosition, channel, active);
    }
    public void cycleChannel() {
        String oldChannel = channel;
        int index = 0;
        for (int i = 0; i < CHANNELS.length; i++) if (CHANNELS[i].equals(channel)) { index = i; break; }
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
        if (offered <= 0) return 0;
        int capacity = switch (getMode()) {
            case GENERATOR -> GENERATOR_CAPACITY;
            case BATTERY -> BATTERY_CAPACITY;
            case ENERGY_LAMP -> LAMP_CAPACITY;
            default -> 0;
        };
        if (energy >= capacity) return 0;
        int accepted = Math.min(offered, capacity - energy);
        if (accepted > 0) { energy += accepted; setChanged(); }
        return accepted;
    }
    public int extractEnergy(int requested) {
        int extracted = Math.min(Math.max(0, requested), energy);
        if (extracted > 0) { energy -= extracted; setChanged(); }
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
                if (node.ticks % 10 == 0 && node.energy > 0) TechNetworks.distributeEnergy(level, node);
            }
            case BATTERY -> {
                if (node.ticks % 10 == 0 && node.energy > 0) TechNetworks.distributeEnergy(level, node);
            }
            case ENERGY_LAMP -> {
                boolean lit = node.energy > 0;
                if (lit) node.energy--;
                if (node.ticks % 20 == 0) node.setChanged();
                if (state.getValue(TechNodeBlock.LIT) != lit) level.setBlock(pos, state.setValue(TechNodeBlock.LIT, lit), Block.UPDATE_ALL);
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
            case ITEM_PIPE -> { if (node.ticks % 20 == 0) TechNetworks.transferItems(level, pos); }
            case ENERGY_CABLE -> { }
        }
    }
    @Override protected void saveAdditional(ValueOutput output) {
        output.putInt("energy", energy);
        output.putInt("fuel_ticks", fuelTicks);
        output.putString("channel", channel);
        output.putString("filter_item", filterItem);
        output.putString("pipe_role", pipeRole.name());
        output.putBoolean("active", active);
        output.putBoolean("previous_wireless_signal", previousWirelessSignal);
        super.saveAdditional(output);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int energyCapacity = switch (getMode()) {
            case GENERATOR -> GENERATOR_CAPACITY;
            case BATTERY -> BATTERY_CAPACITY;
            case ENERGY_LAMP -> LAMP_CAPACITY;
            default -> 0;
        };
        energy = Math.max(0, Math.min(energyCapacity, input.getIntOr("energy", 0)));
        fuelTicks = Math.max(0, Math.min(MAX_FUEL_TICKS, input.getIntOr("fuel_ticks", 0)));

        String loadedChannel = input.getStringOr("channel", "main");
        boolean validChannel = false;
        for (String allowedChannel : CHANNELS) {
            if (allowedChannel.equals(loadedChannel)) {
                validChannel = true;
                break;
            }
        }
        channel = validChannel ? loadedChannel : "main";

        filterItem = input.getStringOr("filter_item", "");
        try {
            pipeRole = PipeRole.valueOf(input.getStringOr("pipe_role", "AUTO"));
        } catch (IllegalArgumentException ignored) {
            pipeRole = PipeRole.AUTO;
        }
        active = getMode() == TechNodeBlock.Mode.TRANSMITTER && input.getBooleanOr("active", false);
        previousWirelessSignal = getMode() == TechNodeBlock.Mode.RECEIVER
            && input.getBooleanOr("previous_wireless_signal", false);
    }
}
