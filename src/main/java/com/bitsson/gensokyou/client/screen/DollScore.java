package com.bitsson.gensokyou.client.screen;

import com.google.gson.*;
import java.util.*;

/** A lane ends with an addressable insertion slot (even when empty). Rows use identity, not JSON equality. */
final class DollScore {
    record Row(JsonArray lane, int at, int depth, JsonObject block) { boolean gap(){ return block==null; } }
    JsonObject doc;
    private final Deque<JsonObject> undo = new ArrayDeque<>();
    DollScore(String source) {
        try { doc=JsonParser.parseString(source).getAsJsonObject(); } catch (RuntimeException ex) {doc=new JsonObject();}
        if (!doc.has("steps") || !doc.get("steps").isJsonArray()) doc.add("steps",new JsonArray());
        if (!doc.has("name")) doc.addProperty("name", "");
        doc.addProperty("version",1);
    }
    void snapshot(){ if(undo.size()==24)undo.removeLast(); undo.push(doc.deepCopy()); }
    boolean canUndo(){return !undo.isEmpty();}
    void undo(){if(canUndo())doc=undo.pop();}
    List<Row> rows(){var out=new ArrayList<Row>(); walk(doc.getAsJsonArray("steps"),0,out);return out;}
    private static void walk(JsonArray arr,int depth,List<Row> out){
        for(int i=0;i<arr.size();i++)if(arr.get(i) instanceof JsonObject block){
            out.add(new Row(arr,i,depth,block));
            if(block.get("body") instanceof JsonArray body)walk(body,depth+1,out);
        }
        out.add(new Row(arr,arr.size(),depth,null));
    }
    Row locate(JsonObject block){return rows().stream().filter(r->r.block==block).findFirst().orElse(null);}
    static JsonObject make(String op){
        var n=new JsonObject(); n.addProperty("op",op);
        switch(op){
            case "repeat"->{n.addProperty("times",3);n.add("body",new JsonArray());}
            case "wait"->n.addProperty("ticks",20);
            case "notify"->n.addProperty("text","工序完成");
            case "swap"->{n.addProperty("slot",1);n.addProperty("hand","right");}
            case "craft"->{n.addProperty("id","minecraft:stick");n.addProperty("count",1);}
            case "take","put","menu_take","menu_put"->{for(String axis:List.of("dx","dy","dz"))n.addProperty(axis,0);
                n.addProperty("id",op.equals("menu_take")?"minecraft:glass":op.equals("menu_put")?"minecraft:sand":"minecraft:cobblestone");n.addProperty("count",1);
                if(op.startsWith("menu"))n.addProperty("slot",op.equals("menu_take")?2:0);}
            default->throw new IllegalArgumentException(op);
        }return n;
    }
    JsonObject add(String op,Row dest){snapshot();var n=make(op);dest.lane.asList().add(dest.at,n);return n;}
    void remove(Row r){if(!r.gap()){snapshot();r.lane.remove(r.at);}}
    boolean move(Row src,Row dest){
        if(src.gap())return false;
        if(src.block.get("body") instanceof JsonArray body){var children=new ArrayList<Row>();walk(body,0,children);if(children.stream().anyMatch(r->r.lane==dest.lane))return false;}
        int i=dest.at-(src.lane==dest.lane && src.at<dest.at?1:0);
        if(src.lane==dest.lane && src.at==i)return false;
        snapshot();src.lane.remove(src.at);dest.lane.asList().add(i,src.block);return true;
    }
}
