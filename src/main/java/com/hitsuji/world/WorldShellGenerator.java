package com.hitsuji.world;

import com.hitsuji.config.VoidWorldBoundaryConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Generates the worldshell directly into each intersecting chunk.
 *
 * The shell is an asymmetric ellipsoid: its upper half is 200 blocks tall,
 * while its underside is 128 blocks deep. Both halves share the same
 * horizontal radius, derived from the configured world radius.
 */
public final class WorldShellGenerator {

    // The chunk-coordinate boundary is centered on the world origin (block 0, 0).
    private static final double CENTER_X = 8.0;
    private static final double CENTER_Z = 8.0;

    private static final int UPPER_HEIGHT = 200;
    private static final int LOWER_DEPTH = 128;
    private static final int SHELL_THICKNESS = 5;
    private static final double BOTTOM_CAP_RADIUS = 16.0;

    private static final BlockState UPPER_GLASS =
            Blocks.GLASS.defaultBlockState();

    private static final BlockState UPPER_BORDER =
            Blocks.STAINED_GLASS.gray().defaultBlockState();

    private static final BlockState LOWER_SHELL_BLOCK =
            Blocks.REINFORCED_DEEPSLATE.defaultBlockState();

    // Triangular glass panel configuration.
    private static final double PANEL_SIZE = VoidWorldBoundaryConfig.getPanelSize();
    private static final double BORDER_WIDTH = 1.0;

    // Angular edge length of a unit icosahedron.
    private static final double ICOSAHEDRON_EDGE_ANGLE = 1.10714871779;
    private static final double[][] ICOSAHEDRON_VERTICES =
            createIcosahedronVertices();

