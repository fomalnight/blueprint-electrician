package com.eequickwire.catenary;

import com.eequickwire.QWConfig;
import com.eequickwire.server.CatenaryData;
import com.george_vi.electroenergetics.CEEBlocks;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.content.pole.ConcretePoleBlock;
import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryHolderBlock;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Builds a straight run of catenary poles between two existing catenary holders.
 */
public final class CatenaryBuilder {

    public enum Status {
        OK,
        DEGENERATE,
        TOO_MANY_SPANS,
        NOT_ENOUGH_MATERIALS,
        NO_ROOM
    }

    public record Result(Status status, int spans, int poles, int holders, int skipped) {
        public static Result fail(Status status) {
            return new Result(status, 0, 0, 0, 0);
        }
    }

    private record Station(BlockPos holderPos, BlockPos polePos, int bottom, int top) {
        int height() {
            return top - bottom + 1;
        }
    }

    private CatenaryBuilder() {
    }

    /** Directly links two holders, respecting the mod's maximum catenary length. */
    public static boolean connect(ServerLevel level, BlockPos a, BlockPos b) {
        int max = CEEConfigs.server().maxCatenaryLength.get();
        if (Math.sqrt(a.distSqr(b)) > max) {
            return false;
        }
        InfrastructureSavedData data = InfrastructureSavedData.load(level);
        // connectCatenary appends to the adjacency list without checking, so a second call for the
        // same pair would make the saved data inconsistent and crash the base mod on save.
        if (CatenaryData.has(data, a, b)) {
            return true;
        }
        data.connectCatenary(a, b);
        return true;
    }

