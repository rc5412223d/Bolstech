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
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import dev.bols.bolstech.block.ModBlocks;
import dev.bols.bolstech.block.TechNodeBlock;
import dev.bols.bolstech.block.entity.TechNodeBlockEntity;

public final class TechNetworks {
    private static final int MAX_CABLES_PER_NETWORK = 256, MAX_PIPES_PER_NETWORK = 128, MAX_INVENTORIES_PER_NETWORK = 64;
    private static final int MAX_ENERGY_PER_PASS = 600, MAX_ENERGY_PER_CONSUMER = 40;
    private static final long ITEM_TRANSFER_COOLDOWN = 20L, WIRELESS_TIMEOUT = 2L;
    private static final Map<Level, Map<String, Map<Long, Long>>> ACTIVE_TRANSMITTERS = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Long>> LAST_ITEM_TRANSFER = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Integer>> NEXT_OUTPUT_INDEX = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Integer>> NEXT_INPUT_INDEX = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Integer>> NEXT_ENERGY_CONSUMER_INDEX = new WeakHashMap<>();
    private TechNetworks() {}

    public static synchronized void pulseWireless(Level level, BlockPos pos, String channel, boolean active) {
        Map<String, Map<Long, Long>> byChannel = ACTIVE_TRANSMITTERS.computeIfAbsent(level, ignored -> new HashMap<>());
        Map<Long, Long> transmitters = byChannel.computeIfAbsent(channel, ignored -> new HashMap<>());
        if (active) transmitters.put(pos.asLong(), level.getGameTime()); else transmitters.remove(pos.asLong());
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
        while (iterator.hasNext()) if (now - iterator.next().getValue() > WIRELESS_TIMEOUT) iterator.remove();
        if (transmitters.isEmpty()) { byChannel.remove(channel); return false; }
        return true;
    }

    public static void distributeEnergy(Level level, TechNodeBlockEntity source) {
        TechNodeBlock.Mode sourceMode = source.getMode();
        if ((sourceMode != TechNodeBlock.Mode.GENERATOR && sourceMode != TechNodeBlock.Mode.BATTERY) || source.getEnergy() <= 0) return;

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<Long> visitedCables = new HashSet<>(), visitedConsumers = new HashSet<>();
        List<BlockPos> consumers = new ArrayList<>();
        for (Direction direction : Direction.values()) {
            BlockPos next = source.getBlockPos().relative(direction);
            if (level.getBlockState(next).is(ModBlocks.ENERGY_CABLE)) {
                if (visitedCables.add(next.asLong())) queue.addLast(next.immutable());
            } else {
                addEnergyConsumer(level, next, sourceMode, visitedConsumers, consumers);
            }
        }

        // Complete the bounded search before transferring anything. This prevents
        // long networks from repeatedly starving consumers beyond the scan limit.
        boolean networkTooLarge = false;
        search:
        while (!queue.isEmpty()) {
            BlockPos cablePos = queue.removeFirst();
            for (Direction direction : Direction.values()) {
                BlockPos next = cablePos.relative(direction);
                if (level.getBlockState(next).is(ModBlocks.ENERGY_CABLE)) {
                    long cableId = next.asLong();
                    if (!visitedCables.contains(cableId)) {
                        if (visitedCables.size() >= MAX_CABLES_PER_NETWORK) {
                            networkTooLarge = true;
                            break search;
                        }
                        visitedCables.add(cableId);
                        queue.addLast(next.immutable());
                    }
                } else {
                    addEnergyConsumer(level, next, sourceMode, visitedConsumers, consumers);
                }
            }
        }
        if (networkTooLarge) return;

        if (consumers.isEmpty()) return;
        long sourceId = source.getBlockPos().asLong();
        Map<Long, Integer> cursors = NEXT_ENERGY_CONSUMER_INDEX.computeIfAbsent(level, ignored -> new HashMap<>());
        int cursor = Math.floorMod(cursors.getOrDefault(sourceId, 0), consumers.size());
        int transferred = 0;
        for (int offset = 0; offset < consumers.size(); offset++) {
            if (transferred >= MAX_ENERGY_PER_PASS || source.getEnergy() <= 0) break;
            int index = (cursor + offset) % consumers.size();
            int accepted = transferToConsumer(level, consumers.get(index), source);
            transferred += accepted;
            if (accepted > 0) cursors.put(sourceId, (index + 1) % consumers.size());
        }
    }

