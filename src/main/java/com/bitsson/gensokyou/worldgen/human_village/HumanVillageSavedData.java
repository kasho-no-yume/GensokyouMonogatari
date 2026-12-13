package com.bitsson.gensokyou.worldgen.human_village;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Stores the resolved plan as well as progress; later planner improvements cannot move an existing village. */
public final class HumanVillageSavedData extends SavedData {
    public static final String NAME = "gensokyou_human_village";
    public static final Factory<HumanVillageSavedData> FACTORY = new Factory<>(HumanVillageSavedData::new, HumanVillageSavedData::load, null);
    private HumanVillagePlan plan;
    private final Set<Long> placedChunks = new HashSet<>();
    private final Set<Integer> placedBuildingIds = new HashSet<>();
    private java.util.UUID akyuuUuid;
    private final java.util.Map<Integer, java.util.UUID> landmarkNpcs = new java.util.HashMap<>();

    public HumanVillagePlan plan() { return plan; }
    public void setPlan(HumanVillagePlan plan) {
        if (this.plan != null) throw new IllegalStateException("Village has already been planned");
        this.plan=plan;setDirty();
    }
    public boolean hasChunk(long pos) { return placedChunks.contains(pos); }
    public int placedChunkCount() { return placedChunks.size(); }
    public int placedBuildingCount() { return placedBuildingIds.size(); }
    public void markChunk(long pos) { if(placedChunks.add(pos)) setDirty(); }
    public void markBuilding(int id) { if(placedBuildingIds.add(id)) setDirty(); }
    public boolean hasBuilding(int id) { return placedBuildingIds.contains(id); }
    public java.util.UUID akyuuUuid() { return akyuuUuid; }
    public void setAkyuuUuid(java.util.UUID uuid) { if (!uuid.equals(akyuuUuid)) { akyuuUuid = uuid; setDirty(); } }
    public java.util.UUID landmarkNpc(int building) { return landmarkNpcs.get(building); }
    public void setLandmarkNpc(int building, java.util.UUID uuid) {
        if (!uuid.equals(landmarkNpcs.put(building, uuid))) setDirty();
    }

