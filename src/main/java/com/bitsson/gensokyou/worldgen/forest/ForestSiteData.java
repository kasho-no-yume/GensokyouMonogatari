package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Freeze origins and the author manifest together; a pack update cannot move or re-place a saved site. */
public final class ForestSiteData extends SavedData {
    public static final String NAME = "gensokyou_forest_sites";
    public static final Factory<ForestSiteData> FACTORY = new Factory<>(ForestSiteData::new, ForestSiteData::load, null);
    private List<ForestSitePlan.Placement> sites;
    private String inverseRainRevision = "";
    private final Set<Long> placed = new HashSet<>();
    public List<ForestSitePlan.Placement> sites() { return sites == null ? List.of() : sites; }
    public boolean planned() { return sites != null; }
    String inverseRainRevision() { return inverseRainRevision; }
    public void plan(List<ForestSitePlan.Placement> plan) {
        plan(plan, "");
    }
    void plan(List<ForestSitePlan.Placement> plan, String revision) {
        if (planned()) throw new IllegalStateException("Forest sites already planned");
        if (plan.stream().anyMatch(p -> p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN)) {
            if (revision.isEmpty()) throw new IllegalArgumentException("Missing inverse rain revision");
            inverseRainRevision = revision;
        }
        sites = List.copyOf(plan); setDirty();
    }
    public boolean placed(long chunk) { return placed.contains(chunk); }
    public void mark(long chunk) { if (placed.add(chunk)) setDirty(); }

    public static ForestSiteData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new ForestSiteData();
        if (!tag.getBoolean("planned")) return data;
        int format = tag.contains("version") ? tag.getInt("version") : 1;
        if (format != 1 && format != 2) throw new IllegalArgumentException("Unsupported forest site plan version");
        var sites = new ArrayList<ForestSitePlan.Placement>();
        var entries = tag.getList("sites", Tag.TAG_COMPOUND);
        if (entries.size() > ForestSiteManifest.IDS.size()) throw new IllegalArgumentException("Too many forest sites");
        var ids = new HashSet<String>();
        for (int i = 0; i < entries.size(); i++) {
            var e = entries.getCompound(i);
            String id = e.getString("id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate saved forest site");
            int[] b = e.getIntArray("bounds");
            if (b.length != 6) throw new IllegalArgumentException("Invalid saved forest bounds");
            var bounds = new ForestSiteManifest.Bounds(b[0], b[1], b[2], b[3], b[4], b[5]);
            var list = e.getList("pieces", Tag.TAG_COMPOUND);
            if (list.size() > ForestSiteManifest.MAX_PIECES) throw new IllegalArgumentException("Too many saved forest pieces");
            var pieces = new ArrayList<ForestSiteManifest.Piece>();
            for (int j = 0; j < list.size(); j++) {
                var p = list.getCompound(j);
                pieces.add(new ForestSiteManifest.Piece(ResourceLocation.parse(p.getString("template")), p.getInt("x"), p.getInt("y"), p.getInt("z")));
            }
            var origin = BlockPos.of(e.getLong("origin"));
            if (Math.abs(origin.getX()) > 4096 || Math.abs(origin.getZ()) > 4096 || origin.getY() < -64 || origin.getY() > 300)
                throw new IllegalArgumentException("Invalid saved forest origin");
            var version = e.contains("layout") ? ForestSiteManifest.Version.parse(e.getString("layout")) : ForestSiteManifest.Version.V1;
            sites.add(new ForestSitePlan.Placement(new ForestSiteManifest.Site(id, bounds, pieces, version), origin));
        }
        data.sites = List.copyOf(sites);
        data.inverseRainRevision = tag.getString("inverseRainRevision");
        long[] placed = tag.getLongArray("placed");
        if (placed.length > 1024) throw new IllegalArgumentException("Too many saved forest chunks");
        for (long chunk : placed) data.placed.add(chunk);
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        boolean legacy = sites().stream().allMatch(p -> p.site().version() == ForestSiteManifest.Version.V1);
        tag.putInt("version", legacy ? 1 : 2); tag.putBoolean("planned", planned());
        if (!legacy) tag.putString("inverseRainRevision", inverseRainRevision);
        var sitesTag = new ListTag();
        for (var p : sites()) {
            var e = new CompoundTag();
            e.putString("id", p.site().id()); e.putLong("origin", p.origin().asLong());
            if (!legacy) e.putString("layout", p.site().version().key);
            var b = p.site().bounds();
            e.putIntArray("bounds", new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()});
            var pieces = new ListTag();
            for (var piece : p.site().pieces()) {
                var t = new CompoundTag(); t.putString("template", piece.template().toString());
                t.putInt("x", piece.x()); t.putInt("y", piece.y()); t.putInt("z", piece.z()); pieces.add(t);
            }
            e.put("pieces", pieces); sitesTag.add(e);
        }
        tag.put("sites", sitesTag);
        tag.putLongArray("placed", placed.stream().mapToLong(Long::longValue).sorted().toArray());
        return tag;
    }
}
