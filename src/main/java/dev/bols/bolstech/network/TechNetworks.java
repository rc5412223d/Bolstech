package dev.bols.bolstech.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import dev.bols.bolstech.block.ModBlocks;
import dev.bols.bolstech.block.TechNodeBlock;
import dev.bols.bolstech.block.entity.TechNodeBlockEntity;

/**
 * Small, server-thread-only network helpers for the first BolsTech alpha.
 * Each network search is bounded to avoid scanning arbitrary world areas.
 */
public final class TechNetworks {
    private static final int MAX_CABLES_PER_SEARCH = 256;
    private static final int MAX_PIPES_PER_NETWORK = 128;
    private static final int MAX_ENERGY_PER_PASS = 600;
    private static final long ITEM_TRANSFER_COOLDOWN = 20L;
    private static final long WIRELESS_TIMEOUT = 2L;

    private static final Map<Level, Map<String, Map<Long, Long>>> ACTIVE_TRANSMITTERS = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Long>> LAST_ITEM_TRANSFER = new WeakHashMap<>();

    private TechNetworks() {}

    // ---------------- Wireless redstone ----------------

    public static synchronized void pulseWireless(Level level, BlockPos pos, String channel, boolean active) {
        Map<String, Map<Long, Long>> byChannel =
            ACTIVE_TRANSMITTERS.computeIfAbsent(level, ignored -> new HashMap<>());
        Map<Long, Long> transmitters = byChannel.computeIfAbsent(channel, ignored -> new HashMap<>());

        if (active) transmitters.put(pos.asLong(), level.getGameTime());
        else transmitters.remove(pos.asLong());

        if (transmitters.isEmpty()) byChannel.remove(channel);
        if (byChannel.isEmpty()) ACTIVE_TRANSMITTERS.remove(level);
    }

    public static synchronized void removeWireless(Level level, BlockPos pos, String channel) {
        Map<String, Map<Long, Long>> byChannel = ACTIVE_TRANSMITTERS.get(level);
        if (byChannel == null) return;
        Map<Long, Long> transmitters = byChannel.get(channel);
        if (transmitters == null) return;
        transmitters.remove(pos.asLong());
        if (transmitters.isEmpty()) byChannel.remove(channel);
        if (byChannel.isEmpty()) ACTIVE_TRANSMITTERS.remove(level);
    }

