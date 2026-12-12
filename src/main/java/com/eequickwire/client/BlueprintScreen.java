package com.eequickwire.client;

import com.eequickwire.net.BlueprintApply;
import com.eequickwire.WireCosts;
import com.eequickwire.net.BlueprintPins;
import com.eequickwire.net.BlueprintPrefs;
import com.eequickwire.net.BlueprintRequest;
import com.eequickwire.net.BlueprintSnapshot;
import com.eequickwire.net.BlueprintSnapshot.Link;
import com.eequickwire.net.BlueprintSnapshot.Node;
import com.eequickwire.net.BlueprintSnapshot.WireOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.simulation.WireType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Top-down schematic of the nearby electrical grid: wires are drawn as solid lines, nodes as pins,
 * and nodes sharing a spot in the XZ plane are stacked so the upper one is drawn above the lower.
 */
public class BlueprintScreen extends Screen {

    private static final int BG = 0xE60C1014;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int TEXT_DIM = 0xFF8A96A2;
    private static final int GRID = 0x12FFFFFF;
    private static final int PENDING = 0xFF54E0FF;
    private static final int REMOVING = 0xFFFF5A5A;
    private static final int HOVER = 0xFFFFFFFF;
    private static final int PICKED = 0xFFFFD75E;

    private static final int COLUMN_EDGE = 0xFF465864;
    private static final int CHIP_BODY = 0xFF141C24;
    private static final int CHIP_EDGE = 0xFF4E6577;
    private static final int SLOT = 0xFF1B242D;
    private static final int PANEL_FILL = 0xFF0E141A;
    private static final int PANEL_EDGE = 0xFF3A4852;

    private static final int SIDEBAR_W = 92;
    private static final int MAP_TOP = 40;
    private static final int MAP_LEFT = SIDEBAR_W + 12;
    private static final double STACK_SPACING = 11.0;
    private static final double STACK_MAX = 72.0;
    /** Nodes this close (in blocks, horizontal) belong to one column and get stacked. */
    private static final double CLUSTER_RADIUS = 0.95;
    private static final double CLUSTER_BUCKET = 1.0;
    private static final int EDGE_BAND = 24;
    private static final int[] NO_SHIFT = {0, 0};
    private static final int WIRE_CELL = 24;
    private static final int DYE_CELL = 16;
    private static final int DYE_COLUMNS = 9;
    /** 16 dyes plus one "no dye" cell. */
    private static final int DYE_CELLS = 17;

    /** Grid used to count wire crossings while routing the chip layout. */
    private static final double CELL = 6.0;
    /** Extra "channels" a route may detour through to dodge other wires. */
    private static final double[] CHANNELS = {9.0, 20.0, 34.0, 52.0};

    private static final String[] CATEGORY_KEYS = {
            "quickwire.blueprint.cat.0",
            "quickwire.blueprint.cat.1",
            "quickwire.blueprint.cat.2",
            "quickwire.blueprint.cat.3"
    };

    private enum Layout {
        RINGS, CHIP
    }

    private record Placed(Node node, double x, double y, double anchorX, double anchorY) {
    }

    /** One block column: either a set of concentric rings or a chip package. */
    private record Pack(boolean rings, double cx, double cy, double inner, double step,
                        double half, double halfH, int count) {
    }

    /** Where a link attaches: the drawn pin, or the node's raw spot when a filter hides it. */
    private record Endpoint(double x, double y, boolean visible) {
    }

    /** Polyline in screen space; every segment is horizontal, vertical or exactly 45 degrees. */
    private record Route(double[] xs, double[] ys, boolean dashed) {
    }

    private BlueprintSnapshot snapshot;
    private final List<Node[]> pendingAdds = new ArrayList<>();
    private final Set<LinkKey> pendingRemoves = new HashSet<>();

    private double panX;
    private double panY;
    private float scale = 8.0F;

    private Node dragFrom;
    private Node hoveredNode;
    private Link hoveredLink;
    private boolean panning;
    private double lastMouseX;
    private double lastMouseY;

    private String wireId = "";
    private String wireColor = "";
    private boolean wirePickerOpen;
    private Node menuNode;
    private int menuX;
    private int menuY;
    private Node pickedSource;

    private Component status = Component.empty();
    private long statusUntil;

    private float minY;
    private float maxY = 1.0F;
    private Layout layout = Layout.RINGS;
    private Button layoutButton;
    private Button boxButton;
    private boolean boxSelect = false;
    /** Pin offsets the player dragged inside a chip package, in pixels along the package side. */
    private final Map<NodeKey, int[]> pinShift = new HashMap<>();
    private Node dragPin;
    private double dragPinStartMouseX;
    private double dragPinStartMouseY;
    private int[] dragPinStartShift = NO_SHIFT;
    /** Chip geometry captured when the drag starts, so it cannot change under the cursor. */
    private double dragPinCenterX;
    private double dragPinCenterY;
    private double dragPinHalf;
    private double dragPinHalfH;
    private int pinVersion;
    private final Map<LinkKey, Route> routes = new LinkedHashMap<>();
    private long routeStamp = Long.MIN_VALUE;
    private float routeScale = -1.0F;
    private int routeW = -1;
    private int routeH = -1;
    private double routePanX;
    private double routePanY;
    private boolean selecting;
    private double selectX;
    private double selectY;
    private double selectEndX;
    private double selectEndY;

    private final boolean[] show = {true, true, false, true};
    private final List<Placed> placed = new ArrayList<>();
    private final Map<NodeKey, Placed> placedByKey = new HashMap<>();
    private final Map<NodeKey, Node> nodeIndex = new HashMap<>();
    private final List<Pack> packs = new ArrayList<>();
    private final Map<String, ItemStack> iconCache = new HashMap<>();

    private Button wireButton;
    private int mouseX = -1;
    private int mouseY = -1;

    public BlueprintScreen(BlueprintSnapshot snapshot) {
        super(Component.translatable("item.eequickwire.grid_blueprint"));
        update(snapshot);
    }

