package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.component.type.WritableBookContentComponent;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Item-owned, bounded evidence. Reading never touches a settlement, worker or world ledger. */
public final class ExplorerReport {
  public static final String ID="living_villages:explorer_report", PAYLOAD="living_villages:explorer_payload";
  public static final int MAX_BYTES=28000;
  public static final String PAGE_START="living_villages:explorer_page_start";
  static final String CODES="ABCDEFGHIJKL";
  static final int[][] DIRECTIONS={{0,-1},{1,0},{0,1},{-1,0}};
  static final int[] HEIGHTS={0,1,-1};
  static void require(boolean value){if(!value)throw new IllegalArgumentException("Invalid or full physical Explorer report; preserve original book and evidence");}
  static void keys(JsonObject object,String... expected){require(object.keySet().equals(Set.of(expected)));}
  static String string(JsonObject r,String key){var e=r.get(key);require(e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString());return e.getAsString();}
  static int number(JsonElement e,int maximum){require(e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber());int n;try{n=e.getAsBigDecimal().intValueExact();}catch(ArithmeticException ex){throw new IllegalArgumentException("Invalid report integer",ex);}require(n>=0&&n<=maximum);return n;}
  static int[] coordinate(JsonElement e){require(e!=null&&e.isJsonArray()&&e.getAsJsonArray().size()==3);var a=e.getAsJsonArray();int[] p=new int[3];for(int i=0;i<3;i++){require(a.get(i).isJsonPrimitive()&&a.get(i).getAsJsonPrimitive().isNumber());try{p[i]=a.get(i).getAsBigDecimal().intValueExact();}catch(ArithmeticException ex){throw new IllegalArgumentException("Invalid report coordinate",ex);}}require(Math.abs((long)p[0])<=30000000&&Math.abs((long)p[2])<=30000000&&p[1]>=-64&&p[1]<=512);return p;}
  static JsonArray position(int[] p){var a=new JsonArray();for(int n:p)a.add(n);return a;}
  static JsonArray position(BlockPos p){return position(new int[]{p.getX(),p.getY(),p.getZ()});}
  static String ascii(JsonObject r){String text=r.toString();var out=new StringBuilder();for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c>=127)out.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)c));else out.append(c);}return out.toString();}
  public static List<int[]> points(JsonObject r){var walked=r.getAsJsonObject("walked");var list=new ArrayList<int[]>();list.add(coordinate(walked.get("start")));for(char code:string(walked,"steps").toCharArray()){int n=CODES.indexOf(code);require(n>=0);int[] old=list.getLast(),d=DIRECTIONS[n/3],p={old[0]+d[0],old[1]+HEIGHTS[n%3],old[2]+d[1]};coordinate(position(p));list.add(p);}return list;}
  public static JsonObject validate(JsonObject r){
    keys(r,"version","kind","provenance","objective","phase","sequence","walked","observed","segments","pending","returnTarget","unknownBeyond","limited","note");require(number(r.get("version"),1)==1&&string(r,"kind").equals("living_villages:explorer"));
    var provenance=r.getAsJsonObject("provenance");keys(provenance,"trail","settlement","staff","dimension");for(String key:provenance.keySet())require(string(provenance,key).matches("[-\\w:./]{1,200}"));
    require(ExplorerEvidence.OBJECTIVES.contains(string(r,"objective"))&&Set.of("preparing","outbound","returning","delivery","delivered").contains(string(r,"phase")));number(r.get("sequence"),1000000);
    var walked=r.getAsJsonObject("walked");keys(walked,"start","steps");require(string(walked,"steps").length()<=1000);var points=points(r);
    var observed=r.getAsJsonArray("observed");require(observed.size()<=64);var seen=new HashSet<String>();
    for(var value:observed){var row=value.getAsJsonObject();keys(row,"type","at","samples");String type=string(row,"type");require(ExplorerEvidence.kind(type)!=null);int[] at=coordinate(row.get("at"));require(seen.add(type+Arrays.toString(at)));var samples=row.getAsJsonArray("samples");require(!samples.isEmpty()&&samples.size()<=128);var indexes=new HashSet<Integer>();for(var raw:samples){int index=number(raw,points.size()-1);require(indexes.add(index));int[] p=points.get(index);int nonzero=0,max=0;for(int i=0;i<3;i++){int delta=Math.abs(p[i]-at[i]);if(delta!=0)nonzero++;max=Math.max(max,delta);}require(nonzero==1&&max<=2);}}
    var segments=r.getAsJsonArray("segments");require(segments.size()<=128);for(var raw:segments){var seg=raw.getAsJsonObject();keys(seg,"from","to","state");coordinate(seg.get("from"));coordinate(seg.get("to"));require(Set.of("blocked","unknown").contains(string(seg,"state")));}
    if(!r.get("pending").isJsonNull())coordinate(r.get("pending"));if(!r.get("returnTarget").isJsonNull())number(r.get("returnTarget"),points.size()-1);
    require(r.get("unknownBeyond").isJsonPrimitive()&&r.get("unknownBeyond").getAsJsonPrimitive().isBoolean()&&r.get("unknownBeyond").getAsBoolean());require(r.get("limited").isJsonPrimitive()&&r.get("limited").getAsJsonPrimitive().isBoolean());require(string(r,"note").length()<=240&&ascii(r).length()<=MAX_BYTES);return r;
  }
  public static JsonObject decode(String raw){require(raw!=null&&raw.length()<=MAX_BYTES&&raw.chars().allMatch(c->c>=32&&c<=126));try{return validate(JsonParser.parseString(raw).getAsJsonObject());}catch(RuntimeException ex){throw new IllegalArgumentException("Invalid physical Explorer report; original book retained",ex);}}
  public static String encode(JsonObject report){return ascii(validate(report));}
  public static JsonObject build(JsonObject t,String dimension){
    var s=t.getAsJsonObject("survey");var path=t.getAsJsonArray("points");require(!path.isEmpty()&&path.size()<=1001);var r=new JsonObject();r.addProperty("version",1);r.addProperty("kind","living_villages:explorer");var p=new JsonObject();p.add("trail",t.get("id").deepCopy());p.add("settlement",t.get("from").deepCopy());p.add("staff",s.get("staff").deepCopy());p.addProperty("dimension",dimension);r.add("provenance",p);r.add("objective",s.get("objective").deepCopy());r.add("phase",s.get("stage").deepCopy());r.addProperty("sequence",s.has("reportRevision")?s.get("reportRevision").getAsInt():0);
    var walked=new JsonObject();walked.add("start",position(BlockPos.fromLong(path.get(0).getAsLong())));var steps=new StringBuilder();for(int i=1;i<path.size();i++){var a=BlockPos.fromLong(path.get(i-1).getAsLong());var b=BlockPos.fromLong(path.get(i).getAsLong());int code=-1;for(int d=0;d<4;d++)for(int h=0;h<3;h++)if(b.getX()-a.getX()==DIRECTIONS[d][0]&&b.getZ()-a.getZ()==DIRECTIONS[d][1]&&b.getY()-a.getY()==HEIGHTS[h])code=d*3+h;require(code>=0);steps.append(CODES.charAt(code));}walked.addProperty("steps",steps.toString());r.add("walked",walked);
    var observations=new JsonArray();for(var raw:s.getAsJsonArray("observations")){var old=raw.getAsJsonObject();var row=new JsonObject();row.add("type",old.get("type").deepCopy());row.add("at",position(BlockPos.fromLong(old.get("at").getAsLong())));row.add("samples",old.get("samples").deepCopy());observations.add(row);}r.add("observed",observations);
    var segments=new JsonArray();for(var raw:s.getAsJsonArray("segments")){var old=raw.getAsJsonObject();var row=new JsonObject();row.add("from",position(BlockPos.fromLong(old.get("from").getAsLong())));row.add("to",position(BlockPos.fromLong(old.get("to").getAsLong())));row.add("state",old.get("state").deepCopy());segments.add(row);}r.add("segments",segments);
    r.add("pending",s.has("pending")?position(BlockPos.fromLong(s.get("pending").getAsLong())):JsonNull.INSTANCE);r.add("returnTarget",WorkerRoutes.text(s,"stage").equals("returning")?s.get("cursor").deepCopy():JsonNull.INSTANCE);r.addProperty("unknownBeyond",true);r.addProperty("limited",s.has("incompleteSurvey")&&s.get("incompleteSurvey").getAsBoolean());String note=s.has("reason")?s.get("reason").getAsString():"";r.addProperty("note",note.substring(0,Math.min(240,note.length())));return validate(r);
  }
  public static String itemPayload(ItemStack book){require(book.isOf(Items.WRITABLE_BOOK));var data=book.getOrDefault(DataComponentTypes.CUSTOM_DATA,NbtComponent.DEFAULT).copyNbt();String raw=data.getString(PAYLOAD);var r=decode(raw);require(data.getString(ID).equals(string(r.getAsJsonObject("provenance"),"trail")));return raw;}
  static boolean unassigned(ItemStack item){
    var data=item.getOrDefault(DataComponentTypes.CUSTOM_DATA,NbtComponent.DEFAULT);
    return item.isOf(Items.WRITABLE_BOOK)&&item.getCount()==1&&!data.contains(ID)&&!data.contains(PAYLOAD)&&!data.contains(PAGE_START);
  }
  /** Checked planner claims the supplied original on a native copy, never a newly constructed item. */
  static ItemStack claimedBook(ItemStack original,String reportId,String raw){
    require(unassigned(original));var marked=original.copy();var data=marked.getOrDefault(DataComponentTypes.CUSTOM_DATA,NbtComponent.DEFAULT).copyNbt();data.putString(ID,reportId);marked.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return updatedBook(marked,raw);
  }
  /** Depot projection permits only an unchanged native stack or this original report's exact update. */
  static ItemStack deliveryProjection(ItemStack original,ItemStack projected){
    if(ItemStack.areEqual(original,projected))return original.copy();
    require(original.isOf(Items.WRITABLE_BOOK)&&projected.isOf(Items.WRITABLE_BOOK));
    var exact=updatedBook(original,itemPayload(projected));require(ItemStack.areEqual(exact,projected));return exact;
  }
  static ItemStack updatedBook(ItemStack original,String raw){
    var report=decode(raw);require(original.isOf(Items.WRITABLE_BOOK)&&original.getCount()==1);var data=original.getOrDefault(DataComponentTypes.CUSTOM_DATA,NbtComponent.DEFAULT).copyNbt();require(data.getString(ID).equals(string(report.getAsJsonObject("provenance"),"trail")));
    if(data.contains(PAYLOAD)){String prior=data.getString(PAYLOAD);var old=decode(prior);int before=number(old.get("sequence"),1000000),after=number(report.get("sequence"),1000000);require(old.get("provenance").getAsJsonObject().get("trail").equals(report.getAsJsonObject("provenance").get("trail"))&&before<=after&&(before!=after||prior.equals(raw)));}
    var content=original.getOrDefault(DataComponentTypes.WRITABLE_BOOK_CONTENT,WritableBookContentComponent.DEFAULT);var existing=content.pages();var reportPages=nativePages(raw);int start=existing.size();
    if(data.contains(PAGE_START)){require(data.contains(PAGE_START,net.minecraft.nbt.NbtElement.INT_TYPE)&&data.contains(PAYLOAD));start=data.getInt(PAGE_START);var prior=nativePages(data.getString(PAYLOAD));require(start>=0&&start<=50&&existing.size()==start+prior.size());for(int i=0;i<prior.size();i++)require(existing.get(start+i).equals(RawFilteredPair.of(prior.get(i))));}
    require(start+reportPages.size()+(Set.of("preparing","outbound").contains(string(report,"phase"))?2:0)<=50);var combined=new ArrayList<RawFilteredPair<String>>(existing.subList(0,start));for(String page:reportPages)combined.add(RawFilteredPair.of(page));
    var next=original.copy();next.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,content.withPages(combined));data.putString(PAYLOAD,raw);data.putInt(PAGE_START,start);next.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return next;
  }
  /** Native pages contain the actual report; the optional command is only another view. */
  public static List<String> nativePages(String raw){
    var r=decode(raw);var p=r.getAsJsonObject("provenance");var lines=new ArrayList<String>();lines.add("EXPLORER REPORT");for(String key:List.of("trail","settlement","staff","dimension"))lines.add(key+": "+string(p,key));lines.add(string(r,"objective")+"; "+string(r,"phase")+"; snapshot "+r.get("sequence"));lines.add("Historical exposed blocks; six rays, radius2. Not mining stock or buried reserves.");lines.add("WALKED start sample0: "+r.getAsJsonObject("walked").get("start"));String moves=string(r.getAsJsonObject("walked"),"steps");var runs=new ArrayList<String>();for(int i=0;i<moves.length();){char code=moves.charAt(i);int n=CODES.indexOf(code),end=i+1;while(end<moves.length()&&moves.charAt(end)==code)end++;runs.add("NESW".charAt(n/3)+Integer.toString(HEIGHTS[n%3])+"x"+(end-i));i=end;}lines.add("Moves ("+moves.length()+"): "+(runs.isEmpty()?"none":String.join(" ",runs)));lines.add("Move key: N/E/S/W, then height change, x repeat count. Each move adds one walked sample. Targets excluded.");for(var v:r.getAsJsonArray("observed")){var o=v.getAsJsonObject();lines.add(string(o,"type")+" at "+o.get("at")+"; samples "+o.get("samples"));}lines.add("BLOCKED/UNKNOWN HISTORY");for(var v:r.getAsJsonArray("segments")){var o=v.getAsJsonObject();lines.add(string(o,"state")+": "+o.get("from")+" -> "+o.get("to"));}lines.add("Planned only: "+r.get("pending"));lines.add("Return target sample only: "+r.get("returnTarget"));lines.add("Beyond walked endpoint: UNKNOWN. No unwalked connection certified.");lines.add(r.get("limited").getAsBoolean()?"Some rays unknown. No absence claim.":"Observed facts only; no natural-origin claim.");lines.add(string(r,"note"));String text=String.join("\n",lines);var pages=new ArrayList<String>();for(int i=0;i<text.length();i+=256)pages.add(text.substring(i,Math.min(i+256,text.length())));require(pages.size()<=50);return pages;
  }
  public static List<String> pages(String raw){
    var r=decode(raw);var p=r.getAsJsonObject("provenance");var lines=new ArrayList<String>();lines.add("Explorer field report");for(String key:List.of("trail","settlement","staff","dimension"))lines.add(key+": "+string(p,key));lines.add("Objective "+string(r,"objective")+"; snapshot "+r.get("sequence")+"; phase "+string(r,"phase"));lines.add("Saved exposed observations, not current mining stock. Six rays, radius2; no unloaded inspection.");lines.add("WALKED POINTS (pending targets excluded)");var points=points(r);for(int i=0;i<points.size();i++)lines.add(i+": "+Arrays.toString(points.get(i)));lines.add("OBSERVATIONS");for(var value:r.getAsJsonArray("observed")){var o=value.getAsJsonObject();lines.add(string(o,"type")+" at "+Arrays.toString(coordinate(o.get("at")))+"; witnessed at walked samples "+o.get("samples"));}lines.add("BLOCKED / UNKNOWN SEGMENTS (historical)");for(var value:r.getAsJsonArray("segments")){var s=value.getAsJsonObject();lines.add(string(s,"state")+": "+s.get("from")+" -> "+s.get("to"));}lines.add("Planned only, not walked: "+r.get("pending"));lines.add("Return target only: "+r.get("returnTarget"));lines.add("Beyond the last walked point is UNKNOWN. No unwalked connection is certified.");lines.add(r.get("limited").getAsBoolean()?"Some survey rays were unknown; no absence-of-resource claim.":"Observed facts only; no buried reserve or natural-origin claim.");lines.add(string(r,"note"));var pages=new ArrayList<String>();var page=new StringBuilder();for(String line:lines){if(page.length()+line.length()+1>1500){pages.add(page.toString());page.setLength(0);}page.append(line).append('\n');}if(!page.isEmpty())pages.add(page.toString());return pages;
  }
  public static void showHeld(ServerPlayerEntity player,int page){var pages=pages(itemPayload(player.getMainHandStack()));require(page>=1&&page<=pages.size());player.sendMessage(Text.literal("Explorer report "+page+"/"+pages.size()+"\n"+pages.get(page-1)),false);}
  private ExplorerReport(){}
}