    /**
     * Walks from {@code a} to {@code b}, inserting a concrete pole + catenary holder roughly every
     * {@link QWConfig#catenarySpan} blocks, then strings the whole run together.
     */
    public static Result build(ServerLevel level, Player player, BlockPos a, BlockPos b) {
        int span = Math.max(4, QWConfig.catenarySpan.get());
        double distance = Math.sqrt(a.distSqr(b));
        int spans = (int) Math.ceil(distance / span);

        if (spans <= 1) {
            return connect(level, a, b)
                    ? new Result(Status.OK, 1, 0, 0, 0)
                    : Result.fail(Status.NO_ROOM);
        }
        if (spans > QWConfig.maxSpans.get()) {
            return new Result(Status.TOO_MANY_SPANS, spans, 0, 0, 0);
        }

        Vec3 flat = new Vec3(b.getX() - a.getX(), 0, b.getZ() - a.getZ());
        if (flat.lengthSqr() < 0.01) {
            return Result.fail(Status.DEGENERATE);
        }
        flat = flat.normalize();

        // Perpendicular of the run; poles are put on the side the player is standing on.
        Vec3 side = new Vec3(-flat.z, 0, flat.x);
        Vec3 middle = Vec3.atCenterOf(a).add(Vec3.atCenterOf(b)).scale(0.5);
        if (side.dot(player.position().subtract(middle)) < 0) {
            side = side.scale(-1);
        }
        Direction sideDir = Math.abs(side.x) >= Math.abs(side.z)
                ? (side.x > 0 ? Direction.EAST : Direction.WEST)
                : (side.z > 0 ? Direction.SOUTH : Direction.NORTH);

        int offset = QWConfig.poleOffset.get();
        int maxHeight = QWConfig.maxPoleHeight.get();
        int maxDepth = QWConfig.maxPoleDepth.get();

        List<Station> plan = new ArrayList<>();
        int skipped = 0;

        for (int i = 1; i < spans; i++) {
            double t = (double) i / spans;
            Vec3 point = Vec3.atCenterOf(a).lerp(Vec3.atCenterOf(b), t);
            BlockPos holderPos = BlockPos.containing(point.x, point.y, point.z);

            if (!level.getBlockState(holderPos).canBeReplaced()) {
                skipped++;
                continue;
            }
            if (holderPos.equals(a) || holderPos.equals(b)) {
                skipped++;
                continue;
            }
            if (!plan.isEmpty() && plan.get(plan.size() - 1).holderPos().equals(holderPos)) {
                skipped++;
                continue;
            }

            // Look for a spot next to the line where a pole can actually stand. Rails and other
            // non-replaceable blocks are skipped by trying one block further out, then the other side.
            BlockPos polePos = null;
            int bottom = 0;
            int top = holderPos.getY();

            for (int extra = 0; extra <= 1 && polePos == null; extra++) {
                int lateral = offset + extra;
                for (Direction direction : new Direction[]{sideDir, sideDir.getOpposite()}) {
                    BlockPos candidate = holderPos.relative(direction, lateral);
                    int groundY = findGround(level, candidate, top - 1, maxDepth);
                    if (groundY == Integer.MIN_VALUE) {
                        continue;
                    }
                    int candidateBottom = groundY + 1;
                    int height = top - candidateBottom + 1;
                    if (height < 1 || height > maxHeight) {
                        continue;
                    }
                    if (!columnFree(level, candidate, candidateBottom, top)) {
                        continue;
                    }
                    polePos = candidate;
                    bottom = candidateBottom;
                    break;
                }
            }

            if (polePos == null) {
                skipped++;
                continue;
            }

            plan.add(new Station(holderPos, polePos, bottom, top));
        }

        if (plan.isEmpty()) {
            // Nothing could be built, but a single long span may still be fine.
            if (connect(level, a, b)) {
                return new Result(Status.OK, 1, 0, 0, skipped);
            }
            return new Result(Status.NO_ROOM, spans, 0, 0, skipped);
        }

        int poleCount = plan.stream().mapToInt(Station::height).sum();
        int holderCount = plan.size();
        boolean needsItems = !player.isCreative() && QWConfig.consumeMaterials.get();

        if (needsItems) {
            Item poleItem = CEEBlocks.CONCRETE_POLE.asItem();
            Item holderItem = CEEBlocks.CATENARY_HOLDER.asItem();
            if (count(player, poleItem) < poleCount || count(player, holderItem) < holderCount) {
                return new Result(Status.NOT_ENOUGH_MATERIALS, spans, poleCount, holderCount, skipped);
            }
        }

        for (Station station : plan) {
            for (int y = station.bottom(); y <= station.top(); y++) {
                BlockState poleState = CEEBlocks.CONCRETE_POLE.get().defaultBlockState()
                        .setValue(ConcretePoleBlock.BOTTOM, y == station.bottom())
                        .setValue(ConcretePoleBlock.TOP, y == station.top())
                        .setValue(ConcretePoleBlock.AXIS, Direction.Axis.X);
                level.setBlock(station.polePos().atY(y), poleState, 3);
            }
            BlockState holderState = CEEBlocks.CATENARY_HOLDER.get().defaultBlockState()
                    .setValue(CatenaryHolderBlock.STYLE, CatenaryHolderBlock.Style.STANDARD);
            level.setBlock(station.holderPos(), holderState, 3);
        }

        InfrastructureSavedData data = InfrastructureSavedData.load(level);
        int maxCatenary = CEEConfigs.server().maxCatenaryLength.get();
        BlockPos previous = a;
        for (Station station : plan) {
            if (Math.sqrt(previous.distSqr(station.holderPos())) <= maxCatenary) {
                data.connectCatenary(previous, station.holderPos());
            }
            previous = station.holderPos();
        }
        if (Math.sqrt(previous.distSqr(b)) <= maxCatenary) {
            data.connectCatenary(previous, b);
        }

        if (needsItems) {
            take(player, CEEBlocks.CONCRETE_POLE.asItem(), poleCount);
            take(player, CEEBlocks.CATENARY_HOLDER.asItem(), holderCount);
        }

        return new Result(Status.OK, spans, poleCount, holderCount, skipped);
    }

    /** Highest block at or below {@code fromY} that a pole can stand on. */
    private static int findGround(ServerLevel level, BlockPos polePos, int fromY, int maxDepth) {
        for (int y = fromY; y >= fromY - maxDepth; y--) {
            BlockState state = level.getBlockState(polePos.atY(y));
            if (!state.canBeReplaced() && state.blocksMotion()) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean columnFree(ServerLevel level, BlockPos polePos, int bottom, int top) {
        for (int y = bottom; y <= top; y++) {
            if (!level.getBlockState(polePos.atY(y)).canBeReplaced()) {
                return false;
            }
        }
        return true;
    }

    public static int count(Player player, Item item) {
        int found = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                found += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(item)) {
                found += stack.getCount();
            }
        }
        return found;
    }

    private static void take(Player player, Item item, int amount) {
        int remaining = amount;
        for (ItemStack stack : player.getInventory().items) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
    }
}