    private static final int[][] ICOSAHEDRON_FACES = {
            {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
            {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
            {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
            {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}
    };

    private static final double[][] ICOSAHEDRON_FACE_NORMALS =
            createIcosahedronFaceNormals();

    private WorldShellGenerator() {
    }

    public static void generate(WorldGenLevel level, ChunkAccess chunk) {
        double radius = VoidWorldBoundaryConfig.getWorldRadius() * 16.0;

        if (radius <= BOTTOM_CAP_RADIUS) {
            return;
        }

        int seaLevel = level.getSeaLevel();
        int minWorldY = level.getMinY();
        int maxWorldY = level.getMaxY() - 1;

        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();

        // Reject chunks whose closest point is already outside the sphere.
        double closestX = closestPointToInterval(CENTER_X, minX, minX + 16.0);
        double closestZ = closestPointToInterval(CENTER_Z, minZ, minZ + 16.0);
        if (closestX * closestX + closestZ * closestZ > radius * radius) {
            return;
        }

        double radiusSquared = radius * radius;
        double capDepth = LOWER_DEPTH * Math.sqrt(
                1.0 - (BOTTOM_CAP_RADIUS * BOTTOM_CAP_RADIUS) / radiusSquared
        );
        int capY = Math.max(minWorldY, (int) Math.floor(seaLevel - capDepth));

        for (int x = minX; x < minX + 16; x++) {
            double dx = x + 0.5 - CENTER_X;

            for (int z = minZ; z < minZ + 16; z++) {
                double dz = z + 0.5 - CENTER_Z;
                double horizontalDistanceSquared = dx * dx + dz * dz;

                if (horizontalDistanceSquared > radiusSquared) {
                    continue;
                }

                double horizontalDistance = Math.sqrt(horizontalDistanceSquared);
                double profile = Math.sqrt(
                        Math.max(0.0, 1.0 - horizontalDistanceSquared / radiusSquared)
                );

                // Upper half. The shell extends inward from the curved surface.
                double upperSurfaceOffset = UPPER_HEIGHT * profile;
                double upperInnerOffset = findInnerOffset(
                        horizontalDistanceSquared,
                        upperSurfaceOffset,
                        UPPER_HEIGHT,
                        radiusSquared
                );

                int upperMinY = Math.max(minWorldY,
                        (int) Math.ceil(seaLevel + upperInnerOffset - 0.5));
                int upperMaxY = Math.min(maxWorldY,
                        (int) Math.floor(seaLevel + upperSurfaceOffset - 0.5));

                for (int y = upperMinY; y <= upperMaxY; y++) {
                    double verticalOffset = y + 0.5 - seaLevel;
                    double inwardDistance = getInwardDistance(
                            horizontalDistanceSquared,
                            verticalOffset,
                            UPPER_HEIGHT,
                            radiusSquared
                    );

                    if (inwardDistance >= 0.0 && inwardDistance <= SHELL_THICKNESS) {

                        BlockState glassBlock = isUpperPanelBorder(
                                x, y, z, seaLevel, radius
                        ) ? UPPER_BORDER : UPPER_GLASS;

                        level.setBlock(new BlockPos(x, y, z), glassBlock, 2);
                    }
                }

                // Lower half. The curved underside stops at the flat cap edge.
                if (horizontalDistance > BOTTOM_CAP_RADIUS) {
                    double lowerSurfaceDepth = LOWER_DEPTH * profile;
                    double lowerInnerDepth = findInnerOffset(
                            horizontalDistanceSquared,
                            lowerSurfaceDepth,
                            LOWER_DEPTH,
                            radiusSquared
                    );

                    int lowerMinY = Math.max(minWorldY,
                            (int) Math.ceil(seaLevel - lowerSurfaceDepth - 0.5));
                    int lowerMaxY = Math.min(maxWorldY,
                            (int) Math.floor(seaLevel - lowerInnerDepth - 0.5));

                    for (int y = lowerMinY; y <= lowerMaxY; y++) {
                        double verticalDepth = seaLevel - (y + 0.5);
                        double inwardDistance = getInwardDistance(
                                horizontalDistanceSquared,
                                verticalDepth,
                                LOWER_DEPTH,
                                radiusSquared
                        );

                        if (inwardDistance >= 0.0 && inwardDistance <= SHELL_THICKNESS) {
                            level.setBlock(new BlockPos(x, y, z), LOWER_SHELL_BLOCK, 2);
                        }
                    }
                } else {
                    // Five-block-thick flat circular underside cap.
                    for (int y = Math.max(minWorldY, capY);
                         y <= Math.min(maxWorldY, capY + SHELL_THICKNESS - 1);
                         y++) {
                        level.setBlock(new BlockPos(x, y, z), LOWER_SHELL_BLOCK, 2);
                    }
                }
            }
        }
    }

    /**
     * Finds the innermost vertical point that remains within the requested
     * normal thickness. A binary search is used because the vertical extent
     * of a five-block-thick shell changes substantially near the equator.
     */
    private static double findInnerOffset(
            double horizontalDistanceSquared,
            double surfaceOffset,
            double halfHeight,
            double radiusSquared
    ) {
        if (surfaceOffset <= 0.0) {
            return 0.0;
        }

        double distanceAtCenterPlane = getInwardDistance(
                horizontalDistanceSquared, 0.0, halfHeight, radiusSquared
        );
        if (distanceAtCenterPlane >= 0.0
                && distanceAtCenterPlane <= SHELL_THICKNESS) {
            return 0.0;
        }

        double low = 0.0;
        double high = surfaceOffset;

        for (int i = 0; i < 20; i++) {
            double middle = (low + high) * 0.5;
            double distance = getInwardDistance(
                    horizontalDistanceSquared, middle, halfHeight, radiusSquared
            );

            if (distance >= 0.0 && distance <= SHELL_THICKNESS) {
                high = middle;
            } else {
                low = middle;
            }
        }

        return high;
    }

    /**
     * Returns the approximate inward distance to an ellipsoid surface.
     * Negative means the sample is outside the ellipsoid; positive infinity
     * means it is too far inside to be part of the shell.
     */
    private static double getInwardDistance(
            double horizontalDistanceSquared,
            double verticalOffset,
            double halfHeight,
            double radiusSquared
    ) {
        double heightSquared = halfHeight * halfHeight;
        double normalizedSquared = horizontalDistanceSquared / radiusSquared
                + (verticalOffset * verticalOffset) / heightSquared;

        if (normalizedSquared > 1.0) {
            return -1.0;
        }
        if (normalizedSquared < 1.0E-12) {
            return Double.POSITIVE_INFINITY;
        }

        double normalized = Math.sqrt(normalizedSquared);
        double gradientLength = Math.sqrt(
                horizontalDistanceSquared / (radiusSquared * radiusSquared)
                        + (verticalOffset * verticalOffset) / (heightSquared * heightSquared)
        ) / normalized;

        if (gradientLength <= 1.0E-12) {
            return Double.POSITIVE_INFINITY;
        }

        return (1.0 - normalized) / gradientLength;
    }

    private static double closestPointToInterval(double point, double min, double max) {
        if (point < min) {
            return min - point;
        }
        if (point > max) {
            return point - max;
        }
        return 0.0;
    }
    /**
     * Determines whether a block belongs to a triangular panel border.
     *
     * The upper ellipsoid is mapped into spherical coordinates,
     * then a repeating equilateral triangular grid is applied.
     */

    /**
     * Determines whether a block belongs to a triangular panel border.
     *
     * Uses a subdivided icosahedron projected onto the upper ellipsoid.
     * This avoids the stretching caused by spherical longitude coordinates.
     */
    private static boolean isUpperPanelBorder(
            int x,
            int y,
            int z,
            int seaLevel,
            double radius
    ) {
        double dx = x + 0.5 - CENTER_X;
        double dz = z + 0.5 - CENTER_Z;
        double verticalOffset = y + 0.5 - seaLevel;

        // Convert the ellipsoid position into a unit-sphere direction.
        double dirX = dx / radius;
        double dirY = verticalOffset / UPPER_HEIGHT;
        double dirZ = dz / radius;

        double length = Math.sqrt(
                dirX * dirX +
                        dirY * dirY +
                        dirZ * dirZ
        );

        dirX /= length;
        dirY /= length;
        dirZ /= length;

        // Find the closest-facing icosahedron face.
        int faceIndex = 0;
        double bestDot = -Double.MAX_VALUE;

        for (int i = 0; i < ICOSAHEDRON_FACE_NORMALS.length; i++) {
            double[] normal = ICOSAHEDRON_FACE_NORMALS[i];

            double dot =
                    normal[0] * dirX +
                            normal[1] * dirY +
                            normal[2] * dirZ;

            if (dot > bestDot) {
                bestDot = dot;
                faceIndex = i;
            }
        }

        // Get the three vertices of the selected face.
        int[] face = ICOSAHEDRON_FACES[faceIndex];

        double[] a = ICOSAHEDRON_VERTICES[face[0]];
        double[] b = ICOSAHEDRON_VERTICES[face[1]];
        double[] c = ICOSAHEDRON_VERTICES[face[2]];

        double[] normal = ICOSAHEDRON_FACE_NORMALS[faceIndex];

        // Project the direction onto the selected face plane.
        double planeDistance =
                normal[0] * a[0] +
                        normal[1] * a[1] +
                        normal[2] * a[2];

        double denominator =
                normal[0] * dirX +
                        normal[1] * dirY +
                        normal[2] * dirZ;

        if (denominator <= 0.0) {
            return false;
        }

        double t = planeDistance / denominator;

        double px = dirX * t;
        double py = dirY * t;
        double pz = dirZ * t;

        // Calculate barycentric coordinates.
        double v0X = b[0] - a[0];
        double v0Y = b[1] - a[1];
        double v0Z = b[2] - a[2];

        double v1X = c[0] - a[0];
        double v1Y = c[1] - a[1];
        double v1Z = c[2] - a[2];

        double v2X = px - a[0];
        double v2Y = py - a[1];
        double v2Z = pz - a[2];

        double d00 =
                v0X * v0X +
                        v0Y * v0Y +
                        v0Z * v0Z;

        double d01 =
                v0X * v1X +
                        v0Y * v1Y +
                        v0Z * v1Z;

        double d11 =
                v1X * v1X +
                        v1Y * v1Y +
                        v1Z * v1Z;

        double d20 =
                v2X * v0X +
                        v2Y * v0Y +
                        v2Z * v0Z;

        double d21 =
                v2X * v1X +
                        v2Y * v1Y +
                        v2Z * v1Z;

        double divisor = d00 * d11 - d01 * d01;

        double weightB = (d11 * d20 - d01 * d21) / divisor;
        double weightC = (d00 * d21 - d01 * d20) / divisor;
        double weightA = 1.0 - weightB - weightC;

        // Calculate subdivision density.
        int subdivisions = Math.max(
                1,
                (int) Math.round(
                        radius * ICOSAHEDRON_EDGE_ANGLE / PANEL_SIZE
                )
        );

        double smallTriangleHeight =
                (radius * ICOSAHEDRON_EDGE_ANGLE / subdivisions)
                        * Math.sqrt(3.0) / 2.0;

        // Measure distance to all three families of triangular borders.
        double distanceA = distanceToGridLine(
                weightA, subdivisions, smallTriangleHeight
        );

        double distanceB = distanceToGridLine(
                weightB, subdivisions, smallTriangleHeight
        );

        double distanceC = distanceToGridLine(
                weightC, subdivisions, smallTriangleHeight
        );

        return Math.min(
                distanceA,
                Math.min(distanceB, distanceC)
        ) <= BORDER_WIDTH;
    }

    /**
     * Calculates the distance from a point to the nearest
     * subdivision line in one barycentric direction.
     */
    private static double distanceToGridLine(
            double coordinate,
            int subdivisions,
            double triangleHeight
    ) {
        double scaled = coordinate * subdivisions;

        double distanceFromLine =
                Math.abs(scaled - Math.round(scaled));

        return distanceFromLine * triangleHeight;
    }

    /**
     * Small vector helper.
     */
    private static double[][] createIcosahedronVertices() {
        double t = (1.0 + Math.sqrt(5.0)) / 2.0;

        return new double[][] {
                normalizeVertex(-1, t, 0),
                normalizeVertex(1, t, 0),
                normalizeVertex(-1, -t, 0),
                normalizeVertex(1, -t, 0),
                normalizeVertex(0, -1, t),
                normalizeVertex(0, 1, t),
                normalizeVertex(0, -1, -t),
                normalizeVertex(0, 1, -t),
                normalizeVertex(t, 0, -1),
                normalizeVertex(t, 0, 1),
                normalizeVertex(-t, 0, -1),
                normalizeVertex(-t, 0, 1)
        };
    }

    private static double[] normalizeVertex(double x, double y, double z) {
        double length = Math.sqrt(x * x + y * y + z * z);

        return new double[] {
                x / length,
                y / length,
                z / length
        };
    }

    private static double[][] createIcosahedronFaceNormals() {
        double[][] normals = new double[ICOSAHEDRON_FACES.length][3];

        for (int i = 0; i < ICOSAHEDRON_FACES.length; i++) {
            int[] face = ICOSAHEDRON_FACES[i];

            double[] a = ICOSAHEDRON_VERTICES[face[0]];
            double[] b = ICOSAHEDRON_VERTICES[face[1]];
            double[] c = ICOSAHEDRON_VERTICES[face[2]];

            double abX = b[0] - a[0];
            double abY = b[1] - a[1];
            double abZ = b[2] - a[2];

            double acX = c[0] - a[0];
            double acY = c[1] - a[1];
            double acZ = c[2] - a[2];

            double nx = abY * acZ - abZ * acY;
            double ny = abZ * acX - abX * acZ;
            double nz = abX * acY - abY * acX;

            double length = Math.sqrt(nx * nx + ny * ny + nz * nz);

            nx /= length;
            ny /= length;
            nz /= length;

            // Ensure the normal faces outward.
            double centerX = (a[0] + b[0] + c[0]) / 3.0;
            double centerY = (a[1] + b[1] + c[1]) / 3.0;
            double centerZ = (a[2] + b[2] + c[2]) / 3.0;

            if (nx * centerX + ny * centerY + nz * centerZ < 0.0) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }

            normals[i][0] = nx;
            normals[i][1] = ny;
            normals[i][2] = nz;
        }

        return normals;
    }
}