    public static synchronized boolean isWirelessActive(Level level, String channel) {
        Map<String, Map<Long, Long>> byChannel = ACTIVE_TRANSMITTERS.get(level);
        if (byChannel == null) return false;
        Map<Long, Long> transmitters = byChannel.get(channel);
        if (transmitters == null || transmitters.isEmpty()) return false;

        long now = level.getGameTime();
        Iterator<Map.Entry<Long, Long>> iterator = transmitters.entrySet().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().getValue() > WIRELESS_TIMEOUT) iterator.remove();
        }
        if (transmitters.isEmpty()) {
            byChannel.remove(channel);
            return false;
        }
        return true;
    }

    // ---------------- Energy network ----------------

    public static void distributeEnergy(Level level, TechNodeBlockEntity generator) {
        if (generator.getMode() != TechNodeBlock.Mode.GENERATOR || generator.getEnergy() <= 0) return;

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<Long> visitedCables = new HashSet<>();
        Set<Long> visitedBatteries = new HashSet<>();

        for (Direction direction : Direction.values()) {
            BlockPos next = generator.getBlockPos().relative(direction);
            if (level.getBlockState(next).is(ModBlocks.ENERGY_CABLE)) {
                if (visitedCables.add(next.asLong())) queue.addLast(next.immutable());
            } else {
                transferToBattery(level, next, generator, visitedBatteries);
            }
        }

        int scanned = 0;
        int transferred = 0;
        while (!queue.isEmpty() && scanned++ < MAX_CABLES_PER_SEARCH && transferred < MAX_ENERGY_PER_PASS) {
            BlockPos cablePos = queue.removeFirst();
            for (Direction direction : Direction.values()) {
                BlockPos next = cablePos.relative(direction);
                if (level.getBlockState(next).is(ModBlocks.ENERGY_CABLE)) {
                    if (visitedCables.add(next.asLong())) queue.addLast(next.immutable());
                } else {
                    transferred += transferToBattery(level, next, generator, visitedBatteries);
                    if (transferred >= MAX_ENERGY_PER_PASS) break;
                }
            }
        }
    }

    private static int transferToBattery(
        Level level, BlockPos pos, TechNodeBlockEntity generator, Set<Long> visitedBatteries
    ) {
        if (generator.getEnergy() <= 0) return 0;
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof TechNodeBlockEntity battery)
            || battery.getMode() != TechNodeBlock.Mode.BATTERY
            || !visitedBatteries.add(pos.asLong())) return 0;

        int accepted = battery.receiveEnergy(Math.min(generator.getEnergy(), MAX_ENERGY_PER_PASS));
        generator.extractEnergy(accepted);
        return accepted;
    }

    // ---------------- Item logistics ----------------

    public static synchronized void transferItems(Level level, BlockPos start) {
        if (!level.getBlockState(start).is(ModBlocks.ITEM_PIPE)) return;

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<Long> visitedPipes = new HashSet<>();
        Map<Long, BlockPos> pipes = new HashMap<>();
        Map<Long, ContainerNode> inventories = new HashMap<>();
        Set<String> filters = new HashSet<>();

        queue.add(start.immutable());
        visitedPipes.add(start.asLong());

        while (!queue.isEmpty() && pipes.size() < MAX_PIPES_PER_NETWORK) {
            BlockPos pipePos = queue.removeFirst();
            pipes.put(pipePos.asLong(), pipePos);

            BlockEntity pipeEntity = level.getBlockEntity(pipePos);
            if (pipeEntity instanceof TechNodeBlockEntity node && !node.getFilterItem().isEmpty()) {
                filters.add(node.getFilterItem());
            }

            for (Direction direction : Direction.values()) {
                BlockPos next = pipePos.relative(direction);
                if (level.getBlockState(next).is(ModBlocks.ITEM_PIPE)) {
                    if (visitedPipes.add(next.asLong())) queue.addLast(next.immutable());
                    continue;
                }
                BlockEntity adjacent = level.getBlockEntity(next);
                if (adjacent instanceof Container container) {
                    inventories.putIfAbsent(next.asLong(), new ContainerNode(next.immutable(), container));
                }
            }
        }

        if (pipes.isEmpty() || inventories.size() < 2) return;

        long networkId = pipes.keySet().stream().mapToLong(Long::longValue).min().orElse(start.asLong());
        long now = level.getGameTime();
        Map<Long, Long> cooldowns = LAST_ITEM_TRANSFER.computeIfAbsent(level, ignored -> new HashMap<>());
        long previous = cooldowns.getOrDefault(networkId, Long.MIN_VALUE / 2);
        if (now - previous < ITEM_TRANSFER_COOLDOWN) return;

        List<ContainerNode> ordered = new ArrayList<>(inventories.values());
        ordered.sort(Comparator.comparingLong(node -> node.pos().asLong()));

        if (moveOneItem(ordered.get(0).container(), ordered.get(ordered.size() - 1).container(), filters)) {
            cooldowns.put(networkId, now);
        }
    }

    private static boolean moveOneItem(Container source, Container destination, Set<String> filters) {
        if (source == destination) return false;

        for (int sourceSlot = 0; sourceSlot < source.getContainerSize(); sourceSlot++) {
            ItemStack available = source.getItem(sourceSlot);
            if (available.isEmpty()) continue;

            String itemId = BuiltInRegistries.ITEM.getKey(available.getItem()).toString();
            if (!filters.isEmpty() && !filters.contains(itemId)) continue;

            for (int destinationSlot = 0; destinationSlot < destination.getContainerSize(); destinationSlot++) {
                ItemStack existing = destination.getItem(destinationSlot);
                if (existing.isEmpty()) {
                    destination.setItem(destinationSlot, available.copyWithCount(1));
                    source.removeItem(sourceSlot, 1);
                    source.setChanged();
                    destination.setChanged();
                    return true;
                }
                if (ItemStack.isSameItemSameComponents(existing, available)
                    && existing.getCount() < existing.getMaxStackSize()) {
                    existing.grow(1);
                    source.removeItem(sourceSlot, 1);
                    source.setChanged();
                    destination.setChanged();
                    return true;
                }
            }
        }
        return false;
    }

    private record ContainerNode(BlockPos pos, Container container) {}
}