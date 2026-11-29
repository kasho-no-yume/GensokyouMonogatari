package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.editor.JobMarkerHelper;
import com.bitsson.gensokyou.ritual.doll.DollProgram;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import java.util.function.*;

/** The same score is edited in split view or, on small GUIs, in a full-width detail page. */
public final class DollEditorScreen extends Screen {
    private static final int INK=0xff312f3e, PAPER=0xfffaf2df, WOOD=0xffa89879, INDIGO=0xff414056, WHITE=0xfffff5db, MUTED=0xff665e50, TEAL=0xff39746b;
    private static final String[][] GROUPS={{"take","put","swap"},{"craft","menu_put","menu_take"},{"repeat","wait","notify"}};
    private static final String[] NAMES={"搬运","加工","流程"};
    private static final int[] COLORS={TEAL,0xff766187,0xff987133}, WASH={0xffd3e6d9,0xffe6dceb,0xfff0dfb8};
    private final BlockPos core; private final int revision; private final BiConsumer<String,Boolean> submit; private final DollScore score;
    private DollScore.Row cursor; private JsonObject selected,held; private String heldOp, hint="点左边的积木添加步骤；也可以拖到右侧指定位置。";
    private double pressX,pressY; private boolean dragging, detailPage, compact; private int group,scroll;
    private int x,y,w,h,pal,canvas,right,split,start,end,footer,slots; private static final int RH=21;
    private final List<Consumer<GuiGraphics>> labels=new ArrayList<>();
    private final Map<String,String> filterNames=new HashMap<>();
    public DollEditorScreen(BlockPos core,int revision,String program,BiConsumer<String,Boolean> submit){super(Component.translatable("gui.gensokyou.doll_editor.title"));this.core=core;this.revision=revision;this.submit=submit;score=new DollScore(program);}
    @Override protected void init(){layout(); rebuild();}
    private void layout(){w=Math.min(width-6,690);h=Math.min(height-6,378);x=(width-w)/2;y=(height-h)/2;compact=w<405||h<212;pal=Math.min(108,Math.max(66,w/5));canvas=x+pal+5;right=x+w-4;split=compact?right:right-Math.min(182,w/3);start=y+55;footer=y+h-25;end=footer-26;slots=Math.max(1,(end-start)/RH);}
    private boolean detailsOnly(){return compact&&detailPage&&selected!=null;}
    private static String str(JsonObject n,String k){return n!=null&&n.get(k) instanceof JsonPrimitive v?v.getAsString():"";}
    private static String op(JsonObject n){return str(n,"op");}
    private static int group(String op){for(int i=0;i<GROUPS.length;i++)if(List.of(GROUPS[i]).contains(op))return i;return 2;}
    private static String label(String op){return switch(op){case "take"->"从箱中取物";case "put"->"向箱中存物";case "swap"->"切换手持";case "craft"->"工作台制作";case "menu_put"->"放入炉槽";case "menu_take"->"取出炉槽";case "wait"->"等待";case "repeat"->"重复执行";case "notify"->"发送通知";default->"未知步骤";};}
    private static String slot(JsonObject n){return switch(str(n,"slot")){case "1"->"燃料";case "2"->"产物";default->"原料";};}
    private String item(JsonObject n){if(n.has("filter"))return filterNames.computeIfAbsent(str(n,"filter"),v->{try{var f=com.bitsson.gensokyou.ritual.doll.DollItemFilter.decode(net.minecraft.nbt.TagParser.parseTag(v),minecraft.level.registryAccess()).orElseThrow();if(f.selectorKind()==com.bitsson.gensokyou.ritual.doll.DollItemFilter.SelectorKind.ITEM_TAG)return "#"+f.selectorId().getPath();var sample=f.sampleSnapshot();return sample.isEmpty()?BuiltInRegistries.ITEM.get(f.selectorId()).getDescription().getString():sample.getHoverName().getString();}catch(Exception ex){return "无效筛选";}});var id=ResourceLocation.tryParse(str(n,"id"));return id==null?str(n,"id"):BuiltInRegistries.ITEM.getOptional(id).map(i->i.getDescription().getString()).orElse(id.toString());}
    private String summary(JsonObject n){return switch(op(n)){case "repeat"->"重复 "+str(n,"times")+" 次";case "wait"->"等待 "+str(n,"ticks")+" 刻";case "notify"->"通知："+str(n,"text");case "swap"->"背包 "+str(n,"slot")+" ↔ "+("left".equals(str(n,"hand"))?"左手":"右手");case "craft"->"制作 "+item(n)+" ×"+str(n,"count");case "menu_take","menu_put"->slot(n)+"槽"+(op(n).equals("menu_put")?"放入 ":"取出 ")+item(n)+" ×"+str(n,"count");default->label(op(n))+"："+item(n)+" ×"+str(n,"count");};}
    private void btn(String txt,int bx,int by,int bw,int color,Runnable action){
        var b=new Button(bx,by,bw,16,Component.literal(txt),ignored->action.run(),supplier->supplier.get()){
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float pt){int c=isHoveredOrFocused()?0xff916a43:color;g.fill(getX(),getY(),getX()+getWidth(),getY()+height,c);g.fill(getX(),getY()+height-1,getX()+getWidth(),getY()+height,INK);g.drawCenteredString(font,getMessage(),getX()+getWidth()/2,getY()+4,WHITE);}
        };addRenderableWidget(b);
    }
    private void txt(String t,int tx,int ty,int max){labels.add(g->line(g,t,tx,ty,max,MUTED));}
    private void line(GuiGraphics g,String t,int tx,int ty,int max,int color){g.drawString(font,font.plainSubstrByWidth(t,Math.max(0,max)),tx,ty,color,false);}
    private void input(String key,String title,JsonObject n,int bx,int by,int bw,boolean numeric){
        txt(title,bx,by,bw);var box=new EditBox(font,bx,by+10,bw,15,Component.literal(title));box.setMaxLength(numeric?7:key.equals("name")?64:160);box.setValue(str(n,key));if(numeric)box.setFilter(s->s.matches("-?[0-9]{0,6}"));box.setResponder(s->{if(!numeric)n.addProperty(key,s);else try{n.addProperty(key,Integer.parseInt(s));}catch(NumberFormatException ex){n.remove(key);}});addRenderableWidget(box);
    }
    private void rebuild(){clearWidgets();setFocused(null);labels.clear();boolean full=detailsOnly();int top=y+29;
        if(!full){int tx=x+7;for(int i=0;i<3;i++){int index=i;btn(NAMES[i],tx+(i%2)*(pal/2-2),start+(i/2)*18,pal/2-4,group==i?COLORS[i]:INDIGO,()->{group=index;rebuild();});}
            int bw=Math.min(56,(split-canvas-8)/4);int by=footer-20;
            if(selected!=null){if(compact)btn("设置",canvas,by,bw,TEAL,()->{detailPage=true;rebuild();});btn("删除",compact?canvas+bw+2:canvas,by,bw,0xff944e49,this::delete);}
            if(score.canUndo())btn("撤销",split-bw-3,by,bw,INDIGO,this::undo);
        }
        if(!full && score.doc.getAsJsonArray("steps").isEmpty())btn("试放搬运示例",canvas+5,start+RH+25,Math.min(100,split-canvas-12),TEAL,()->{
            var take=score.add("take",insertion());score.add("put",score.rows().getLast());select(take);hint="先给取物步骤标记来源，再给存物步骤标记目标。";
        });
        if(!compact||full){int dx=full?x+8:split+7,dw=right-dx-4; if(selected!=null) inspector(dx,start,dw);if(full){btn("返回步骤",dx,footer-20,62,INDIGO,()->{detailPage=false;rebuild();});btn("删除本步",dx+65,footer-20,62,0xff944e49,this::delete);}}
        int nameX=x+Math.min(104,w/3);var nameBox=new EditBox(font,nameX,y+6,Math.min(165,w/3),16,Component.literal("任务名称"));nameBox.setHint(Component.literal("给任务命名"));nameBox.setMaxLength(64);nameBox.setValue(str(score.doc,"name"));nameBox.setResponder(s->score.doc.addProperty("name",s));addRenderableWidget(nameBox);
        btn("保存草稿",right-108,footer+4,52,INDIGO,()->submit(false));btn("保存派遣",right-54,footer+4,52,TEAL,()->submit(true));
        scroll=Math.max(0,Math.min(scroll,score.rows().size()-slots));
    }
    private void inspector(int dx,int sy,int dw){JsonObject n=selected;String op=op(n);int py=sy+18;
        switch(op){case "take","put","menu_take","menu_put"->{
            int col=(dw-6)/3;for(int i=0;i<3;i++){String axis=List.of("x","y","z").get(i);input("d"+axis,"距核心 "+axis.toUpperCase(Locale.ROOT),n,dx+i*(col+2),py,col,true);}py+=28;
            btn("使用手持标记",dx,py,dw,INDIGO,()->{var offset=JobMarkerHelper.heldOffset(minecraft.player,core);if(offset.isEmpty()){hint="请先用标记器点箱子，再拿在手中。";return;}var p=offset.get();n.addProperty("dx",p.getX());n.addProperty("dy",p.getY());n.addProperty("dz",p.getZ());rebuild();});py+=19;
            if(op.startsWith("menu")){btn("炉槽："+slot(n)+"  ▸",dx,py,dw,COLORS[1],()->{n.addProperty("slot",(n.get("slot").getAsInt()+1)%3);rebuild();});py+=19;}
            if(!op.startsWith("menu")){btn("选择物品："+item(n),dx,py,dw,TEAL,()->minecraft.setScreen(new DollFilterScreen(this,s->{n.addProperty("filter",s);rebuild();})));py+=19;}
            if(op.startsWith("menu")){input("id","物品 ID",n,dx,py,dw*2/3-2,false);input("count","数量",n,dx+dw*2/3,py,dw-dw*2/3,true);}
            else input("count","搬运数量",n,dx,py,dw,true);}
        case "repeat"->input("times","循环次数",n,dx,py,dw,true);
        case "wait"->input("ticks","等待刻数（20 刻 = 1 秒）",n,dx,py,dw,true);
        case "notify"->input("text","通知内容",n,dx,py,dw,false);
        case "swap"->{input("slot","从背包第几格取（1–9）",n,dx,py,dw,true);btn("换到"+("left".equals(str(n,"hand"))?"左手":"右手")+"  ▸",dx,py+30,dw,TEAL,()->{n.addProperty("hand","left".equals(str(n,"hand"))?"right":"left");rebuild();});}
        case "craft"->{input("id","工作台配方 ID",n,dx,py,dw,false);input("count","制作次数",n,dx,py+30,dw,true);}}
    }
    private void submit(boolean run){if(run){try{DollProgram.compile(score.doc,Integer.MAX_VALUE);if(score.doc.getAsJsonArray("steps").isEmpty()){hint="请先添加一个步骤。";return;}}catch(IllegalArgumentException ex){hint="无法派遣："+ex.getMessage();return;}}submit.accept(score.doc.toString(),run);}
    private void delete(){var r=score.locate(selected);if(r==null)return;score.remove(r);selected=null;cursor=null;detailPage=false;hint="已删除步骤及其内部积木，可点撤销。";rebuild();}
    private void undo(){score.undo();selected=null;cursor=null;detailPage=false;hint="已撤销上一次积木增删或移动。";rebuild();}
    private DollScore.Row insertion(){if(cursor!=null)return cursor;var rows=score.rows();return rows.getLast();}
    private void select(JsonObject n){selected=n;var r=score.locate(n);cursor=new DollScore.Row(r.lane(),r.at()+1,r.depth(),null);if(op(n).equals("repeat")){var body=n.getAsJsonArray("body");cursor=new DollScore.Row(body,body.size(),r.depth()+1,null);}detailPage=false;rebuild();}
    private void add(String op,DollScore.Row dest){var n=score.add(op,dest);select(n);var rows=score.rows();int pos=rows.indexOf(score.locate(n));if(pos<scroll||pos>=scroll+slots)scroll=Math.max(0,pos-slots+1);hint="已添加「"+label(op)+"」。选中步骤可设置或删除。";}
    private int paletteY(){return start+40;}
    private String paletteAt(double mx,double my){int index=(int)((my-paletteY())/RH);return !detailsOnly()&&mx>=x+6&&mx<canvas-5&&my>=paletteY()&&index<GROUPS[group].length?GROUPS[group][index]:null;}
    private DollScore.Row at(double mx,double my){if(detailsOnly()||mx<canvas||mx>=split||my<start||my>=start+slots*RH)return null;int i=scroll+(int)((my-start)/RH);var rs=score.rows();return i<rs.size()?rs.get(i):null;}
    private DollScore.Row dropAt(DollScore.Row r,double my){if(r.gap())return r;boolean below=(my-start)%RH>=RH/2;return new DollScore.Row(r.lane(),r.at()+(below?1:0),r.depth(),null);}
    @Override public boolean mouseClicked(double mx,double my,int b){if(b==0&&!detailsOnly()){heldOp=paletteAt(mx,my);var r=at(mx,my);pressX=mx;pressY=my;dragging=false;if(heldOp!=null){setFocused(null);return true;}if(r!=null){setFocused(null);if(r.gap()){cursor=r;selected=null;rebuild();hint=r.depth()>0?"已选循环体末尾。点击左边积木，在循环内添加。":"已选主流程末尾。点击左边积木，在循环外添加。";}else{held=r.block();select(held);}return true;}}return super.mouseClicked(mx,my,b);}
    @Override public boolean mouseDragged(double mx,double my,int b,double dx,double dy){if(b==0&&(held!=null||heldOp!=null)){dragging|=Math.abs(mx-pressX)+Math.abs(my-pressY)>3;return true;}return super.mouseDragged(mx,my,b,dx,dy);}
    @Override public boolean mouseReleased(double mx,double my,int b){if(b==0&&(held!=null||heldOp!=null)){String add=heldOp;var source=held;heldOp=null;held=null;var target=at(mx,my);if(dragging&&target!=null){var dest=dropAt(target,my);if(add!=null)add(add,dest);else if(score.move(score.locate(source),dest))select(source);}else if(!dragging&&add!=null)add(add,insertion());dragging=false;return true;}return super.mouseReleased(mx,my,b);}
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){if(!detailsOnly()&&mx>=canvas&&mx<split){scroll=Math.max(0,Math.min(Math.max(0,score.rows().size()-slots),scroll-(int)Math.signum(dy)));return true;}return super.mouseScrolled(mx,my,dx,dy);}
    @Override public boolean keyPressed(int key,int scan,int mods){if(!(getFocused() instanceof EditBox)){if(key==GLFW.GLFW_KEY_DELETE&&selected!=null){delete();return true;}if(hasControlDown()&&key==GLFW.GLFW_KEY_Z&&score.canUndo()){undo();return true;}}return super.keyPressed(key,scan,mods);}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float pt){} // Screen.render calls this before widgets.
    @Override public void render(GuiGraphics g,int mx,int my,float pt){g.fill(0,0,width,height,0xa0232029);g.fill(x-1,y-1,x+w+1,y+h+1,WOOD);g.fill(x,y,x+w,y+h,PAPER);g.fill(x,y,x+w,y+27,INDIGO);line(g,"人形任务编排台",x+7,y+10,95,WHITE);
        if(w>400)line(g,"草稿  /  修订 "+revision,right-90,y+10,89,WHITE);boolean full=detailsOnly();if(!full){g.fill(x+2,y+28,canvas-3,footer,0xffe6dcc6);line(g,"① 积木盒",x+7,y+36,pal-4,INK);for(int i=0;i<GROUPS[group].length;i++){String op=GROUPS[group][i];int py=paletteY()+RH*i;g.fill(x+6,py,canvas-6,py+17,WASH[group]);g.fill(x+6,py,x+9,py+17,COLORS[group]);line(g,label(op),x+12,py+4,pal-15,INK);}
            line(g,"② 任务步骤",canvas+3,y+36,split-canvas-6,INK);var rs=score.rows();for(int i=0;i<slots&&scroll+i<rs.size();i++){var r=rs.get(scroll+i);int py=start+i*RH,indent=Math.min((split-canvas)/4,r.depth()*9),bx=canvas+3+indent;for(int d=0;d<indent;d+=9)g.fill(canvas+4+d,py,canvas+5+d,py+RH,WOOD);
                if(r.gap()){boolean active=cursor!=null&&cursor.lane()==r.lane()&&cursor.at()==r.at();g.fill(bx,py+2,split-4,py+18,active?0xffead8ac:0xffeee6d5);line(g,r.depth()>0?"＋ 添加到循环内":"＋ 添加主流程步骤",bx+3,py+6,split-bx-8,MUTED);}else{int cat=group(op(r.block()));g.fill(bx,py+1,split-4,py+19,r.block()==selected?COLORS[cat]:WASH[cat]);g.fill(bx,py+1,bx+3,py+19,COLORS[cat]);line(g,summary(r.block()),bx+6,py+6,split-bx-14,r.block()==selected?WHITE:INK);}
                if(dragging&&at(mx,my)!=null&&at(mx,my).lane()==r.lane()&&at(mx,my).at()==r.at()&&mx>=canvas&&my>=py&&my<py+RH){int ly=r.gap()||(my-py)<RH/2?py:py+RH-1;g.fill(bx,ly,split-4,ly+2,TEAL);}}
            if(rs.size()==1){line(g,"先从左边选一个动作",canvas+5,start+RH+8,split-canvas-8,MUTED);}if(rs.size()>slots)line(g,(scroll+1)+"–"+Math.min(rs.size(),scroll+slots)+" / "+rs.size(),split-64,y+36,60,MUTED);}
        if(!compact||full){int dx=full?x+8:split+7;g.fill(dx-4,y+29,right,footer-23,0xffeee4ce);line(g,"③ 积木设置",dx,y+36,right-dx,INK);line(g,selected==null?"选中一个步骤以编辑参数":label(op(selected)),dx,start+2,right-dx,selected==null?MUTED:COLORS[group(op(selected))]);}
        for(var text:labels)text.accept(g);g.fill(x+2,footer,x+w-2,footer+1,WOOD);line(g,hint,x+6,footer+8,w-124,MUTED);super.render(g,mx,my,pt);
    }
    @Override public boolean isPauseScreen(){return false;}
}
