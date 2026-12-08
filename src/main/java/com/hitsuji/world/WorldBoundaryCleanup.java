package com.hitsuji.world;

import com.hitsuji.config.VoidWorldBoundaryConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class WorldBoundaryCleanup {

    // These values must match WorldShellGenerator.
    private static final double UPPER_HEIGHT = 200.0;
    private static final double LOWER_DEPTH = 128.0;
    private static final double BOTTOM_CAP_RADIUS = 16.0;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private WorldBoundaryCleanup() {
    }

    public static void clearOutside(WorldGenLevel level, ChunkAccess chunk) {
        double radius = VoidWorldBoundaryConfig.getWorldRadius()
                * 16;

        if (radius <= 0.0) {
            return;
        }

        double radiusSquared = radius * radius;
        double capRadiusSquared = BOTTOM_CAP_RADIUS * BOTTOM_CAP_RADIUS;

        int seaLevel = level.getSeaLevel();
        int minWorldY = level.getMinY();

        double capDepth = LOWER_DEPTH
                * Math.sqrt(1.0 - capRadiusSquared / radiusSquared);

        int capY = Math.max(
                minWorldY,
                (int) Math.floor(seaLevel - capDepth)
        );

        int minBlockX = chunk.getPos().getMinBlockX();
        int minBlockZ = chunk.getPos().getMinBlockZ();

        double minX = minBlockX + 0.5;
        double maxX = minBlockX + 15.5;
        double minZ = minBlockZ + 0.5;
        double maxZ = minBlockZ + 15.5;

        double closestX = closestPointToInterval(8.0, minX, maxX);
        double closestZ = closestPointToInterval(8.0, minZ, maxZ);

        double minHorizontalDistanceSquared =
                closestX * closestX + closestZ * closestZ;

        double farthestX = Math.max(Math.abs(minX - 8.0), Math.abs(maxX - 8.0));
        double farthestZ = Math.max(Math.abs(minZ - 8.0), Math.abs(maxZ - 8.0));

        double maxHorizontalDistanceSquared =
                farthestX * farthestX + farthestZ * farthestZ;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        var sections = chunk.getSections();

        for (int sectionIndex = 0;
             sectionIndex < sections.length;
             sectionIndex++) {

            int sectionMinY = minWorldY + sectionIndex * 16;

            double sectionMinYCenter = sectionMinY + 0.5;
            double sectionMaxYCenter = sectionMinY + 15.5;

            SectionClassification classification = classifySection(
                    minHorizontalDistanceSquared,
                    maxHorizontalDistanceSquared,
                    sectionMinYCenter,
                    sectionMaxYCenter,
                    radiusSquared,
                    capRadiusSquared,
                    seaLevel,
                    capY
            );

            if (classification == SectionClassification.INSIDE) {
                continue;
            }

            for (int localY = 0; localY < 16; localY++) {
                int y = sectionMinY + localY;
                double blockCenterY = y + 0.5;

                for (int localZ = 0; localZ < 16; localZ++) {
                    int z = minBlockZ + localZ;
                    double blockCenterZ = z + 0.5;

                    for (int localX = 0; localX < 16; localX++) {
                        int x = minBlockX + localX;
                        double blockCenterX = x + 0.5;

                        boolean shouldClear =
                                classification == SectionClassification.OUTSIDE
                                        || !isInsideDome(
                                        blockCenterX,
                                        blockCenterY,
                                        blockCenterZ,
                                        radiusSquared,
                                        capRadiusSquared,
                                        seaLevel,
                                        capY
                                );

                        if (!shouldClear) {
                            continue;
                        }

                        pos.set(x, y, z);

                        chunk.removeBlockEntity(pos);

                        if (!chunk.getBlockState(pos).isAir()) {
                            chunk.setBlockState(pos, AIR, 36);
                        }
                    }
                }
            }
        }
    }

    private static SectionClassification classifySection(
            double minHorizontalDistanceSquared,
            double maxHorizontalDistanceSquared,
            double minY,
            double maxY,
            double radiusSquared,
            double capRadiusSquared,
            int seaLevel,
            int capY
    ) {
        // The entire section is beyond the dome's horizontal radius.
        if (minHorizontalDistanceSquared > radiusSquared) {
            return SectionClassification.OUTSIDE;
        }

        // At the nearest point to the origin, the dome is widest vertically.
        double lowerAtNearest = getLowerBoundary(
                minHorizontalDistanceSquared,
                radiusSquared,
                capRadiusSquared,
                seaLevel,
                capY
        );

        double upperAtNearest = getUpperBoundary(
                minHorizontalDistanceSquared,
                radiusSquared,
                seaLevel
        );

        // The whole section is either below or above the dome.
        if (maxY < lowerAtNearest || minY > upperAtNearest) {
            return SectionClassification.OUTSIDE;
        }

        // At the farthest point from the origin, the dome is narrowest.
        double lowerAtFarthest = getLowerBoundary(
                maxHorizontalDistanceSquared,
                radiusSquared,
                capRadiusSquared,
                seaLevel,
                capY
        );

        double upperAtFarthest = getUpperBoundary(
                maxHorizontalDistanceSquared,
                radiusSquared,
                seaLevel
        );

        // The entire section is safely within the dome.
        if (maxHorizontalDistanceSquared <= radiusSquared
                && minY >= lowerAtFarthest
                && maxY <= upperAtFarthest) {
            return SectionClassification.INSIDE;
        }

        return SectionClassification.INTERSECTING;
    }

    private static boolean isInsideDome(
            double x,
            double y,
            double z,
            double radiusSquared,
            double capRadiusSquared,
            int seaLevel,
            int capY
    ) {
        double dx = x - 8.0;
        double dz = z - 8.0;

        double horizontalDistanceSquared = dx * dx + dz * dz;

        if (horizontalDistanceSquared > radiusSquared) {
            return false;
        }

        double lowerBoundary = getLowerBoundary(
                horizontalDistanceSquared,
                radiusSquared,
                capRadiusSquared,
                seaLevel,
                capY
        );

        double upperBoundary = getUpperBoundary(
                horizontalDistanceSquared,
                radiusSquared,
                seaLevel
        );

        return y >= lowerBoundary && y <= upperBoundary;
    }

    private static double getLowerBoundary(
            double horizontalDistanceSquared,
            double radiusSquared,
            double capRadiusSquared,
            int seaLevel,
            int capY
    ) {
        if (horizontalDistanceSquared <= capRadiusSquared) {
            return capY;
        }

        double profile = Math.sqrt(
                Math.max(0.0, 1.0 - horizontalDistanceSquared / radiusSquared)
        );

        return seaLevel - LOWER_DEPTH * profile;
    }

    private static double getUpperBoundary(
            double horizontalDistanceSquared,
            double radiusSquared,
            int seaLevel
    ) {
        double profile = Math.sqrt(
                Math.max(0.0, 1.0 - horizontalDistanceSquared / radiusSquared)
        );

        return seaLevel + UPPER_HEIGHT * profile;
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

    private enum SectionClassification {
        INSIDE,
        OUTSIDE,
        INTERSECTING
    }
}