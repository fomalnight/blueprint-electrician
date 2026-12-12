package com.eequickwire.server;

import com.eequickwire.CatenarySettings;
import com.eequickwire.QWConfig;
import com.eequickwire.WireCosts;
import com.george_vi.electroenergetics.CEEBlocks;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Lays a run of catenary holders along a Create track.
 * <p>
 * Right-clicking a rail with a catenary holder in hand walks the track centre line - straights,
 * diagonals, slopes and bezier curves alike - and drops a holder every {@code spacing} blocks,
 * then strings the holders together with catenary wire.
 */
public final class CatenaryLiner {

    /** Resolution used when walking a straight block, in blocks. */
    private static final double STEP = 0.25;
    /** Safety valve so a broken track can never spin forever. */
    private static final int MAX_ITERATIONS = 6000;

    public record Result(int placed, boolean reachedEnd, boolean outOfWire) {
    }

    private CatenaryLiner() {
    }

    public static Result lay(ServerPlayer player, ServerLevel level, BlockPos clicked, CatenarySettings settings) {
        BlockPos start = findTrack(level, clicked);
        if (start == null) {
            return new Result(0, false, false);
        }
        BlockState state = level.getBlockState(start);
        if (!(state.getBlock() instanceof ITrackBlock track)) {
            return new Result(0, false, false);
        }

        Vec3 axis = pickAxis(level, start, state, player);
        if (axis == null) {
            return new Result(0, false, false);
        }

        double spacing = settings.spacing();
        int limit = settings.count();
        int height = settings.height();
        double offset = settings.offset();
        boolean consume = QWConfig.consumeMaterials.get();
        double maxSpan = CEEConfigs.server().maxCatenaryLength.get();

        Vec3 point = Vec3.atBottomCenterOf(start)
                .add(0.0, track.getElevationAtCenter(level, start, state), 0.0);
        Vec3 direction = axis;
        BlockPos block = start;

        double travelled = 0.0;
        double nextAt = 0.0;
        BlockPos previous = null;
        int placed = 0;
        boolean reachedEnd = false;
        boolean outOfWire = false;
        boolean stop = false;

        for (int guard = 0; guard < MAX_ITERATIONS && placed < limit && !stop; guard++) {
            Curve curve = findCurve(level, block, point, direction);
            if (curve != null) {
                double length = Math.max(0.1, curve.length());
                int steps = Math.max(2, (int) Math.ceil(length / STEP));
                for (int i = 1; i <= steps && placed < limit && !stop; i++) {
                    double u = (double) i / steps;
                    Vec3 next = curve.at(u);
                    travelled += next.distanceTo(point);
                    point = next;
                    if (travelled + 1.0E-6 >= nextAt) {
                        nextAt += spacing;
                        BlockPos holder = place(level, player, point, curve.tangent(u), settings, consume);
                        if (holder != null) {
                            if (previous != null && !connect(level, player, previous, holder, maxSpan)) {
                                outOfWire = true;
                                stop = true;
                                break;
                            }
                            previous = holder;
                            placed++;
                        }
                    }
                }
                direction = curve.tangent(1.0);
                BlockPos far = curve.farBlock();
                if (far.equals(block)) {
                    reachedEnd = true;
                    break;
                }
                block = far;
                continue;
            }

            Vec3 next = point.add(direction.scale(STEP));
            BlockPos at = BlockPos.containing(next);
            if (!isTrack(level, at)) {
                reachedEnd = true;
                break;
            }
            travelled += STEP;
            point = next;
            if (!at.equals(block)) {
                block = at;
                // Curve blocks carry a bezier; snapping to their shape axis would bend the walk
                // before findCurve ever sees it.
                if (!(level.getBlockEntity(block) instanceof TrackBlockEntity)) {
                    Vec3 local = localAxis(level, block, direction);
                    if (local != null) {
                        direction = local;
                    }
                }
            }
            if (travelled + 1.0E-6 >= nextAt) {
                nextAt += spacing;
                BlockPos holder = place(level, player, point, direction, settings, consume);
                if (holder != null) {
                    if (previous != null && !connect(level, player, previous, holder, maxSpan)) {
                        outOfWire = true;
                        stop = true;
                        break;
                    }
                    previous = holder;
                    placed++;
                }
            }
        }

        return new Result(placed, reachedEnd, outOfWire);
    }