    private static void addEnergyConsumer(Level level, BlockPos pos, TechNodeBlock.Mode sourceMode,
            Set<Long> visited, List<BlockPos> consumers) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof TechNodeBlockEntity target) || !visited.add(pos.asLong())) return;
        boolean allowed = sourceMode == TechNodeBlock.Mode.GENERATOR
            ? target.getMode() == TechNodeBlock.Mode.BATTERY || target.getMode() == TechNodeBlock.Mode.ENERGY_LAMP
            : target.getMode() == TechNodeBlock.Mode.ENERGY_LAMP;
        if (allowed) consumers.add(pos.immutable());
    }

    private static int transferToConsumer(Level level, BlockPos pos, TechNodeBlockEntity source) {
        if (source.getEnergy() <= 0) return 0;
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof TechNodeBlockEntity target)) return 0;
        int accepted = target.receiveEnergy(Math.min(source.getEnergy(), MAX_ENERGY_PER_CONSUMER));
        source.extractEnergy(accepted);
        return accepted;
    }

    public static synchronized void transferItems(Level level, BlockPos start) {
        if (!level.getBlockState(start).is(ModBlocks.ITEM_PIPE)) return;
        long now = level.getGameTime();
        Map<Long, Long> cooldowns = LAST_ITEM_TRANSFER.computeIfAbsent(level, ignored -> new HashMap<>());
        if (now - cooldowns.getOrDefault(start.asLong(), Long.MIN_VALUE / 2) < ITEM_TRANSFER_COOLDOWN) return;

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<Long> visitedPipes = new HashSet<>();
        Map<Long, ContainerNode> inventories = new HashMap<>();
        Set<String> filters = new HashSet<>();
        queue.add(start.immutable());
        visitedPipes.add(start.asLong());
        boolean networkTooLarge = false;

        search:
        while (!queue.isEmpty()) {
            BlockPos pipePos = queue.removeFirst();
            BlockEntity pipeEntity = level.getBlockEntity(pipePos);
            if (pipeEntity instanceof TechNodeBlockEntity node && !node.getFilterItem().isEmpty()) {
                filters.add(node.getFilterItem());
            }
            for (Direction direction : Direction.values()) {
                BlockPos next = pipePos.relative(direction);
                if (level.getBlockState(next).is(ModBlocks.ITEM_PIPE)) {
                    long nextId = next.asLong();
                    if (!visitedPipes.contains(nextId)) {
                        if (visitedPipes.size() >= MAX_PIPES_PER_NETWORK) {
                            networkTooLarge = true;
                            break search;
                        }
                        visitedPipes.add(nextId);
                        queue.addLast(next.immutable());
                    }
                    continue;
                }
                BlockEntity adjacent = level.getBlockEntity(next);
                if (adjacent instanceof Container container) {
                    long inventoryId = next.asLong();
                    TechNodeBlockEntity.PipeRole role = pipeEntity instanceof TechNodeBlockEntity pipeNode
                        ? pipeNode.getPipeRole() : TechNodeBlockEntity.PipeRole.AUTO;
                    ContainerNode existing = inventories.get(inventoryId);
                    if (existing == null) {
                        if (inventories.size() >= MAX_INVENTORIES_PER_NETWORK) {
                            networkTooLarge = true;
                            break search;
                        }
                        inventories.put(inventoryId, new ContainerNode(next.immutable(), container, role, direction.getOpposite()));
                    } else if (existing.role() == TechNodeBlockEntity.PipeRole.AUTO
                            && role != TechNodeBlockEntity.PipeRole.AUTO) {
                        inventories.put(inventoryId, new ContainerNode(next.immutable(), container, role, direction.getOpposite()));
                    }
                }
            }
        }

        // Share the cooldown across every pipe visited during this complete scan.
        for (long pipeId : visitedPipes) cooldowns.put(pipeId, now);

        // Never move items using a partial view of an oversized network.
        if (networkTooLarge || !queue.isEmpty() || inventories.size() < 2) return;

        long networkId = visitedPipes.stream().mapToLong(Long::longValue).min().orElse(start.asLong());
        List<ContainerNode> ordered = new ArrayList<>(inventories.values());
        ordered.sort(Comparator.comparingLong(node -> node.pos().asLong()));

        boolean explicitRoles = ordered.stream().anyMatch(node -> node.role() != TechNodeBlockEntity.PipeRole.AUTO);
        List<ContainerNode> sources = new ArrayList<>();
        List<ContainerNode> destinations = new ArrayList<>();
        if (explicitRoles) {
            for (ContainerNode node : ordered) {
                if (node.role() == TechNodeBlockEntity.PipeRole.INPUT) sources.add(node);
                if (node.role() == TechNodeBlockEntity.PipeRole.OUTPUT) destinations.add(node);
            }
            // Explicit mode must be configured as a complete source -> destination network.
            if (sources.isEmpty() || destinations.isEmpty()) return;
        } else {
            sources.add(ordered.get(0));
            destinations.addAll(ordered.subList(1, ordered.size()));
        }

        Map<Long, Integer> sourceCursors = NEXT_INPUT_INDEX.computeIfAbsent(level, ignored -> new HashMap<>());
        Map<Long, Integer> destinationCursors = NEXT_OUTPUT_INDEX.computeIfAbsent(level, ignored -> new HashMap<>());
        int sourceStart = Math.floorMod(sourceCursors.getOrDefault(networkId, 0), sources.size());
        int destinationCount = destinations.size();
        int destinationStart = Math.floorMod(destinationCursors.getOrDefault(networkId, 0), destinationCount);
        for (int sourceOffset = 0; sourceOffset < sources.size(); sourceOffset++) {
            int sourceIndex = (sourceStart + sourceOffset) % sources.size();
            ContainerNode sourceNode = sources.get(sourceIndex);
            for (int destinationOffset = 0; destinationOffset < destinationCount; destinationOffset++) {
                int destinationIndex = (destinationStart + destinationOffset) % destinationCount;
                ContainerNode destinationNode = destinations.get(destinationIndex);
                if (moveOneItem(sourceNode, destinationNode, filters)) {
                    sourceCursors.put(networkId, (sourceIndex + 1) % sources.size());
                    destinationCursors.put(networkId, (destinationIndex + 1) % destinationCount);
                    cooldowns.put(networkId, now);
                    return;
                }
            }
        }
    }

    private static boolean moveOneItem(ContainerNode sourceNode, ContainerNode destinationNode, Set<String> filters) {
        Container source = sourceNode.container();
        Container destination = destinationNode.container();
        if (source == destination) return false;

        for (int sourceSlot = 0; sourceSlot < source.getContainerSize(); sourceSlot++) {
            ItemStack available = source.getItem(sourceSlot);
            if (available.isEmpty()) continue;
            String itemId = BuiltInRegistries.ITEM.getKey(available.getItem()).toString();
            if (!filters.isEmpty() && !filters.contains(itemId)) continue;
            if (!source.canTakeItem(destination, sourceSlot, available)) continue;
            if (source instanceof WorldlyContainer sidedSource
                    && (!hasSidedSlot(sidedSource, sourceSlot, sourceNode.face())
                        || !sidedSource.canTakeItemThroughFace(sourceSlot, available, sourceNode.face()))) continue;

            for (int destinationSlot = 0; destinationSlot < destination.getContainerSize(); destinationSlot++) {
                ItemStack existing = destination.getItem(destinationSlot);
                if (!destination.canPlaceItem(destinationSlot, available)) continue;
                if (destination instanceof WorldlyContainer sidedDestination
                        && (!hasSidedSlot(sidedDestination, destinationSlot, destinationNode.face())
                            || !sidedDestination.canPlaceItemThroughFace(
                                destinationSlot, available, destinationNode.face()))) continue;

                if (existing.isEmpty()) {
                    if (destination.getMaxStackSize(available) < 1) continue;
                    destination.setItem(destinationSlot, available.copyWithCount(1));
                    source.removeItem(sourceSlot, 1);
                    source.setChanged();
                    destination.setChanged();
                    return true;
                }

                int slotStackLimit = Math.min(existing.getMaxStackSize(), destination.getMaxStackSize(existing));
                if (ItemStack.isSameItemSameComponents(existing, available)
                        && existing.getCount() < slotStackLimit) {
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

    private static boolean hasSidedSlot(WorldlyContainer container, int slot, Direction face) {
        for (int exposedSlot : container.getSlotsForFace(face)) {
            if (exposedSlot == slot) return true;
        }
        return false;
    }

    private record ContainerNode(
            BlockPos pos, Container container, TechNodeBlockEntity.PipeRole role, Direction face) {}
}
