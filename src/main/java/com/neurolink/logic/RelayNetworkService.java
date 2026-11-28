package com.neurolink.logic;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maintains loaded Copper-Amethyst Relay coordinates per dimension and evaluates
 * multi-hop BFS signal connectivity between the player's body and a controlled mob.
 */
public final class RelayNetworkService {
    private static final Map<RegistryKey<World>, Set<BlockPos>> LOADED_RELAYS = new ConcurrentHashMap<>();

    private RelayNetworkService() {
    }

    public static void registerRelay(RegistryKey<World> dimension, BlockPos pos) {
        LOADED_RELAYS.computeIfAbsent(dimension, key -> ConcurrentHashMap.newKeySet()).add(pos.toImmutable());
    }

    public static void unregisterRelay(RegistryKey<World> dimension, BlockPos pos) {
        Set<BlockPos> set = LOADED_RELAYS.get(dimension);
        if (set != null) {
            set.remove(pos);
            if (set.isEmpty()) {
                LOADED_RELAYS.remove(dimension);
            }
        }
    }

    public static void clearDimension(RegistryKey<World> dimension) {
        LOADED_RELAYS.remove(dimension);
    }

    public static void clearAll() {
        LOADED_RELAYS.clear();
    }

    public static Set<BlockPos> getLoadedRelays(RegistryKey<World> dimension) {
        Set<BlockPos> set = LOADED_RELAYS.get(dimension);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    /**
     * Result of signal evaluation for a single tick.
     *
     * @param minRatio         minimum normalized distance ratio (distance / nodeRadius) across reachable nodes
     * @param reachableRelays  loaded relays reachable from the body within MAX_RELAY_HOPS
     * @param activeBridgePos  nearest reachable relay used if closer than direct body ratio, else null
     */
    public record SignalResult(double minRatio, List<BlockPos> reachableRelays, BlockPos activeBridgePos) {
    }

    /**
     * Pure BFS signal calculation from bodyPos through candidateRelays to mobPos.
     */
    public static SignalResult evaluateSignal(Vec3d bodyPos, Vec3d mobPos, Collection<BlockPos> candidateRelays) {
        return evaluateSignal(bodyPos, mobPos, candidateRelays, OverloadCalculator.BODY_SIGNAL_RADIUS);
    }

    /**
     * Pure BFS signal calculation from bodyPos through candidateRelays to mobPos using the interface's body signal radius.
     */
    public static SignalResult evaluateSignal(
            Vec3d bodyPos,
            Vec3d mobPos,
            Collection<BlockPos> candidateRelays,
            double bodySignalRadius
    ) {
        double effectiveBodyRadius = bodySignalRadius > 0.0 ? bodySignalRadius : OverloadCalculator.BODY_SIGNAL_RADIUS;
        double bodyDist = bodyPos.distanceTo(mobPos);
        double bestRatio = bodyDist / effectiveBodyRadius;
        BlockPos bestRelay = null;

        if (candidateRelays.isEmpty()) {
            return new SignalResult(bestRatio, List.of(), null);
        }

        List<BlockPos> reachable = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<HopNode> queue = new ArrayDeque<>();

        double bodyRadiusSq = effectiveBodyRadius * effectiveBodyRadius;
        for (BlockPos relay : candidateRelays) {
            Vec3d center = Vec3d.ofCenter(relay);
            if (bodyPos.squaredDistanceTo(center) <= bodyRadiusSq && visited.add(relay)) {
                queue.add(new HopNode(relay, 1));
                reachable.add(relay);
            }
        }

        double relayRadiusSq = OverloadCalculator.RELAY_SIGNAL_RADIUS * OverloadCalculator.RELAY_SIGNAL_RADIUS;
        while (!queue.isEmpty()) {
            HopNode current = queue.poll();
            if (current.hop >= OverloadCalculator.MAX_RELAY_HOPS) {
                continue;
            }
            Vec3d currentCenter = Vec3d.ofCenter(current.pos);
            for (BlockPos next : candidateRelays) {
                if (visited.contains(next)) {
                    continue;
                }
                if (currentCenter.squaredDistanceTo(Vec3d.ofCenter(next)) <= relayRadiusSq && visited.add(next)) {
                    queue.add(new HopNode(next, current.hop + 1));
                    reachable.add(next);
                }
            }
        }

        for (BlockPos relay : reachable) {
            double relayDist = Vec3d.ofCenter(relay).distanceTo(mobPos);
            double ratio = relayDist / OverloadCalculator.RELAY_SIGNAL_RADIUS;
            if (ratio < bestRatio) {
                bestRatio = ratio;
                bestRelay = relay;
            }
        }

        return new SignalResult(bestRatio, reachable, bestRelay);
    }

    private record HopNode(BlockPos pos, int hop) {
    }
}