    /**
     * A bezier section of track. {@code reverse} means the curve is being followed from its second
     * endpoint towards its first.
     */
    private record Curve(BezierConnection bezier, boolean reverse, BlockPos farBlock, double length) {

        Vec3 at(double u) {
            return bezier.getPosition(reverse ? 1.0 - u : u);
        }

        Vec3 tangent(double u) {
            double from = Mth.clamp(u - 0.02, 0.0, 1.0);
            double to = Mth.clamp(u + 0.02, 0.0, 1.0);
            return at(to).subtract(at(from)).normalize();
        }
    }

    private static Curve findCurve(ServerLevel level, BlockPos block, Vec3 point, Vec3 direction) {
        if (!(level.getBlockEntity(block) instanceof TrackBlockEntity track)) {
            return null;
        }
        Curve best = null;
        double bestDot = 0.5;
        for (BezierConnection bezier : track.getConnections().values()) {
            for (boolean reverse : new boolean[]{false, true}) {
                Vec3 start = reverse ? bezier.starts.getSecond() : bezier.starts.getFirst();
                if (start.distanceToSqr(point) > 1.0) {
                    continue;
                }
                BlockPos far = reverse ? bezier.bePositions.getFirst() : bezier.bePositions.getSecond();
                Curve candidate = new Curve(bezier, reverse, far, bezier.getLength());
                double dot = candidate.tangent(0.0).dot(direction);
                if (dot > bestDot) {
                    bestDot = dot;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private static BlockPos place(ServerLevel level, ServerPlayer player, Vec3 point, Vec3 direction,
                                  CatenarySettings settings, boolean consume) {
        Vec3 side = sideOf(direction);

        int y = Mth.floor(point.y) + settings.height();
        // Signed offset: positive right of the direction of travel, negative left.
        double offset = settings.offset();
        BlockPos target = BlockPos.containing(point.x + side.x * offset, y, point.z + side.z * offset);
        if (!freeOrHolder(level, target)) {
            return null;
        }
        if (level.getBlockState(target).getBlock() == CEEBlocks.CATENARY_HOLDER.get()) {
            return target;
        }
        if (consume && !player.isCreative() && !take(player, CEEBlocks.CATENARY_HOLDER.get().asItem())) {
            return null;
        }
        level.setBlock(target, CEEBlocks.CATENARY_HOLDER.get().defaultBlockState(), 3);

        // Support pole: straight under the arm, one block further out, up to the holder's own level
        // so the holder can actually latch onto it.
        if (settings.poleOn()) {
            Item pole = poleItem(settings);
            if (pole != null) {
                BlockPos base = BlockPos.containing(point.x + side.x * settings.poleOffset(), y,
                        point.z + side.z * settings.poleOffset());
                if (!base.equals(target)) {
                    buildPole(level, player, base, target.getY() + 1, pole, consume);
                }
            }
        }
        return target;
    }

    private static Vec3 sideOf(Vec3 direction) {
        Vec3 side = new Vec3(direction.x, 0.0, direction.z);
        if (side.lengthSqr() < 1.0E-6) {
            side = new Vec3(1.0, 0.0, 0.0);
        }
        return side.normalize().cross(new Vec3(0.0, 1.0, 0.0)).normalize();
    }

    /** Fills a column of the chosen pole block from the ground up to the holder's level. */
    private static void buildPole(ServerLevel level, ServerPlayer player, BlockPos base, int topY,
                                  Item pole, boolean consume) {
        if (!level.getBlockState(base).canBeReplaced()) {
            return;
        }
        int ground = Integer.MIN_VALUE;
        for (int y = topY; y >= topY - 20; y--) {
            if (!level.getBlockState(base.atY(y)).canBeReplaced()) {
                ground = y;
                break;
            }
        }
        if (ground == Integer.MIN_VALUE) {
            return;
        }
        for (int y = ground + 1; y <= topY; y++) {
            BlockPos at = base.atY(y);
            if (!level.getBlockState(at).canBeReplaced()) {
                continue;
            }
            if (consume && !player.isCreative() && !take(player, pole)) {
                return;
            }
            level.setBlock(at, Block.byItem(pole).defaultBlockState(), 3);
        }
    }

    /** Removes the whole pole column the player clicked, optionally returning the blocks. */
    public static int removePole(ServerLevel level, ServerPlayer player, BlockPos pos, Item pole, boolean refund) {
        BlockPos.MutableBlockPos cursor = pos.mutable();
        Block down = level.getBlockState(cursor).getBlock();
        if (down != Block.byItem(pole)) {
            return 0;
        }
        int guard = 0;
        while (guard++ < 64 && level.getBlockState(cursor).getBlock() == Block.byItem(pole)) {
            cursor.move(Direction.DOWN);
        }
        cursor.move(Direction.UP);
        int removed = 0;
        while (guard++ < 128 && level.getBlockState(cursor).getBlock() == Block.byItem(pole)) {
            level.setBlock(cursor, Blocks.AIR.defaultBlockState(), 3);
            removed++;
            if (refund && !player.isCreative()) {
                player.getInventory().placeItemBackInInventory(new ItemStack(pole));
            }
            cursor.move(Direction.UP);
        }
        return removed;
    }

    /** Resolves the configured pole block, or null when nothing sensible is stored. */
    public static Item poleItem(CatenarySettings settings) {
        if (settings.poleBlock() == null || settings.poleBlock().isEmpty()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(settings.poleBlock());
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR || Block.byItem(item) == Blocks.AIR) {
            return null;
        }
        return item;
    }

    private static boolean freeOrHolder(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() || state.getBlock() == CEEBlocks.CATENARY_HOLDER.get();
    }

    private static boolean take(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    /** @return false when the player has no wire spool left, so the run has to stop. */
    private static boolean connect(ServerLevel level, ServerPlayer player, BlockPos from, BlockPos to, double maxSpan) {
        if (Math.sqrt(from.distSqr(to)) > maxSpan) {
            return true;
        }
        InfrastructureSavedData data = InfrastructureSavedData.load(level);
        if (CatenaryData.has(data, from, to)) {
            return true;
        }
        if (!WireCosts.consumeCatenarySpool(player)) {
            return false;
        }
        data.connectCatenary(from, to);
        return true;
    }

    private static boolean isTrack(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ITrackBlock || state.getBlock() instanceof FakeTrackBlock;
    }

    /** Curved tracks are made of fake blocks, so the click may land a few blocks away from a real one. */
    private static BlockPos findTrack(ServerLevel level, BlockPos clicked) {
        if (level.getBlockState(clicked).getBlock() instanceof ITrackBlock) {
            return clicked;
        }
        BlockPos best = null;
        double bestDistance = 25.0;
        for (BlockPos pos : BlockPos.betweenClosed(clicked.offset(-4, -1, -4), clicked.offset(4, 1, 4))) {
            if (level.getBlockState(pos).getBlock() instanceof ITrackBlock) {
                double distance = pos.distSqr(clicked);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = pos.immutable();
                }
            }
        }
        return best;
    }

    /** Picks the track axis that best matches where the player is looking, oriented forwards. */
    private static Vec3 pickAxis(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        ITrackBlock track = (ITrackBlock) state.getBlock();
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            flat = new Vec3(player.getDirection().getStepX(), 0.0, player.getDirection().getStepZ());
        }
        flat = flat.normalize();

        Vec3 best = null;
        double bestDot = 0.0;
        for (Vec3 axis : track.getTrackAxes(level, pos, state)) {
            Vec3 horizontal = new Vec3(axis.x, 0.0, axis.z);
            if (horizontal.lengthSqr() < 1.0E-6) {
                continue;
            }
            horizontal = horizontal.normalize();
            double dot = horizontal.dot(flat);
            if (Math.abs(dot) > Math.abs(bestDot)) {
                bestDot = dot;
                best = horizontal;
            }
        }
        if (best == null) {
            return null;
        }
        return bestDot < 0.0 ? best.scale(-1.0) : best;
    }

    /** Re-reads the local shape so diagonals and slopes take over from the previous block. */
    private static Vec3 localAxis(ServerLevel level, BlockPos pos, Vec3 direction) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ITrackBlock track)) {
            return null;
        }
        List<Vec3> axes = track.getTrackAxes(level, pos, state);
        Vec3 best = null;
        double bestDot = 0.0;
        for (Vec3 axis : axes) {
            if (axis.lengthSqr() < 1.0E-6) {
                continue;
            }
            Vec3 normal = axis.normalize();
            double dot = normal.dot(direction);
            if (Math.abs(dot) > Math.abs(bestDot)) {
                bestDot = dot;
                best = normal;
            }
        }
        if (best == null) {
            return null;
        }
        return bestDot < 0.0 ? best.scale(-1.0) : best;
    }
}
