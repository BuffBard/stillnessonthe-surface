package com.hitsuji.world;

import com.hitsuji.config.VoidWorldBoundaryConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;

public final class VoidWorldBoundary {

    private VoidWorldBoundary() {
    }

    /**
     * Returns true if at least one block column in this chunk
     * falls within the horizontal playable radius.
     */
    public static boolean intersectsPlayableArea(int chunkX, int chunkZ) {
        double radius = VoidWorldBoundaryConfig.getWorldRadius() * 16;

        if (radius < 0.0) {
            return false;
        }

        int minBlockX = chunkX * 16;
        int minBlockZ = chunkZ * 16;

        // The positions of block center, rather than chunk corners.
        double minX = minBlockX + 0.5;
        double maxX = minBlockX + 15.5;
        double minZ = minBlockZ + 0.5;
        double maxZ = minBlockZ + 15.5;

        double closestX = closestPointToInterval(8.0, minX, maxX);
        double closestZ = closestPointToInterval(8.0, minZ, maxZ);

        return closestX * closestX + closestZ * closestZ <= radius * radius;
    }

    private static double closestPointToInterval(
            double point,
            double min,
            double max
    ) {
        if (point < min) {
            return min - point;
        }

        if (point > max) {
            return point - max;
        }

        return 0.0;
    }
    public static boolean isBlockInsidePlayableArea(
            BlockPos pos,
            WorldGenLevel level
    ) {
        double radius = VoidWorldBoundaryConfig.getWorldRadius() * 16.0;
        double radiusSquared = radius * radius;

        double centerX = 8.0;
        double centerZ = 8.0;

        double dx = pos.getX() + 0.5 - centerX;
        double dz = pos.getZ() + 0.5 - centerZ;

        double horizontalDistanceSquared = dx * dx + dz * dz;

        if (horizontalDistanceSquared > radiusSquared) {
            return false;
        }

        int seaLevel = level.getSeaLevel();

        double capRadiusSquared = 16.0 * 16.0;

        double capDepth = 128.0 * Math.sqrt(
                1.0 - capRadiusSquared / radiusSquared
        );

        int capY = Math.max(
                level.getMinY(),
                (int) Math.floor(seaLevel - capDepth)
        );

        double profile = Math.sqrt(
                Math.max(0.0, 1.0 - horizontalDistanceSquared / radiusSquared)
        );

        double upperBoundary = seaLevel + 200.0 * profile;

        double lowerBoundary = horizontalDistanceSquared <= capRadiusSquared
                ? capY
                : seaLevel - 128.0 * profile;

        double blockCenterY = pos.getY() + 0.5;

        return blockCenterY >= lowerBoundary
                && blockCenterY <= upperBoundary;
    }
}