package com.eequickwire.server;

import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Catenary bookkeeping on top of Electro Energetics.
 * <p>
 * The base mod keeps two independent structures: an adjacency map (who is strung to whom) and a
 * data map holding temperature / length per connection. {@code connectCatenary} appends to the
 * adjacency list but only stores one data entry, so connecting the same pair twice leaves two
 * adjacency entries and one data entry. Removing the link once then leaves a dangling adjacency
 * entry, and the mod's {@code save()} dereferences the missing data and throws an NPE - which is
 * exactly the crash we hit on 2026-12-11.
 * <p>
 * This class prevents the duplicate in the first place and repairs worlds that already have one.
 */
public final class CatenaryData {

    private static Field adjacencyField;
    private static Field dataField;
    private static boolean reflected;

    private CatenaryData() {
    }

    /** True when the two holder positions already have a catenary span between them. */
    public static boolean has(InfrastructureSavedData data, BlockPos a, BlockPos b) {
        if (data == null || a == null || b == null || a.equals(b)) {
            return false;
        }
        try {
            CatenaryConnection wanted = new CatenaryConnection(a, b);
            for (CatenaryConnection existing : data.getAllCatenaryConnections()) {
                if (wanted.equals(existing)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // Fall through: treat as "not connected" so the link still gets made.
        }
        return false;
    }

    /**
     * Drops adjacency entries without a matching connection data entry and collapses duplicates.
     *
     * @return how many stale entries were removed
     */
    public static int repair(ServerLevel level) {
        if (level == null) {
            return 0;
        }
        try {
            return repair(InfrastructureSavedData.load(level));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    public static int repair(InfrastructureSavedData data) {
        if (!resolve()) {
            return 0;
        }
        try {
            Map<BlockPos, List<BlockPos>> adjacency =
                    (Map<BlockPos, List<BlockPos>>) adjacencyField.get(data);
            Map<CatenaryConnection, Object> connections =
                    (Map<CatenaryConnection, Object>) dataField.get(data);
            if (adjacency == null || connections == null) {
                return 0;
            }
            int fixed = 0;
            for (Map.Entry<BlockPos, List<BlockPos>> entry : adjacency.entrySet()) {
                List<BlockPos> list = entry.getValue();
                if (list == null || list.isEmpty()) {
                    continue;
                }
                List<BlockPos> kept = new ArrayList<>(list.size());
                for (BlockPos other : list) {
                    if (other.equals(entry.getKey()) || kept.contains(other)
                            || !connections.containsKey(new CatenaryConnection(entry.getKey(), other))) {
                        fixed++;
                        continue;
                    }
                    kept.add(other);
                }
                if (kept.size() != list.size()) {
                    entry.setValue(kept);
                }
            }
            return fixed;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean resolve() {
        if (reflected) {
            return adjacencyField != null && dataField != null;
        }
        reflected = true;
        try {
            adjacencyField = InfrastructureSavedData.class.getDeclaredField("CATENARY_ADJACENCY");
            dataField = InfrastructureSavedData.class.getDeclaredField("CATENARY_DATA");
            adjacencyField.setAccessible(true);
            dataField.setAccessible(true);
        } catch (Throwable unavailable) {
            adjacencyField = null;
            dataField = null;
        }
        return adjacencyField != null && dataField != null;
    }
}