    public static HumanVillageSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data=new HumanVillageSavedData();
        if(!tag.getBoolean("planned")) return data;
        int version=tag.getInt("version");
        if(version<1 || version>HumanVillagePlan.CURRENT_VERSION) throw new IllegalStateException("Unsupported saved Human Village plan version");
        var buildings=new ArrayList<BuildingInstance>();
        ListTag list=tag.getList("buildings",Tag.TAG_COMPOUND);
        if(list.size()>HumanVillagePlan.MAX_BUILDINGS) throw new IllegalStateException("Invalid saved village building count");
        for(int i=0;i<list.size();i++) {
            CompoundTag b=list.getCompound(i);int[] v=b.getIntArray("geometry");
            if(v.length!=16 || v[6]<0 || v[6]>3 || v[15]<0 || v[15]>=BuildingInstance.BuildingCategory.values().length) throw new IllegalStateException("Invalid saved village building");
            buildings.add(new BuildingInstance(ResourceLocation.parse(b.getString("id")),BuildingInstance.BuildingCategory.values()[v[15]],
                    v[0],v[1],v[2],v[3],v[4],v[5],Rotation.values()[v[6]],v[7],v[8],v[9],v[10],v[11]!=0,v[12]!=0,v[13],v[14]));
        }
        var roads=new ArrayList<HumanVillagePlan.RoadCell>();
        int[] cells=tag.getIntArray("roads");
        if(cells.length%5!=0 || cells.length>1_000_000) throw new IllegalStateException("Invalid saved village paving");
        for(int i=0;i<cells.length;i+=5) {
            if(cells[i+3]<0 || cells[i+3]>=HumanVillagePlan.RoadType.values().length) throw new IllegalStateException("Invalid saved paving type");
            roads.add(new HumanVillagePlan.RoadCell(cells[i],cells[i+1],cells[i+2],HumanVillagePlan.RoadType.values()[cells[i+3]],cells[i+4]!=0));
        }
        var protection=new HashSet<Long>();
        if(version==1) {
            for(var b:buildings) for(int x=b.minX();x<=b.maxX();x++) for(int z=b.minZ();z<=b.maxZ();z++) protection.add(HumanVillagePlan.pack(x,z));
            for(var road:roads) protection.add(road.key());
        }
        data.plan=new HumanVillagePlan(version,tag.getLong("worldSeed"),buildings,roads,protection,
                tag.contains("landscape") ? loadLandscape(tag.getCompound("landscape"), buildings.size()) : VillageLandscape.NONE);
        for(long p:tag.getLongArray("placedChunks")) data.placedChunks.add(p);
        for(int id:tag.getIntArray("placedBuildingIds")) if(id>=0 && id<buildings.size()) data.placedBuildingIds.add(id);
        if(tag.hasUUID("akyuuUuid")) data.akyuuUuid = tag.getUUID("akyuuUuid");
        ListTag npcs = tag.getList("landmarkNpcs", Tag.TAG_COMPOUND);
        for (int n = 0; n < npcs.size(); n++) {
            CompoundTag entry = npcs.getCompound(n);
            int id = entry.getInt("building");
            if (id >= 0 && id < buildings.size() && entry.hasUUID("uuid")) data.landmarkNpcs.put(id, entry.getUUID("uuid"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("version",plan==null?HumanVillagePlan.CURRENT_VERSION:plan.layoutVersion());tag.putBoolean("planned",plan!=null);
        if(plan==null) return tag;
        tag.putLong("worldSeed",plan.worldSeed());
        if (plan.landscape().version() != 0) tag.put("landscape", saveLandscape(plan.landscape()));
        var list=new ListTag();
        for(var b:plan.buildings()) {
            var entry=new CompoundTag();entry.putString("id",b.templateId().toString());
            entry.putIntArray("geometry",new int[]{b.minX(),b.minY(),b.minZ(),b.sizeX(),b.sizeY(),b.sizeZ(),b.rotation().ordinal(),b.paletteThemeId(),
                    b.doorWorldX(),b.doorWorldY(),b.doorWorldZ(),b.hasDoorAnchor()?1:0,b.fixed()?1:0,b.clearance(),b.foundationDepth(),b.category().ordinal()});
            list.add(entry);
        }
        tag.put("buildings",list);
        int[] roads=new int[plan.roadCells().size()*5];int i=0;
        for(var c:plan.roadCells()) {roads[i++]=c.x();roads[i++]=c.surfaceY();roads[i++]=c.z();roads[i++]=c.type().ordinal();roads[i++]=c.fixed()?1:0;}
        tag.putIntArray("roads",roads);
        tag.putLongArray("placedChunks",placedChunks.stream().mapToLong(Long::longValue).sorted().toArray());
        tag.putIntArray("placedBuildingIds",placedBuildingIds.stream().mapToInt(Integer::intValue).sorted().toArray());
        if(akyuuUuid != null) tag.putUUID("akyuuUuid", akyuuUuid);
        var npcs = new ListTag();
        landmarkNpcs.forEach((building, uuid) -> {
            var entry = new CompoundTag(); entry.putInt("building", building); entry.putUUID("uuid", uuid); npcs.add(entry);
        });
        tag.put("landmarkNpcs", npcs);
        return tag;
    }

    /** Palette indices are local to this save. Every tree/field is stored once, irrespective of chunk count. */
    private static CompoundTag saveLandscape(VillageLandscape landscape) {
        var tag = new CompoundTag();
        tag.putInt("version", landscape.version());
        var districts = new ListTag();
        for (var district : landscape.districts()) {
            var d = district.lane();
            var entry = new CompoundTag();
            entry.putLong("id", d.id());
            entry.putIntArray("lane", new int[]{d.x(),d.z(),d.quarter()?1:0,d.gap(),d.columns()});
            entry.putDouble("outward", d.outward());
            entry.putString("theme", district.theme().name());
            entry.putIntArray("homes", d.homes());
            districts.add(entry);
        }
        tag.put("districts", districts);
        tag.putIntArray("empty", landscape.emptyYards().stream().mapToInt(Integer::intValue).sorted().toArray());
        var keys = new java.util.LinkedHashMap<String,Integer>();
        int[] pieces = new int[landscape.pieces().size()*7];
        int i = 0;
        for (var p : landscape.pieces()) {
            pieces[i++] = keys.computeIfAbsent(p.key(), k -> keys.size());
            pieces[i++] = p.x(); pieces[i++] = p.y(); pieces[i++] = p.z();
            pieces[i++] = p.rotation().ordinal(); pieces[i++] = p.district(); pieces[i++] = p.owner();
        }
        var palette = new ListTag();
        for (String key : keys.keySet()) palette.add(net.minecraft.nbt.StringTag.valueOf(key));
        tag.put("palette", palette);
        tag.putIntArray("pieces", pieces);
        return tag;
    }

    private static VillageLandscape loadLandscape(CompoundTag tag, int buildingCount) {
        if (tag.getInt("version") != VillageLandscape.VERSION) throw new IllegalStateException("Invalid landscape version");
        var districts = new ArrayList<VillageLandscape.District>();
        var empty = new HashSet<Integer>();
        for (int id : tag.getIntArray("empty")) empty.add(id);
        for (var item : tag.getList("districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)item;
            var v = entry.getIntArray("lane");
            var homes = java.util.Arrays.stream(entry.getIntArray("homes")).boxed().toList();
            if (v.length != 5 || v[3]<4 || v[3]>10 || v[4]<1 || v[4]>3 || homes.stream().anyMatch(i -> i<0 || i>=buildingCount))
                throw new IllegalStateException("Invalid landscape lane");
            var lane = new VillageDistrict(entry.getLong("id"),v[0],v[1],v[2]!=0,v[3],v[4],entry.getDouble("outward"),homes);
            districts.add(new VillageLandscape.District(lane, VillageLandscape.Theme.valueOf(entry.getString("theme"))));
        }
        var palette = tag.getList("palette", Tag.TAG_STRING);
        var v = tag.getIntArray("pieces");
        if (v.length % 7 != 0) throw new IllegalStateException("Truncated landscape pieces");
        var pieces = new ArrayList<VillageLandscape.Piece>(v.length / 7);
        for (int i = 0; i < v.length; i += 7) {
            if (v[i]<0 || v[i]>=palette.size() || v[i+4]<0 || v[i+4]>3 || v[i+5]<0 || v[i+5]>=districts.size()
                    || v[i+6]<-1 || v[i+6]>=buildingCount) throw new IllegalStateException("Invalid landscape piece");
            pieces.add(new VillageLandscape.Piece(palette.getString(v[i]),v[i+1],v[i+2],v[i+3],Rotation.values()[v[i+4]],v[i+5],v[i+6]));
        }
        return new VillageLandscape(VillageLandscape.VERSION,districts,pieces,empty);
    }
}