    public static void open(BlueprintSnapshot snapshot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof BlueprintScreen screen) {
            screen.update(snapshot);
        } else {
            minecraft.setScreen(new BlueprintScreen(snapshot));
        }
    }

    public void update(BlueprintSnapshot snapshot) {
        this.snapshot = snapshot;
        this.pendingAdds.removeIf(pair -> node(pair[0].id(), pair[0].pos()) == null
                || node(pair[1].id(), pair[1].pos()) == null);
        this.pendingRemoves.removeIf(key -> node(key.a().id(), key.a().pos()) == null
                || node(key.b().id(), key.b().pos()) == null);
        this.dragFrom = null;
        this.pickedSource = null;
        this.menuNode = null;

        String remembered = snapshot.selectedWire();
        boolean valid = false;
        for (WireOption wire : snapshot.wires()) {
            if (wire.id().equals(remembered)) {
                valid = true;
                break;
            }
        }
        if (valid) {
            this.wireId = remembered;
        } else if (currentWire() == null && !snapshot.wires().isEmpty()) {
            this.wireId = snapshot.wires().get(0).id();
        }
        String color = snapshot.selectedColor();
        this.wireColor = DyeColor.byName(color == null ? "" : color, null) == null ? "" : color;
        this.layout = "chip".equals(snapshot.layout()) ? Layout.CHIP : Layout.RINGS;
        if (!wireDyeable(wireId)) {
            this.wireColor = "";
        }
        if (wireButton != null) {
            wireButton.setMessage(wireLabel());
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (Node node : snapshot.nodes()) {
            min = Math.min(min, node.y());
            max = Math.max(max, node.y());
        }
        this.minY = min == Float.MAX_VALUE ? 0.0F : min;
        this.maxY = max == -Float.MAX_VALUE ? 1.0F : max;

        loadPins(snapshot.pinOffsets());
        pinVersion++;
        routeStamp = Long.MIN_VALUE;
    }

    @Override
    protected void init() {
        int x = 8;
        int y = MAP_TOP + 4;
        for (int i = 0; i < 4; i++) {
            final int index = i;
            addRenderableWidget(Button.builder(categoryLabel(i), b -> {
                show[index] = !show[index];
                b.setMessage(categoryLabel(index));
            }).bounds(x, y + i * 22, SIDEBAR_W, 18).build());
        }

        layoutButton = Button.builder(layoutLabel(), b -> {
            layout = layout == Layout.RINGS ? Layout.CHIP : Layout.RINGS;
            b.setMessage(layoutLabel());
            pinVersion++;
            routeStamp = Long.MIN_VALUE;
            rebuildPlaced();
            // 记住这个选择：下次打开蓝图还是同一套布局
            PacketDistributor.sendToServer(new BlueprintPrefs(wireId, wireColor,
                    layout == Layout.CHIP ? "chip" : "rings"));
        }).bounds(x, y + 4 * 22 + 4, SIDEBAR_W, 18).build();
        addRenderableWidget(layoutButton);

        boxButton = Button.builder(boxLabel(), b -> {
            boxSelect = !boxSelect;
            b.setMessage(boxLabel());
        }).bounds(x, y + 4 * 22 + 26, SIDEBAR_W, 18).build();
        addRenderableWidget(boxButton);

        int row = height - 28;
        addRenderableWidget(Button.builder(Component.literal("-"), b -> changeRadius(-step()))
                .bounds(8, row, 22, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changeRadius(step()))
                .bounds(34, row, 22, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("quickwire.blueprint.apply"), b -> apply())
                .bounds(84, row, 62, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("quickwire.blueprint.undo"), b -> undo())
                .bounds(150, row, 62, 20).build());
        wireButton = Button.builder(wireLabel(), b -> wirePickerOpen = !wirePickerOpen)
                .bounds(216, row, 140, 20).build();
        addRenderableWidget(wireButton);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width - 70, row, 62, 20).build());
    }

    private int step() {
        return hasShiftDown() ? 64 : 16;
    }

    private Component boxLabel() {
        return Component.literal((boxSelect ? "[x] " : "[ ] ")
                + Component.translatable("quickwire.blueprint.boxsel").getString());
    }

    private Component layoutLabel() {
        return Component.translatable(layout == Layout.RINGS
                ? "quickwire.blueprint.layout.rings" : "quickwire.blueprint.layout.chip");
    }

    private Component categoryLabel(int index) {
        return Component.literal((show[index] ? "[x] " : "[ ] ")
                + Component.translatable(CATEGORY_KEYS[index]).getString());
    }

    private WireOption currentWire() {
        for (WireOption wire : snapshot.wires()) {
            if (wire.id().equals(wireId)) {
                return wire;
            }
        }
        return snapshot.wires().isEmpty() ? null : snapshot.wires().get(0);
    }

    private Component wireLabel() {
        WireOption wire = currentWire();
        if (wire == null) {
            return Component.translatable("quickwire.blueprint.wire", Component.literal("-"));
        }
        Component name = Component.translatable(wire.nameKey()).copy()
                .append(Component.literal(" " + lengthLabel(wire.maxLength())));
        if (!wireColor.isEmpty()) {
            name = name.copy().append(Component.literal(" · "))
                    .append(WireCosts.colorLabel(wireColor));
        }
        return Component.translatable("quickwire.blueprint.wire", name);
    }

    private static String lengthLabel(float maxLength) {
        return maxLength > 9999.0F ? "\u221e" : (int) maxLength + "m";
    }

    private ItemStack iconFor(WireOption wire) {
        return iconCache.computeIfAbsent(wire.id(), key -> {
            ResourceLocation id = ResourceLocation.tryParse(wire.itemId());
            if (id == null) {
                return ItemStack.EMPTY;
            }
            return new ItemStack(BuiltInRegistries.ITEM.get(id));
        });
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (dragFrom != null || pickedSource != null) {
            edgePan(mouseX, mouseY);
        }
        rebuildPlaced();

        gui.fill(0, 0, width, height, BG);
        drawGrid(gui);

        hoveredNode = nodeAt(mouseX, mouseY);
        hoveredLink = hoveredNode == null ? linkAt(mouseX, mouseY) : null;

        drawWires(gui);
        drawPackages(gui);
        for (Placed p : placed) {
            drawPin(gui, p);
        }
        if (selecting) {
            drawSelectionBox(gui);
        }

        super.render(gui, mouseX, mouseY, partialTick);

        gui.drawString(font, Component.translatable("quickwire.blueprint.title").getString(), 10, 8, TEXT, false);
        String counts = Component.translatable("quickwire.blueprint.count",
                placed.size(), snapshot.nodes().size(), snapshot.links().size()).getString();
        gui.drawString(font, counts, width - 10 - font.width(counts), 8, TEXT_DIM, false);

        // Header: hint on the left (truncated), legend pinned to the right edge, so the two no
        // longer run into each other.
        Component lowLabel = Component.translatable("quickwire.blueprint.low");
        Component highLabel = Component.translatable("quickwire.blueprint.high");
        int barWidth = 96;
        int legendBarX = width - 10 - font.width(highLabel) - 2 - barWidth;
        int hintRoom = Math.max(70, legendBarX - font.width(lowLabel) - 12 - 10);
        String hint = Component.translatable("quickwire.blueprint.hint").getString();
        gui.drawString(font, font.plainSubstrByWidth(hint, hintRoom), 10, 22, TEXT_DIM, false);
        drawLegend(gui, legendBarX, 24, barWidth, lowLabel, highLabel);

        String range = Component.translatable("quickwire.blueprint.range", snapshot.radius()).getString();
        gui.drawString(font, range, 64, height - 24, TEXT, false);

        drawWirePicker(gui, mouseX, mouseY);
        drawMenu(gui, mouseX, mouseY);

        if (hoveredNode != null && menuNode == null && !wirePickerOpen) {
            drawNodeTooltip(gui, hoveredNode, mouseX, mouseY);
        } else if (hoveredLink != null && menuNode == null && !wirePickerOpen) {
            String text = Component.translatable(hoveredLink.catenary()
                    ? "quickwire.blueprint.link.catenary" : "quickwire.blueprint.link.wire").getString();
            gui.drawString(font, text, mouseX + 8, mouseY - 4, TEXT, true);
        }

        if (!status.getString().isEmpty() && System.currentTimeMillis() < statusUntil) {
            int w = font.width(status);
            gui.drawString(font, status, (width - w) / 2, height - 72, 0xFFFFD75E, true);
        }
    }

    private void drawWires(GuiGraphics gui) {
        ensureRoutes();
        double shiftX = panX - routePanX;
        double shiftY = panY - routePanY;
        int mapBottom = height - 58;
        for (Link link : snapshot.links()) {
            Node a = node(link.id1(), link.pos1());
            Node b = node(link.id2(), link.pos2());
            if (a == null || b == null) {
                continue;
            }
            // A hidden endpoint still gets its wire, otherwise turning a filter off looks like the
            // wire was never connected.
            Endpoint ea = endpoint(a);
            Endpoint eb = endpoint(b);
            if ((ea.x() < MAP_LEFT && eb.x() < MAP_LEFT) || (ea.x() > width && eb.x() > width)
                    || (ea.y() < MAP_TOP && eb.y() < MAP_TOP) || (ea.y() > mapBottom && eb.y() > mapBottom)) {
                continue;
            }
            boolean removing = pendingRemoves.contains(LinkKey.of(a, b));
            boolean focus = a == hoveredNode || b == hoveredNode;
            boolean hidden = !ea.visible() || !eb.visible();
            int color;
            if (removing) {
                color = REMOVING;
            } else if (focus) {
                color = link.color() | 0xFF000000;
            } else if (hidden) {
                color = fade(link.color(), 0x70);
            } else {
                color = dim(link.color());
            }
            int width = wireWidth(link, a, b) + (focus ? 1 : 0);
            Route route = routes.get(LinkKey.of(a, b));
            if (route != null) {
                drawRoute(gui, route, shiftX, shiftY, color, width);
            } else {
                line(gui, ea.x(), ea.y(), eb.x(), eb.y(), color, width);
            }
        }

        for (Node[] pair : pendingAdds) {
            Placed pa = placedByKey.get(NodeKey.of(pair[0]));
            Placed pb = placedByKey.get(NodeKey.of(pair[1]));
            if (pa != null && pb != null) {
                previewWire(gui, pa.x(), pa.y(), pb.x(), pb.y(), PENDING);
            }
        }
        if (dragFrom != null) {
            Placed pa = placedByKey.get(NodeKey.of(dragFrom));
            if (pa != null) {
                previewWire(gui, pa.x(), pa.y(), mouseX, mouseY, PENDING);
            }
        }
        if (pickedSource != null) {
            Placed pa = placedByKey.get(NodeKey.of(pickedSource));
            if (pa != null) {
                previewWire(gui, pa.x(), pa.y(), mouseX, mouseY, PICKED);
            }
        }
    }

    private void drawRoute(GuiGraphics gui, Route route, double shiftX, double shiftY, int color, int width) {
        for (int i = 0; i < route.xs().length - 1; i++) {
            double x1 = route.xs()[i] + shiftX;
            double y1 = route.ys()[i] + shiftY;
            double x2 = route.xs()[i + 1] + shiftX;
            double y2 = route.ys()[i + 1] + shiftY;
            if (route.dashed()) {
                dashedLine(gui, x1, y1, x2, y2, color, width);
            } else {
                line(gui, x1, y1, x2, y2, color, width);
            }
        }
    }

    /** Dashed stroke: used for wires that could not be routed without crossing another one. */
    private void dashedLine(GuiGraphics gui, double x1, double y1, double x2, double y2,
                            int color, int width) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double length = Math.hypot(dx, dy);
        if (length < 1.0) {
            return;
        }
        double dash = 5.0;
        double gap = 4.0;
        double ux = dx / length;
        double uy = dy / length;
        for (double at = 0.0; at < length; at += dash + gap) {
            double end = Math.min(at + dash, length);
            line(gui, x1 + ux * at, y1 + uy * at, x1 + ux * end, y1 + uy * end, color, width);
        }
    }

    /** Pending connections follow the same octilinear rules as real ones, just without dodging. */
    private void previewWire(GuiGraphics gui, double x1, double y1, double x2, double y2, int color) {
        double[] path = layout == Layout.CHIP ? octilinear(x1, y1, x2, y2) : null;
        if (path == null) {
            line(gui, x1, y1, x2, y2, color, 2);
            return;
        }
        for (int i = 0; i + 3 < path.length; i += 2) {
            line(gui, path[i], path[i + 1], path[i + 2], path[i + 3], color, 2);
        }
    }

    // ------------------------------------------------------------------ chip routing

    /** Routes are cached: they only depend on the snapshot, the layout and the zoom level. */
    private void ensureRoutes() {
        long stamp = (long) pinVersion * 31L + System.identityHashCode(snapshot);
        if (routeStamp == stamp && routeScale == scale && routeW == width && routeH == height) {
            return;
        }
        routeStamp = stamp;
        routeScale = scale;
        routeW = width;
        routeH = height;
        routePanX = panX;
        routePanY = panY;
        buildRoutes();
    }

    private void buildRoutes() {
        routes.clear();
        if (layout != Layout.CHIP) {
            return;
        }
        Set<Long> occupied = new HashSet<>();
        List<Link> ordered = new ArrayList<>(snapshot.links());
        // Short wires pick their path first: they have the least room to dodge.
        ordered.sort(Comparator.comparingDouble(this::roughLength));
        for (Link link : ordered) {
            Node a = node(link.id1(), link.pos1());
            Node b = node(link.id2(), link.pos2());
            if (a == null || b == null) {
                continue;
            }
            Endpoint ea = endpoint(a);
            Endpoint eb = endpoint(b);
            if (!ea.visible() || !eb.visible()) {
                continue;
            }
            Route route = pickRoute(ea, eb, occupied);
            routes.put(LinkKey.of(a, b), route);
            markRoute(route, occupied);
        }
    }

    private double roughLength(Link link) {
        Node a = node(link.id1(), link.pos1());
        Node b = node(link.id2(), link.pos2());
        if (a == null || b == null) {
            return 0.0;
        }
        Endpoint ea = endpoint(a);
        Endpoint eb = endpoint(b);
        return Math.abs(ea.x() - eb.x()) + Math.abs(ea.y() - eb.y());
    }

    private Route pickRoute(Endpoint a, Endpoint b, Set<Long> occupied) {
        double ax = a.x();
        double ay = a.y();
        double bx = b.x();
        double by = b.y();

        List<double[]> candidates = new ArrayList<>();
        candidates.add(new double[]{ax, ay, bx, ay, bx, by});
        candidates.add(new double[]{ax, ay, ax, by, bx, by});
        for (double channel : CHANNELS) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double midX = (ax + bx) * 0.5 + sign * channel;
                candidates.add(new double[]{ax, ay, midX, ay, midX, by, bx, by});
                double midY = (ay + by) * 0.5 + sign * channel;
                candidates.add(new double[]{ax, ay, ax, midY, bx, midY, bx, by});
            }
        }
        double[] octilinear = octilinear(ax, ay, bx, by);
        if (octilinear != null) {
            candidates.add(octilinear);
        }
        double[] diagonalFirst = diagonalFirst(ax, ay, bx, by);
        if (diagonalFirst != null) {
            candidates.add(diagonalFirst);
        }

        double bestCost = Double.MAX_VALUE;
        int bestCrossings = 0;
        double[] best = null;
        for (double[] path : candidates) {
            double[] cleaned = clean(path);
            if (cleaned == null) {
                continue;
            }
            int crossings = crossings(cleaned, occupied);
            double cost = crossings * 26.0 + length(cleaned) * 0.02 + bends(cleaned) * 7.0;
            if (cost < bestCost) {
                bestCost = cost;
                bestCrossings = crossings;
                best = cleaned;
            }
        }
        if (best == null) {
            best = new double[]{ax, ay, bx, by};
        }
        int points = best.length / 2;
        double[] xs = new double[points];
        double[] ys = new double[points];
        for (int i = 0; i < points; i++) {
            xs[i] = best[i * 2];
            ys[i] = best[i * 2 + 1];
        }
        return new Route(xs, ys, bestCrossings > 0);
    }

    /** Horizontal / vertical / 45 degree link between two points. */
    private static double[] octilinear(double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        if (Math.abs(dx) < 0.5 && Math.abs(dy) < 0.5) {
            return null;
        }
        double sx = Math.signum(dx);
        double sy = Math.signum(dy);
        if (Math.abs(dx) >= Math.abs(dy)) {
            double span = (Math.abs(dx) - Math.abs(dy)) * 0.5;
            double x1 = ax + sx * span;
            double x2 = x1 + sx * Math.abs(dy);
            return new double[]{ax, ay, x1, ay, x2, by, bx, by};
        }
        double span = (Math.abs(dy) - Math.abs(dx)) * 0.5;
        double y1 = ay + sy * span;
        double y2 = y1 + sy * Math.abs(dx);
        return new double[]{ax, ay, ax, y1, bx, y2, bx, by};
    }

    /** Diagonal as far as possible, then a single straight run into the target. */
    private static double[] diagonalFirst(double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double diagonal = Math.min(Math.abs(dx), Math.abs(dy));
        if (diagonal < CELL) {
            return null;
        }
        double sx = Math.signum(dx);
        double sy = Math.signum(dy);
        double mx = ax + sx * diagonal;
        double my = ay + sy * diagonal;
        if (Math.abs(dx) >= Math.abs(dy)) {
            return new double[]{ax, ay, mx, my, bx, my, bx, by};
        }
        return new double[]{ax, ay, mx, my, mx, by, bx, by};
    }

    /** Drops zero-length segments so scoring and drawing do not see duplicate points. */
    private static double[] clean(double[] path) {
        int n = path.length / 2;
        if (n < 2) {
            return null;
        }
        double[] out = new double[path.length];
        int count = 0;
        for (int i = 0; i < n; i++) {
            double x = path[i * 2];
            double y = path[i * 2 + 1];
            if (count > 0 && Math.hypot(x - out[count * 2 - 2], y - out[count * 2 - 1]) < 0.4) {
                continue;
            }
            out[count * 2] = x;
            out[count * 2 + 1] = y;
            count++;
        }
        if (count < 2) {
            return null;
        }
        return count * 2 == out.length ? out : java.util.Arrays.copyOf(out, count * 2);
    }

    private static double length(double[] path) {
        double total = 0.0;
        for (int i = 0; i + 3 < path.length; i += 2) {
            total += Math.hypot(path[i + 2] - path[i], path[i + 3] - path[i + 1]);
        }
        return total;
    }

    private static int bends(double[] path) {
        int bends = 0;
        int previous = -1;
        for (int i = 0; i + 3 < path.length; i += 2) {
            double dx = path[i + 2] - path[i];
            double dy = path[i + 3] - path[i + 1];
            int direction;
            if (Math.abs(dy) < 0.5) {
                direction = 0;
            } else if (Math.abs(dx) < 0.5) {
                direction = 1;
            } else {
                direction = Math.signum(dx) == Math.signum(dy) ? 2 : 3;
            }
            if (previous >= 0 && direction != previous) {
                bends++;
            }
            previous = direction;
        }
        return bends;
    }

    private static int crossings(double[] path, Set<Long> occupied) {
        if (occupied.isEmpty()) {
            return 0;
        }
        double ax = path[0];
        double ay = path[1];
        double bx = path[path.length - 2];
        double by = path[path.length - 1];
        int hits = 0;
        for (int i = 0; i + 3 < path.length; i += 2) {
            hits += countCells(path[i], path[i + 1], path[i + 2], path[i + 3], occupied, ax, ay, bx, by);
        }
        return hits;
    }

    private static int countCells(double x1, double y1, double x2, double y2, Set<Long> occupied,
                                  double ax, double ay, double bx, double by) {
        double total = Math.hypot(x2 - x1, y2 - y1);
        int steps = Math.max(1, (int) Math.ceil(total / CELL));
        int hits = 0;
        long last = Long.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = x1 + (x2 - x1) * t;
            double y = y1 + (y2 - y1) * t;
            if (Math.hypot(x - ax, y - ay) < CELL * 1.7 || Math.hypot(x - bx, y - by) < CELL * 1.7) {
                continue;
            }
            long key = cellKey((int) Math.floor(x / CELL), (int) Math.floor(y / CELL));
            if (key == last) {
                continue;
            }
            last = key;
            if (occupied.contains(key)) {
                hits++;
            }
        }
        return hits;
    }

    private static void markRoute(Route route, Set<Long> occupied) {
        int n = route.xs().length;
        double ax = route.xs()[0];
        double ay = route.ys()[0];
        double bx = route.xs()[n - 1];
        double by = route.ys()[n - 1];
        for (int i = 0; i + 1 < n; i++) {
            double x1 = route.xs()[i];
            double y1 = route.ys()[i];
            double x2 = route.xs()[i + 1];
            double y2 = route.ys()[i + 1];
            double total = Math.hypot(x2 - x1, y2 - y1);
            int steps = Math.max(1, (int) Math.ceil(total / CELL));
            for (int step = 0; step <= steps; step++) {
                double t = (double) step / steps;
                double x = x1 + (x2 - x1) * t;
                double y = y1 + (y2 - y1) * t;
                if (Math.hypot(x - ax, y - ay) < CELL * 1.7 || Math.hypot(x - bx, y - by) < CELL * 1.7) {
                    continue;
                }
                occupied.add(cellKey((int) Math.floor(x / CELL), (int) Math.floor(y / CELL)));
            }
        }
    }

    /** Ring layout: the lower a wire sits, the fatter it is drawn, so heights read at a glance. */
    private int wireWidth(Link link, Node a, Node b) {
        if (layout != Layout.RINGS) {
            return link.catenary() ? 2 : 1;
        }
        float low = Math.min(a.y(), b.y());
        float t = maxY - minY < 0.01F ? 0.5F : Mth.clamp((low - minY) / (maxY - minY), 0.0F, 1.0F);
        int width = 1 + Math.round((1.0F - t) * 2.0F);
        return link.catenary() ? Math.max(width, 2) : width;
    }

    private Endpoint endpoint(Node node) {
        Placed p = placedByKey.get(NodeKey.of(node));
        if (p != null) {
            return new Endpoint(p.x(), p.y(), true);
        }
        return new Endpoint(sxRaw(node), syRaw(node), false);
    }

    private void line(GuiGraphics gui, double x1, double y1, double x2, double y2, int color, int thickness) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double length = Math.max(Math.abs(dx), Math.abs(dy));
        if (length < 1.0) {
            // Degenerate link: both ends land on the same pixel, so draw a marker instead of nothing.
            int px = (int) Math.round(x1);
            int py = (int) Math.round(y1);
            gui.fill(px - 1, py - 1, px + 2, py + 2, color);
            return;
        }
        // Most wires run along an axis: fill them in one go instead of hundreds of segments.
        if (Math.abs(dy) <= 1.0) {
            int y0 = (int) Math.round((y1 + y2) * 0.5);
            gui.fill((int) Math.round(Math.min(x1, x2)), y0,
                    (int) Math.round(Math.max(x1, x2)) + thickness, y0 + thickness, color);
            return;
        }
        if (Math.abs(dx) <= 1.0) {
            int x0 = (int) Math.round((x1 + x2) * 0.5);
            gui.fill(x0, (int) Math.round(Math.min(y1, y2)),
                    x0 + thickness, (int) Math.round(Math.max(y1, y2)) + thickness, color);
            return;
        }
        int step = length > 300.0 ? 3 : (length > 120.0 ? 2 : 1);
        int segments = (int) Math.ceil(length / step);
        double sx = dx / segments;
        double sy = dy / segments;
        for (int i = 0; i < segments; i++) {
            double ax = x1 + sx * i;
            double ay = y1 + sy * i;
            double bx = ax + sx;
            double by = ay + sy;
            int px0 = (int) Math.round(Math.min(ax, bx));
            int py0 = (int) Math.round(Math.min(ay, by));
            int px1 = (int) Math.round(Math.max(ax, bx)) + thickness;
            int py1 = (int) Math.round(Math.max(ay, by)) + thickness;
            gui.fill(px0, py0, px1, py1, color);
        }
    }

    /** Blends a wire colour towards the background so idle wires stay quiet. */
    /** Same colour, mostly transparent: used for wires whose far end is hidden by a filter. */
    private static int fade(int rgb, int alpha) {
        return ((alpha & 0xFF) << 24) | (rgb & 0xFFFFFF);
    }

    private static int dim(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return 0xFF000000 | ((r * 45 / 100) << 16) | ((g * 45 / 100) << 8) | (b * 45 / 100);
    }

    /** Scrolls the view while a wire is being dragged near an edge of the map. */
    private void edgePan(int mouseX, int mouseY) {
        if (mouseX < MAP_LEFT || mouseY < MAP_TOP || mouseY > height - 58 || mouseX > width) {
            return;
        }
        double dx = 0.0;
        double dy = 0.0;
        if (mouseX < MAP_LEFT + EDGE_BAND) {
            dx = (MAP_LEFT + EDGE_BAND - mouseX) / (double) EDGE_BAND;
        } else if (mouseX > width - EDGE_BAND) {
            dx = -(mouseX - (width - EDGE_BAND)) / (double) EDGE_BAND;
        }
        if (mouseY < MAP_TOP + EDGE_BAND) {
            dy = (MAP_TOP + EDGE_BAND - mouseY) / (double) EDGE_BAND;
        } else if (mouseY > height - 58 - EDGE_BAND) {
            dy = -(mouseY - (height - 58 - EDGE_BAND)) / (double) EDGE_BAND;
        }
        // 越靠边越快，但整体放慢（原来固定 6px/帧，一碰边地图就飞了）。
        dx = Mth.clamp(dx, -1.0, 1.0);
        dy = Mth.clamp(dy, -1.0, 1.0);
        double speed = 2.6;
        panX += Math.copySign(dx * dx, dx) * speed;
        panY += Math.copySign(dy * dy, dy) * speed;
    }

    /**
     * Multi-node columns get a package: concentric rings with the highest node innermost, or a
     * chip body with pins on the side the node actually points at.
     */
    private void drawPackages(GuiGraphics gui) {
        if (scale < 3.0F) {
            return;
        }
        for (Pack pack : packs) {
            if (pack.count() < 2) {
                continue;
            }
            int cx = (int) Math.round(pack.cx());
            int cy = (int) Math.round(pack.cy());
            int reach = (int) Math.round(pack.rings()
                    ? pack.inner() + (pack.count() - 1) * pack.step()
                    : Math.max(pack.half(), pack.halfH()) + 14);
            if (cx + reach < MAP_LEFT || cx - reach > width
                    || cy + reach < MAP_TOP || cy - reach > height - 46) {
                continue;
            }
            if (pack.rings()) {
                for (int i = 0; i < pack.count(); i++) {
                    ring(gui, cx, cy, (int) Math.round(pack.inner() + i * pack.step()), 0x66FFFFFF);
                }
            } else {
                int half = (int) Math.round(pack.half());
                int halfH = (int) Math.round(pack.halfH());
                gui.fill(cx - half, cy - halfH, cx + half + 1, cy + halfH + 1, CHIP_BODY);
                gui.fill(cx - half, cy - halfH, cx + half + 1, cy - halfH + 1, CHIP_EDGE);
                gui.fill(cx - half, cy + halfH, cx + half + 1, cy + halfH + 1, CHIP_EDGE);
                gui.fill(cx - half, cy - halfH, cx - half + 1, cy + halfH + 1, CHIP_EDGE);
                gui.fill(cx + half, cy - halfH, cx + half + 1, cy + halfH + 1, CHIP_EDGE);
            }
        }
    }

    /** One-pixel circle outline, used for the concentric layout. */
    private void ring(GuiGraphics gui, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int span = (int) Math.round(Math.sqrt(Math.max(0, radius * radius - dy * dy)));
            gui.fill(cx - span, cy + dy, cx - span + 1, cy + dy + 1, color);
            gui.fill(cx + span, cy + dy, cx + span + 1, cy + dy + 1, color);
        }
    }

    private void drawPin(GuiGraphics gui, Placed p) {
        int x = (int) Math.round(p.x());
        int y = (int) Math.round(p.y());
        if (x < MAP_LEFT - 6 || y < MAP_TOP - 6 || x > width + 6 || y > height - 52) {
            return;
        }
        int ax = (int) Math.round(p.anchorX());
        int ay = (int) Math.round(p.anchorY());
        if (ax != x || ay != y) {
            line(gui, ax, ay, x, y, COLUMN_EDGE, 1);
        }
        int radius = (int) Math.round(Mth.clamp(scale * 0.28F, 2.0F, 4.0F));
        boolean focused = p.node() == pickedSource || p.node() == dragFrom || p.node() == hoveredNode;
        int outline = p.node() == pickedSource || p.node() == dragFrom ? PICKED
                : (p.node() == hoveredNode ? HOVER : 0xFF05080A);
        circle(gui, x, y, radius + 2, BG);
        circle(gui, x, y, radius + 1, outline);
        circle(gui, x, y, radius, 0xFF000000 | heightColor(p.node()));
        if (focused) {
            circle(gui, x, y, radius + 3, 0x33FFFFFF);
        }
    }

    private void circle(GuiGraphics gui, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            double span = Math.sqrt((radius + 0.5) * (radius + 0.5) - (double) dy * dy) - 0.5;
            int dx = (int) Math.round(span);
            gui.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    private void drawGrid(GuiGraphics gui) {
        float step = 8.0F * scale;
        if (step < 12) {
            return;
        }
        double ox = mapCx() + panX - (snapshot.center().getX() + 0.5) * scale;
        double oy = mapCy() + panY - (snapshot.center().getZ() + 0.5) * scale;
        double startX = ((ox % step) + step) % step;
        int bottom = height - 58;
        for (double x = startX; x < width; x += step) {
            if (x >= MAP_LEFT) {
                gui.fill((int) x, MAP_TOP, (int) x + 1, bottom, GRID);
            }
        }
        double startY = ((oy % step) + step) % step;
        for (double y = startY; y < bottom; y += step) {
            if (y >= MAP_TOP) {
                gui.fill(MAP_LEFT, (int) y, width, (int) y + 1, GRID);
            }
        }
    }

    private void drawLegend(GuiGraphics gui, int barX, int y, int barWidth,
                            Component lowLabel, Component highLabel) {
        int steps = barWidth / 2;
        for (int i = 0; i < steps; i++) {
            float t = i / (float) Math.max(1, steps - 1);
            int color = 0xFF000000 | Mth.hsvToRgb(Mth.lerp(t, 0.55F, 0.0F), 0.65F, 1.0F);
            gui.fill(barX + i * 2, y, barX + i * 2 + 2, y + 5, color);
        }
        gui.drawString(font, lowLabel, barX - font.width(lowLabel) - 4, y - 1, TEXT_DIM, false);
        gui.drawString(font, highLabel, barX + barWidth + 2, y - 1, TEXT_DIM, false);
    }

    private void drawNodeTooltip(GuiGraphics gui, Node node, int mouseX, int mouseY) {
        String name = node.name();
        String coords = node.pos().getX() + ", " + node.pos().getY() + ", " + node.pos().getZ()
                + "  (#" + node.id() + ")";
        int w = Math.max(font.width(name), font.width(coords)) + 8;
        int x = mouseX + 8;
        int y = mouseY - 14;
        gui.fill(x - 2, y - 2, x + w, y + 22, 0xF00A0E12);
        gui.fill(x - 2, y - 2, x + w, y - 1, PANEL_EDGE);
        gui.drawString(font, name, x + 2, y + 1, TEXT, false);
        gui.drawString(font, coords, x + 2, y + 11, TEXT_DIM, false);
    }

    private void drawWirePicker(GuiGraphics gui, int mouseX, int mouseY) {
        if (!wirePickerOpen) {
            return;
        }
        List<WireOption> wires = snapshot.wires();
        int[] rect = wirePickerRect();
        panel(gui, rect);

        for (int i = 0; i < wires.size(); i++) {
            WireOption wire = wires.get(i);
            int cx = cellX(rect, i);
            int cy = cellY(rect, i);
            boolean hovered = mouseX >= cx && mouseX < cx + 24 && mouseY >= cy && mouseY < cy + 24;
            if (hovered) {
                gui.fill(cx, cy, cx + 24, cy + 24, 0x30FFFFFF);
            }
            if (wire.id().equals(wireId)) {
                gui.fill(cx, cy + 22, cx + 24, cy + 24, PICKED);
            }
            ItemStack icon = iconFor(wire);
            if (!icon.isEmpty()) {
                gui.renderItem(icon, cx + 4, cy + 3);
            }
            if (hovered) {
                Component name = Component.translatable(wire.nameKey()).copy()
                        .append(Component.literal("  " + lengthLabel(wire.maxLength())));
                gui.renderTooltip(font, name, mouseX, mouseY);
            }
        }

        // Colour strip for the insulated families: vanilla dye items, last cell means "no dye".
        int top = dyeTop(rect);
        gui.fill(rect[0] + 4, top - 3, rect[2] - 4, top - 2, 0x33FFFFFF);
        if (!wireDyeable(wireId)) {
            String note = Component.translatable("quickwire.blueprint.nodye").getString();
            gui.drawString(font, font.plainSubstrByWidth(note, rect[2] - rect[0] - 8),
                    rect[0] + 4, top + 6, TEXT_DIM, false);
            return;
        }
        for (int i = 0; i < DYE_CELLS; i++) {
            int cx = dyeCellX(rect, i);
            int cy = dyeCellY(rect, i);
            int size = DYE_CELL;
            gui.fill(cx, cy, cx + size, cy + size, SLOT);
            boolean hovered = mouseX >= cx && mouseX < cx + size && mouseY >= cy && mouseY < cy + size;
            boolean chosen;
            ItemStack icon;
            String label;
            if (i == DYE_CELLS - 1) {
                icon = new ItemStack(Items.BARRIER);
                chosen = wireColor.isEmpty();
                label = Component.translatable("quickwire.dye.clear").getString();
            } else {
                DyeColor dye = DyeColor.values()[i];
                icon = new ItemStack(WireCosts.dyeItem(dye));
                chosen = dye.getSerializedName().equals(wireColor);
                label = WireCosts.colorLabel(dye.getSerializedName()).getString();
            }
            gui.renderItem(icon, cx, cy);
            if (chosen) {
                gui.fill(cx, cy, cx + size, cy + 1, PICKED);
                gui.fill(cx, cy + size - 1, cx + size, cy + size, PICKED);
                gui.fill(cx, cy, cx + 1, cy + size, PICKED);
                gui.fill(cx + size - 1, cy, cx + size, cy + size, PICKED);
            } else if (hovered) {
                gui.fill(cx, cy, cx + size, cy + 1, 0xFFFFFFFF);
                gui.fill(cx, cy + size - 1, cx + size, cy + size, 0xFFFFFFFF);
            }
            if (hovered) {
                gui.drawString(font, label, mouseX + 8, mouseY - 8, TEXT, true);
            }
        }
    }

    private void panel(GuiGraphics gui, int[] rect) {
        gui.fill(rect[0], rect[1], rect[2], rect[3], PANEL_FILL);
        gui.fill(rect[0], rect[1], rect[2], rect[1] + 1, PANEL_EDGE);
        gui.fill(rect[0], rect[3] - 1, rect[2], rect[3], PANEL_EDGE);
        gui.fill(rect[0], rect[1], rect[0] + 1, rect[3], PANEL_EDGE);
        gui.fill(rect[2] - 1, rect[1], rect[2], rect[3], PANEL_EDGE);
    }

    private void drawMenu(GuiGraphics gui, int mouseX, int mouseY) {
        if (menuNode == null) {
            return;
        }
        int[] rect = menuRect();
        panel(gui, rect);
        for (int i = 0; i < menuRows(); i++) {
            int rowY = rect[1] + 3 + i * 14;
            boolean hovered = mouseX >= rect[0] && mouseX < rect[2] && mouseY >= rowY && mouseY < rowY + 14;
            if (hovered) {
                gui.fill(rect[0] + 1, rowY, rect[2] - 1, rowY + 14, 0x30FFFFFF);
            }
            gui.drawString(font, menuLabel(i).getString(), rect[0] + 5, rowY + 3, TEXT, false);
        }
    }

    private int menuRows() {
        return pickedSource == null ? 1 : 2;
    }

    private Component menuLabel(int index) {
        return Component.translatable(index == 0
                ? "quickwire.blueprint.menu.select" : "quickwire.blueprint.menu.clear");
    }

    private int[] menuRect() {
        int w = 86;
        int h = 3 + menuRows() * 14 + 2;
        int x = Math.min(menuX + 4, width - w - 4);
        int y = Math.min(menuY + 4, height - h - 4);
        return new int[]{x, y, x + w, y + h};
    }

    private int[] wirePickerRect() {
        int count = Math.max(1, snapshot.wires().size());
        int w = Math.max(4 * WIRE_CELL + 8, DYE_COLUMNS * DYE_CELL + 8);
        int h = 8 + wireRows() * WIRE_CELL + 6 + 2 * DYE_CELL;
        int x = Math.max(4, Math.min(216, width - w - 4));
        int y = height - 32 - h;
        return new int[]{x, y, x + w, y + h};
    }

    private int wireRows() {
        return (Math.max(1, snapshot.wires().size()) + 3) / 4;
    }

    private int cellX(int[] rect, int index) {
        return rect[0] + 4 + (index % 4) * WIRE_CELL;
    }

    private int cellY(int[] rect, int index) {
        return rect[1] + 4 + (index / 4) * WIRE_CELL;
    }

    private int dyeTop(int[] rect) {
        return rect[1] + 4 + wireRows() * WIRE_CELL + 6;
    }

    private int dyeCellX(int[] rect, int index) {
        return rect[0] + 4 + (index % DYE_COLUMNS) * DYE_CELL;
    }

    private int dyeCellY(int[] rect, int index) {
        return dyeTop(rect) + (index / DYE_COLUMNS) * DYE_CELL;
    }

    private static boolean wireDyeable(String id) {
        if (id == null || id.isEmpty()) {
            return false;
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return false;
        }
        try {
            return CEERegistries.WIRE_TYPE.get(key) instanceof WireType.Dyeable;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int heightColor(Node node) {
        float t = maxY - minY < 0.01F ? 0.5F : (node.y() - minY) / (maxY - minY);
        return Mth.hsvToRgb(Mth.lerp(t, 0.55F, 0.0F), 0.65F, 1.0F);
    }

    private double mapCx() {
        return (MAP_LEFT + width) / 2.0;
    }

    private double mapCy() {
        return (MAP_TOP + height - 58) / 2.0;
    }

    private double px(double worldX) {
        return mapCx() + panX + (worldX - (snapshot.center().getX() + 0.5)) * scale;
    }

    private double py(double worldZ) {
        return mapCy() + panY + (worldZ - (snapshot.center().getZ() + 0.5)) * scale;
    }

    private double sxRaw(Node node) {
        return px(node.x());
    }

    private double syRaw(Node node) {
        return py(node.z());
    }

    private boolean visible(Node node) {
        return node.category() >= 0 && node.category() < show.length && show[node.category()];
    }

    private void rebuildPlaced() {
        placed.clear();
        placedByKey.clear();
        packs.clear();
        nodeIndex.clear();
        for (Node node : snapshot.nodes()) {
            nodeIndex.put(NodeKey.of(node), node);
        }

        // Group by world position: all nodes of one block (or of one pole column) share a package.
        List<List<Node>> groups = new ArrayList<>();
        List<double[]> anchors = new ArrayList<>();
        Map<Long, List<Integer>> buckets = new HashMap<>();
        for (Node node : snapshot.nodes()) {
            if (!visible(node)) {
                continue;
            }
            int bx = (int) Math.floor(node.x() / CLUSTER_BUCKET);
            int bz = (int) Math.floor(node.z() / CLUSTER_BUCKET);
            int hit = -1;
            double best = CLUSTER_RADIUS;
            for (int ox = -1; ox <= 1; ox++) {
                for (int oz = -1; oz <= 1; oz++) {
                    for (int index : buckets.getOrDefault(cellKey(bx + ox, bz + oz), List.of())) {
                        double[] anchor = anchors.get(index);
                        double distance = Math.hypot(node.x() - anchor[0], node.z() - anchor[1]);
                        if (distance <= best) {
                            best = distance;
                            hit = index;
                        }
                    }
                }
            }
            if (hit < 0) {
                hit = groups.size();
                groups.add(new ArrayList<>());
                anchors.add(new double[]{node.x(), node.z()});
                buckets.computeIfAbsent(cellKey(bx, bz), k -> new ArrayList<>()).add(hit);
            }
            groups.get(hit).add(node);
        }

        double inner = Mth.clamp(scale * 0.38, 5.0, 14.0);
        double stepR = Mth.clamp(scale * 0.32, 3.5, 10.0);
        double minHalf = Math.max(5.0, scale * 0.42);
        double maxHalf = Mth.clamp(scale * 1.2, 12.0, 46.0);

        int total = groups.size();
        double[] cxs = new double[total];
        double[] cys = new double[total];
        for (int gi = 0; gi < total; gi++) {
            cxs[gi] = px(anchors.get(gi)[0]);
            cys[gi] = py(anchors.get(gi)[1]);
        }

        // Chip bodies grow into the free space around them, so isolated packages stay readable
        // without ever swallowing the neighbouring ones.
        double[] nearest = new double[total];
        for (int i = 0; i < total; i++) {
            nearest[i] = Double.MAX_VALUE;
        }
        for (int i = 0; i < total; i++) {
            for (int j = i + 1; j < total; j++) {
                double distance = Math.hypot(cxs[i] - cxs[j], cys[i] - cys[j]);
                if (distance < nearest[i]) {
                    nearest[i] = distance;
                }
                if (distance < nearest[j]) {
                    nearest[j] = distance;
                }
            }
        }

        Map<NodeKey, List<Node>> peers = new HashMap<>();
        for (Link link : snapshot.links()) {
            Node first = node(link.id1(), link.pos1());
            Node second = node(link.id2(), link.pos2());
            if (first == null || second == null) {
                continue;
            }
            peers.computeIfAbsent(NodeKey.of(first), k -> new ArrayList<>()).add(second);
            peers.computeIfAbsent(NodeKey.of(second), k -> new ArrayList<>()).add(first);
        }

        for (int gi = 0; gi < total; gi++) {
            List<Node> group = groups.get(gi);
            // Highest node first: rings nest from the inside out, chip pins run top to bottom.
            group.sort(Comparator.comparingDouble(Node::y).reversed());
            int count = group.size();
            double cx = cxs[gi];
            double cy = cys[gi];
            double half = nearest[gi] == Double.MAX_VALUE
                    ? maxHalf : Mth.clamp(nearest[gi] * 0.32, minHalf, maxHalf);
            double pinLen = Mth.clamp(half * 0.32, 3.0, 10.0);

            if (count < 2) {
                Node only = group.get(0);
                Placed pin = new Placed(only, cx, cy, cx, cy);
                placed.add(pin);
                placedByKey.put(NodeKey.of(only), pin);
                packs.add(new Pack(layout == Layout.RINGS, cx, cy, inner, stepR, half, half * 0.72, 1));
                continue;
            }

            if (layout == Layout.RINGS) {
                for (int i = 0; i < count; i++) {
                    Node node = group.get(i);
                    double radius = inner + i * stepR;
                    double angle = angleOf(node);
                    if (Double.isNaN(angle)) {
                        angle = -Math.PI / 2.0;
                    }
                    double x = cx + Math.cos(angle) * radius;
                    double y = cy + Math.sin(angle) * radius;
                    Placed pin = new Placed(node, x, y, x, y);
                    placed.add(pin);
                    placedByKey.put(NodeKey.of(node), pin);
                }
                packs.add(new Pack(true, cx, cy, inner, stepR, half, half * 0.72, count));
            } else {
                // Pins are spread evenly down the two vertical sides. Which side a pin goes on, and
                // its order top to bottom, follow the wires instead of the node's own angle: that
                // keeps the routed lines from crossing each other without a reason.
                List<Node> left = new ArrayList<>();
                List<Node> right = new ArrayList<>();
                Map<NodeKey, Double> barycenter = new HashMap<>();
                int alternate = 0;
                for (Node node : group) {
                    List<Node> linked = peers.getOrDefault(NodeKey.of(node), List.of());
                    double sumX = 0.0;
                    double sumY = 0.0;
                    for (Node peer : linked) {
                        sumX += sxRaw(peer) - cx;
                        sumY += syRaw(peer);
                    }
                    barycenter.put(NodeKey.of(node), linked.isEmpty() ? -syRaw(node) : sumY / linked.size());
                    if (linked.isEmpty()) {
                        (alternate++ % 2 == 0 ? left : right).add(node);
                    } else if (sumX >= 0.0) {
                        right.add(node);
                    } else {
                        left.add(node);
                    }
                }
                Comparator<Node> byBarycenter =
                        Comparator.comparingDouble(node -> barycenter.getOrDefault(NodeKey.of(node), 0.0));
                left.sort(byBarycenter);
                right.sort(byBarycenter);

                int perSide = Math.max(left.size(), right.size());
                double gap = Mth.clamp(scale * 0.6, 8.0, 16.0);
                double halfH = Math.max(half * 0.72, (perSide - 1) * gap / 2.0 + 5.0);
                for (int pass = 0; pass < 2; pass++) {
                    List<Node> side = pass == 0 ? left : right;
                    boolean leftSide = pass == 0;
                    for (int i = 0; i < side.size(); i++) {
                        Node node = side.get(i);
                        int[] shift = pinShiftOf(node);
                        double baseX = cx + (leftSide ? -(half + pinLen) : (half + pinLen));
                        double baseY = cy + (i - (side.size() - 1) / 2.0) * gap;
                        double tipX = baseX;
                        double tipY = baseY;
                        if (shift != NO_SHIFT) {
                            if (shift.length > 2) {
                                // 旧格式：偏移是相对"默认槽位"的像素量。首次布局时换算成
                                // 相对芯片中心的比例，之后缩放就不会再漂。
                                double px = (baseX - cx) + shift[0] / 1000.0;
                                double py = (baseY - cy) + shift[1] / 1000.0;
                                shift = new int[]{(int) Math.round(px / half * 1000.0),
                                        (int) Math.round(py / half * 1000.0)};
                                pinShift.put(NodeKey.of(node), shift);
                            }
                            // 位置 = 芯片中心 + 半宽千分比 × 当前半宽：芯片缩放时引脚同步缩放。
                            tipX = cx + shift[0] / 1000.0 * half;
                            tipY = cy + shift[1] / 1000.0 * half;
                            // 存储值必须和画出来的位置一致：越界的老数据就地夹回去，
                            // 否则"画的被夹住、存的还更大"，再拖就再也拖不动了。
                            double limitX = (half + pinLen * 2.4) / half * 1000.0;
                            double limitY = (halfH + gap) / half * 1000.0;
                            double keptX = Mth.clamp(shift[0], -limitX, limitX);
                            double keptY = Mth.clamp(shift[1], -limitY, limitY);
                            if (Math.abs(keptX - shift[0]) > 0.5 || Math.abs(keptY - shift[1]) > 0.5) {
                                shift = new int[]{(int) Math.round(keptX), (int) Math.round(keptY)};
                                pinShift.put(NodeKey.of(node), shift);
                                tipX = cx + shift[0] / 1000.0 * half;
                                tipY = cy + shift[1] / 1000.0 * half;
                            }
                        }
                        // Dragged pins may sit anywhere around the box, not just on its two sides.
                        tipX = Mth.clamp(tipX, cx - half - pinLen * 2.4, cx + half + pinLen * 2.4);
                        tipY = Mth.clamp(tipY, cy - halfH - gap, cy + halfH + gap);
                        Placed pin = pinAround(cx, cy, half, halfH, tipX, tipY, node);
                        placed.add(pin);
                        placedByKey.put(NodeKey.of(node), pin);
                    }
                }
                packs.add(new Pack(false, cx, cy, inner, stepR, half, halfH, count));
            }
        }
    }

    private int[] pinShiftOf(Node node) {
        return pinShift.getOrDefault(NodeKey.of(node), NO_SHIFT);
    }

    /**
     * Places a pin at the dragged spot: when it sits outside the package the stub starts on the
     * border and points at it, so a pin can be parked on any side of the box.
     */
    private static Placed pinAround(double cx, double cy, double half, double halfH,
                                    double tipX, double tipY, Node node) {
        double dx = tipX - cx;
        double dy = tipY - cy;
        double distance = Math.hypot(dx, dy);
        if (distance < 1.0) {
            return new Placed(node, cx, cy, cx, cy);
        }
        double[] edge = edgePoint(cx, cy, half, halfH, Math.atan2(dy, dx));
        if (Math.hypot(edge[0] - cx, edge[1] - cy) >= distance) {
            return new Placed(node, tipX, tipY, tipX, tipY);
        }
        return new Placed(node, tipX, tipY, edge[0], edge[1]);
    }

    private void loadPins(String data) {
        pinShift.clear();
        if (data == null || data.isEmpty()) {
            return;
        }
        // v4：位置 = 相对芯片中心的偏移，单位是"芯片半宽的千分之一"（与缩放完全无关）。
        // v3：半宽千分比（旧的相对槽位偏移）；v2：千分之一格；更老：屏幕像素。
        int legacy = 0;
        if (data.startsWith("v4|")) {
            data = data.substring(3);
        } else if (data.startsWith("v3|")) {
            data = data.substring(3);
            legacy = 3;
        } else if (data.startsWith("v2|")) {
            data = data.substring(3);
            legacy = 2;
        } else {
            legacy = 1;
        }
        for (String entry : data.split("\\|")) {
            int split = entry.lastIndexOf('=');
            if (split <= 0) {
                continue;
            }
            String[] parts = entry.substring(0, split).split(",");
            if (parts.length != 4) {
                continue;
            }
            try {
                BlockPos pos = new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                        Integer.parseInt(parts[2]));
                String[] offsets = entry.substring(split + 1).split(",");
                double dx = 0.0;
                double dy = 0.0;
                if (offsets.length >= 2) {
                    dx = Double.parseDouble(offsets[0].trim());
                    dy = Double.parseDouble(offsets[1].trim());
                } else if (offsets.length == 1 && !offsets[0].isEmpty()) {
                    dy = Double.parseDouble(offsets[0].trim());
                }
                NodeKey key = new NodeKey(pos, Integer.parseInt(parts[3]));
                if (legacy == 0) {
                    pinShift.put(key, new int[]{(int) Math.round(dx), (int) Math.round(dy)});
                } else {
                    // 旧格式统一折算成"默认芯片半宽(12px)下的像素偏移"（存千分之一像素），
                    // 标记第 3 位，等首次布局时再换算成相对芯片中心的比例。
                    double unit = legacy == 3 ? 12.0 : (legacy == 2 ? 8.0 : 1000.0);
                    pinShift.put(key, new int[]{(int) Math.round(dx * unit),
                            (int) Math.round(dy * unit), 1});
                }
            } catch (NumberFormatException ignored) {
                // A single malformed entry must not lose the rest of the layout.
            }
        }
    }

    private String encodePins() {
        StringBuilder sb = new StringBuilder("v4|");
        int written = 0;
        for (Map.Entry<NodeKey, int[]> entry : pinShift.entrySet()) {
            int[] shift = entry.getValue();
            if (shift[0] == 0 && shift[1] == 0) {
                continue;
            }
            if (written++ > 0) {
                sb.append('|');
            }
            NodeKey key = entry.getKey();
            sb.append(key.pos().getX()).append(',').append(key.pos().getY()).append(',')
                    .append(key.pos().getZ()).append(',').append(key.id())
                    .append('=').append(shift[0]).append(',').append(shift[1]);
        }
        return written == 0 ? "" : sb.toString();
    }

    /** Angle of a node around its block centre in the top-down view; NaN when it sits dead centre. */
    private static double angleOf(Node node) {
        double dx = node.x() - (node.pos().getX() + 0.5);
        double dz = node.z() - (node.pos().getZ() + 0.5);
        if (dx * dx + dz * dz < 0.0025) {
            return Double.NaN;
        }
        return Math.atan2(dz, dx);
    }


    /** Where a ray leaving the package centre crosses the chip body. */
    private static double[] edgePoint(double cx, double cy, double halfW, double halfH, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double tx = Math.abs(cos) < 1.0E-6 ? Double.MAX_VALUE : halfW / Math.abs(cos);
        double ty = Math.abs(sin) < 1.0E-6 ? Double.MAX_VALUE : halfH / Math.abs(sin);
        double t = Math.min(tx, ty);
        return new double[]{cx + cos * t, cy + sin * t};
    }

    private static long cellKey(int x, int y) {
        return ((long) x << 32) ^ (y & 0xFFFFFFFFL);
    }

    private Node nodeAt(double mouseX, double mouseY) {
        Node best = null;
        double bestDistance = Math.max(6.0, scale * 0.7);
        for (Placed p : placed) {
            double dx = p.x() - mouseX;
            double dy = p.y() - mouseY;
            double distance = Math.sqrt(dx * dx + dy * dy);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = p.node();
            }
        }
        return best;
    }

    private Link linkAt(double mouseX, double mouseY) {
        ensureRoutes();
        Link best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Link link : snapshot.links()) {
            Node a = node(link.id1(), link.pos1());
            Node b = node(link.id2(), link.pos2());
            if (a == null || b == null) {
                continue;
            }
            Endpoint ea = endpoint(a);
            Endpoint eb = endpoint(b);
            double distance = distanceToWire(link, a, b, mouseX, mouseY);
            double tolerance = 1.5 + 0.8 * wireWidth(link, a, b);
            if (distance < tolerance && distance < bestDistance) {
                bestDistance = distance;
                best = link;
            }
        }
        return best;
    }

    /** Distance from a point to a wire, following its routed path when there is one. */
    private double distanceToWire(Link link, Node a, Node b, double x, double y) {
        Route route = routes.get(LinkKey.of(a, b));
        if (route == null) {
            Endpoint ea = endpoint(a);
            Endpoint eb = endpoint(b);
            return distanceToSegment(x, y, ea.x(), ea.y(), eb.x(), eb.y());
        }
        double shiftX = panX - routePanX;
        double shiftY = panY - routePanY;
        double best = Double.MAX_VALUE;
        for (int i = 0; i + 1 < route.xs().length; i++) {
            double distance = distanceToSegment(x, y,
                    route.xs()[i] + shiftX, route.ys()[i] + shiftY,
                    route.xs()[i + 1] + shiftX, route.ys()[i + 1] + shiftY);
            best = Math.min(best, distance);
        }
        return best;
    }

    private static double distanceToSegment(double px, double py, double x1, double y1, double x2, double y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double lengthSqr = dx * dx + dy * dy;
        if (lengthSqr < 0.0001) {
            return Math.hypot(px - x1, py - y1);
        }
        double t = ((px - x1) * dx + (py - y1) * dy) / lengthSqr;
        t = Mth.clamp(t, 0.0, 1.0);
        return Math.hypot(px - (x1 + dx * t), py - (y1 + dy * t));
    }

    private Node node(int id, BlockPos pos) {
        Node indexed = nodeIndex.get(new NodeKey(pos, id));
        if (indexed != null) {
            return indexed;
        }
        for (Node node : snapshot.nodes()) {
            if (node.id() == id && node.pos().equals(pos)) {
                return node;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            menuNode = null;
            return true;
        }

        if (wirePickerOpen) {
            int[] rect = wirePickerRect();
            if (mouseX >= rect[0] && mouseX < rect[2] && mouseY >= rect[1] && mouseY < rect[3]) {
                for (int i = 0; i < snapshot.wires().size(); i++) {
                    int cx = cellX(rect, i);
                    int cy = cellY(rect, i);
                    if (mouseX >= cx && mouseX < cx + WIRE_CELL && mouseY >= cy && mouseY < cy + WIRE_CELL) {
                        wireId = snapshot.wires().get(i).id();
                        if (!wireDyeable(wireId)) {
                            wireColor = "";
                        }
                        if (wireButton != null) {
                            wireButton.setMessage(wireLabel());
                        }
                        PacketDistributor.sendToServer(new BlueprintPrefs(wireId, wireColor,
                            layout == Layout.CHIP ? "chip" : "rings"));
                        break;
                    }
                }
                if (wireDyeable(wireId)) {
                    for (int i = 0; i < DYE_CELLS; i++) {
                        int cx = dyeCellX(rect, i);
                        int cy = dyeCellY(rect, i);
                        if (mouseX < cx || mouseX >= cx + DYE_CELL || mouseY < cy || mouseY >= cy + DYE_CELL) {
                            continue;
                        }
                        wireColor = i == DYE_CELLS - 1 ? ""
                                : DyeColor.values()[i].getSerializedName();
                        if (wireButton != null) {
                            wireButton.setMessage(wireLabel());
                        }
                        PacketDistributor.sendToServer(new BlueprintPrefs(wireId, wireColor,
                            layout == Layout.CHIP ? "chip" : "rings"));
                        break;
                    }
                }
                wirePickerOpen = false;
                return true;
            }
            wirePickerOpen = false;
            return true;
        }

        if (menuNode != null) {
            int[] rect = menuRect();
            if (mouseX >= rect[0] && mouseX < rect[2] && mouseY >= rect[1] && mouseY < rect[3]) {
                int row = (int) ((mouseY - rect[1] - 3) / 14);
                if (row == 0) {
                    pickedSource = menuNode;
                } else if (row == 1) {
                    pickedSource = null;
                }
                menuNode = null;
                return true;
            }
            menuNode = null;
            return true;
        }

        rebuildPlaced();

        // Shift + drag moves a pin along its package side, which is how a messy package gets
        // tidied up after the automatic order was not good enough.
        if (button == 0 && hasShiftDown() && layout == Layout.CHIP) {
            Node pin = nodeAt(mouseX, mouseY);
            if (pin != null) {
                dragPin = pin;
                dragPinStartMouseX = mouseX;
                dragPinStartMouseY = mouseY;
                // 起点取"当前引脚位置相对芯片中心"的偏移（千分之一个半宽），这样第一次拖动
                // 也不会跳，之后缩放时引脚也不会从原位漂走。
                Placed start = placedByKey.get(NodeKey.of(pin));
                double refHalf = 0.0;
                double refHalfH = 0.0;
                double centerX = start == null ? mouseX : start.x();
                double centerY = start == null ? mouseY : start.y();
                double best = Double.MAX_VALUE;
                for (Pack pack : packs) {
                    double distance = Math.hypot(pack.cx() - centerX, pack.cy() - centerY);
                    if (distance < best) {
                        best = distance;
                        refHalf = pack.half();
                        refHalfH = pack.halfH();
                        centerX = pack.cx();
                        centerY = pack.cy();
                    }
                }
                if (refHalf <= 0.0) {
                    refHalf = Mth.clamp(scale * 1.2, 12.0, 46.0);
                    refHalfH = refHalf * 0.72;
                }
                refHalf = Math.max(4.0, refHalf);
                refHalfH = Math.max(4.0, refHalfH);
                // 整个拖动过程中都用这组几何，绝不再按光标位置重新找芯片
                //（否则引脚转着转着"最近的芯片"换了一个，角度就会来回跳）。
                dragPinCenterX = centerX;
                dragPinCenterY = centerY;
                dragPinHalf = refHalf;
                dragPinHalfH = refHalfH;
                int[] existing = pinShift.get(NodeKey.of(pin));
                if (existing != null && existing.length == 2) {
                    dragPinStartShift = existing.clone();
                } else {
                    double baseX = start == null ? centerX : start.x();
                    double baseY = start == null ? centerY : start.y();
                    dragPinStartShift = new int[]{
                            (int) Math.round((baseX - centerX) / refHalf * 1000.0),
                            (int) Math.round((baseY - centerY) / refHalf * 1000.0)};
                }
                return true;
            }
        }

        if (button == 1) {
            Node node = nodeAt(mouseX, mouseY);
            if (node != null) {
                menuNode = node;
                menuX = (int) mouseX;
                menuY = (int) mouseY;
            }
            return true;
        }
        if (button == 2) {
            panning = true;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            return true;
        }
        if (button != 0) {
            dragFrom = null;
            return true;
        }

        Node node = nodeAt(mouseX, mouseY);
        if (pickedSource != null) {
            if (node != null && node != pickedSource) {
                queueAdd(pickedSource, node);
            } else if (node == null) {
                pickedSource = null;
            }
            return true;
        }
        if (node != null) {
            dragFrom = node;
            return true;
        }
        Link link = linkAt(mouseX, mouseY);
        if (link != null) {
            toggleRemove(link);
            return true;
        }
        if (boxSelect) {
            selecting = true;
            selectX = mouseX;
            selectY = mouseY;
            selectEndX = mouseX;
            selectEndY = mouseY;
            return true;
        }
        panning = true;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragPin != null) {
            double centerX = dragPinCenterX;
            double centerY = dragPinCenterY;
            double half = dragPinHalf > 0.0 ? dragPinHalf : Mth.clamp(scale * 1.2, 12.0, 46.0);
            double halfH = dragPinHalfH > 0.0 ? dragPinHalfH : half * 0.72;

            double pinLen = Mth.clamp(half * 0.32, 3.0, 10.0);
            double gap = Mth.clamp(scale * 0.6, 8.0, 16.0);
            double limitX = half + pinLen * 2.4;
            double limitY = halfH + gap;
            // 绝对定位：起点偏移 + 鼠标位移，拖动 1:1 跟手，也不会越拖越偏。
            double targetX = centerX + dragPinStartShift[0] / 1000.0 * half
                    + (mouseX - dragPinStartMouseX);
            double targetY = centerY + dragPinStartShift[1] / 1000.0 * half
                    + (mouseY - dragPinStartMouseY);
            targetX = Mth.clamp(targetX, centerX - limitX, centerX + limitX);
            targetY = Mth.clamp(targetY, centerY - limitY, centerY + limitY);
            // 引脚之间留最小间距：两支叠在同一个角上，后一支就永远点不到了。
            for (int iter = 0; iter < 8; iter++) {
                boolean pushed = false;
                for (Placed other : placed) {
                    if (other.node() == dragPin) {
                        continue;
                    }
                    double dx = targetX - other.x();
                    double dy = targetY - other.y();
                    double separation = Math.max(6.0, scale * 0.7) + 1.5;
                    double d = Math.hypot(dx, dy);
                    if (d >= separation) {
                        continue;
                    }
                    if (d < 0.001) {
                        dx = 0.0;
                        dy = -1.0;
                        d = 1.0;
                    }
                    targetX += dx / d * (separation - d);
                    targetY += dy / d * (separation - d);
                    pushed = true;
                }
                if (!pushed) {
                    break;
                }
            }
            targetX = Mth.clamp(targetX, centerX - limitX, centerX + limitX);
            targetY = Mth.clamp(targetY, centerY - limitY, centerY + limitY);
            pinShift.put(NodeKey.of(dragPin), new int[]{
                    (int) Math.round((targetX - centerX) / half * 1000.0),
                    (int) Math.round((targetY - centerY) / half * 1000.0)});
            pinVersion++;
            return true;
        }
        if (selecting) {
            selectEndX = mouseX;
            selectEndY = mouseY;
            return true;
        }
        if (panning) {
            panX += mouseX - lastMouseX;
            panY += mouseY - lastMouseY;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            return true;
        }
        if (dragFrom != null) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragPin != null) {
            dragPin = null;
            PacketDistributor.sendToServer(new BlueprintPins(encodePins()));
            setStatus(Component.translatable("quickwire.blueprint.pin_moved"));
            return true;
        }
        if (dragFrom != null) {
            Node target = nodeAt(mouseX, mouseY);
            if (target != null && target != dragFrom) {
                queueAdd(dragFrom, target);
            }
            dragFrom = null;
            return true;
        }
        if (selecting) {
            selectEndX = mouseX;
            selectEndY = mouseY;
            applyBoxSelection();
            selecting = false;
            return true;
        }
        panning = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) {
            return false;
        }
        double worldX = (mouseX - mapCx() - panX) / scale;
        double worldZ = (mouseY - mapCy() - panY) / scale;
        float next = Mth.clamp(scale * (scrollY > 0 ? 1.15F : 1.0F / 1.15F), 1.0F, 24.0F);
        if (next == scale) {
            return true;
        }
        scale = next;
        panX = mouseX - mapCx() - worldX * scale;
        panY = mouseY - mapCy() - worldZ * scale;
        return true;
    }

    private void queueAdd(Node a, Node b) {
        if (pendingRemoves.remove(LinkKey.of(a, b))) {
            return;
        }
        for (Link link : snapshot.links()) {
            Node from = node(link.id1(), link.pos1());
            Node to = node(link.id2(), link.pos2());
            if (from != null && to != null && LinkKey.of(from, to).equals(LinkKey.of(a, b))) {
                setStatus(Component.translatable("quickwire.blueprint.already"));
                return;
            }
        }
        for (Node[] pair : pendingAdds) {
            if (LinkKey.of(pair[0], pair[1]).equals(LinkKey.of(a, b))) {
                return;
            }
        }
        if (pendingAdds.size() >= BlueprintApply.MAX_EDITS) {
            setStatus(Component.translatable("quickwire.blueprint.too_many"));
            return;
        }

        boolean catenary = a.category() == 3 && b.category() == 3;
        WireOption wire = currentWire();
        if (!catenary && !snapshot.ignoreWireLength() && wire != null) {
            double distance = distance(a, b);
            if (distance > wire.maxLength()) {
                setStatus(Component.translatable("quickwire.blueprint.too_long",
                        (int) Math.ceil(distance), (int) wire.maxLength()));
                return;
            }
        }
        pendingAdds.add(new Node[]{a, b});
    }

    private static double distance(Node a, Node b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void toggleRemove(Link link) {
        Node a = node(link.id1(), link.pos1());
        Node b = node(link.id2(), link.pos2());
        if (a == null || b == null) {
            return;
        }
        LinkKey key = LinkKey.of(a, b);
        if (!pendingRemoves.remove(key)) {
            pendingRemoves.add(key);
        }
    }

    private void undo() {
        if (!pendingAdds.isEmpty()) {
            pendingAdds.remove(pendingAdds.size() - 1);
        } else if (!pendingRemoves.isEmpty()) {
            pendingRemoves.remove(pendingRemoves.iterator().next());
        } else if (pickedSource != null) {
            pickedSource = null;
        }
    }

    private void changeRadius(int delta) {
        int next = Mth.clamp(snapshot.radius() + delta, 16, 256);
        if (next == snapshot.radius()) {
            return;
        }
        PacketDistributor.sendToServer(new BlueprintRequest(snapshot.center(), next));
        setStatus(Component.translatable("quickwire.blueprint.rescan", next));
    }

    private void apply() {
        if (pendingAdds.isEmpty() && pendingRemoves.isEmpty()) {
            setStatus(Component.translatable("quickwire.blueprint.nothing"));
            return;
        }
        List<BlueprintApply.Edit> adds = new ArrayList<>();
        for (Node[] pair : pendingAdds) {
            adds.add(new BlueprintApply.Edit(pair[0].id(), pair[0].pos(), pair[1].id(), pair[1].pos()));
        }
        List<BlueprintApply.Edit> removes = new ArrayList<>();
        for (LinkKey key : pendingRemoves) {
            removes.add(new BlueprintApply.Edit(key.a().id(), key.a().pos(), key.b().id(), key.b().pos()));
        }
        WireOption wire = currentWire();
        PacketDistributor.sendToServer(new BlueprintApply(snapshot.center(),
                wire == null ? "" : wire.id(), adds, removes));
        pendingAdds.clear();
        pendingRemoves.clear();
        pickedSource = null;
        setStatus(Component.translatable("quickwire.blueprint.sent"));
    }

    private void drawSelectionBox(GuiGraphics gui) {
        int x1 = (int) Math.min(selectX, selectEndX);
        int x2 = (int) Math.max(selectX, selectEndX);
        int y1 = (int) Math.min(selectY, selectEndY);
        int y2 = (int) Math.max(selectY, selectEndY);
        gui.fill(x1, y1, x2, y2, 0x3354E0FF);
        gui.fill(x1, y1, x2, y1 + 1, 0xFF54E0FF);
        gui.fill(x1, y2 - 1, x2, y2, 0xFF54E0FF);
        gui.fill(x1, y1, x1 + 1, y2, 0xFF54E0FF);
        gui.fill(x2 - 1, y1, x2, y2, 0xFF54E0FF);
    }

    /** Marks every wire crossing the dragged rectangle for removal. */
    private void applyBoxSelection() {
        double x1 = Math.min(selectX, selectEndX);
        double x2 = Math.max(selectX, selectEndX);
        double y1 = Math.min(selectY, selectEndY);
        double y2 = Math.max(selectY, selectEndY);
        if (x2 - x1 < 3.0 || y2 - y1 < 3.0) {
            return;
        }
        ensureRoutes();
        double shiftX = panX - routePanX;
        double shiftY = panY - routePanY;
        int hit = 0;
        for (Link link : snapshot.links()) {
            Node a = node(link.id1(), link.pos1());
            Node b = node(link.id2(), link.pos2());
            if (a == null || b == null) {
                continue;
            }
            Route route = routes.get(LinkKey.of(a, b));
            boolean touches;
            if (route == null) {
                Endpoint ea = endpoint(a);
                Endpoint eb = endpoint(b);
                touches = segmentHitsRect(ea.x(), ea.y(), eb.x(), eb.y(), x1, y1, x2, y2);
            } else {
                touches = false;
                for (int i = 0; i + 1 < route.xs().length && !touches; i++) {
                    touches = segmentHitsRect(route.xs()[i] + shiftX, route.ys()[i] + shiftY,
                            route.xs()[i + 1] + shiftX, route.ys()[i + 1] + shiftY,
                            x1, y1, x2, y2);
                }
            }
            if (touches && pendingRemoves.add(LinkKey.of(a, b))) {
                hit++;
            }
        }
        if (hit > 0) {
            setStatus(Component.translatable("quickwire.blueprint.boxsel.done", hit));
        }
    }

    /** Liang-Barsky: does the segment touch the axis-aligned rectangle? */
    private static boolean segmentHitsRect(double x1, double y1, double x2, double y2,
                                           double rx1, double ry1, double rx2, double ry2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {x1 - rx1, rx2 - x1, y1 - ry1, ry2 - y1};
        double u1 = 0.0;
        double u2 = 1.0;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < 1.0E-9) {
                if (q[i] < 0.0) {
                    return false;
                }
                continue;
            }
            double r = q[i] / p[i];
            if (p[i] < 0.0) {
                if (r > u2) {
                    return false;
                }
                if (r > u1) {
                    u1 = r;
                }
            } else {
                if (r < u1) {
                    return false;
                }
                if (r < u2) {
                    u2 = r;
                }
            }
        }
        return true;
    }

    private void setStatus(Component message) {
        status = message;
        statusUntil = System.currentTimeMillis() + 2500L;
    }

    private record NodeKey(BlockPos pos, int id) {
        static NodeKey of(Node node) {
            return new NodeKey(node.pos(), node.id());
        }
    }

    private record LinkKey(NodeKey a, NodeKey b) {
        static LinkKey of(Node first, Node second) {
            NodeKey ka = NodeKey.of(first);
            NodeKey kb = NodeKey.of(second);
            return compare(ka, kb) <= 0 ? new LinkKey(ka, kb) : new LinkKey(kb, ka);
        }

        private static int compare(NodeKey a, NodeKey b) {
            int byPos = Long.compare(a.pos().asLong(), b.pos().asLong());
            return byPos != 0 ? byPos : Integer.compare(a.id(), b.id());
        }
    }
}
