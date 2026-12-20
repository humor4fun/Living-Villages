package com.humor4fun.livingvillages;
import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.component.type.WritableBookContentComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.*;
import org.junit.jupiter.api.Test;
class ExplorerReportTest {
  @org.junit.jupiter.api.BeforeAll static void bootstrap(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
  String fixture() throws java.io.IOException {try(var in=getClass().getResourceAsStream("/explorer-report-v1.json")){return new String(in.readAllBytes(),StandardCharsets.UTF_8).trim();}}
  @Test void sharedPortableVectorReadsAllFactsAndRouteEvidenceWithoutAnyWorld() throws Exception {
    String raw=fixture();var report=ExplorerReport.decode(raw);assertEquals(3,ExplorerReport.points(report).size());assertArrayEquals(new int[]{2,64,0},ExplorerReport.points(report).getLast());String text=String.join("\n",ExplorerReport.pages(raw));for(String expected:List.of("fixture_explorer","minecraft:overworld","iron_ore","blocked","unknown","UNKNOWN"))assertTrue(text.contains(expected));assertTrue(ExplorerReport.encode(report).length()<=ExplorerReport.MAX_BYTES);
  }
  @Test void updatePreservesOriginalPagesNameForeignDataAndRejectsStaleOrInvalidPayload() throws Exception {
    var original=new ItemStack(Items.WRITABLE_BOOK);original.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Existing diary"));var pages=new WritableBookContentComponent(List.of(RawFilteredPair.of("Keep these non-report pages")));original.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,pages);var data=new NbtCompound();data.putString(ExplorerReport.ID,"fixture_expedition");data.putString("other:personal","must survive");original.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));var before=original.copy();
    var report=ExplorerReport.updatedBook(original,fixture());assertTrue(ItemStack.areEqual(original,before));assertEquals(1,report.getCount());assertEquals(pages,report.get(DataComponentTypes.WRITABLE_BOOK_CONTENT));assertEquals(original.get(DataComponentTypes.CUSTOM_NAME),report.get(DataComponentTypes.CUSTOM_NAME));assertEquals("must survive",report.get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("other:personal"));assertEquals(fixture(),ExplorerReport.itemPayload(report));
    var stale=ExplorerReport.decode(fixture());stale.addProperty("sequence",6);assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(report,ExplorerReport.encode(stale)));assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(report,"bad"));assertEquals(fixture(),ExplorerReport.itemPayload(report));
  }
  @Test void invalidFutureSamplesOffRayAndOversizeNeverBecomeReportEvidence() throws Exception {
    var future=ExplorerReport.decode(fixture());future.getAsJsonArray("observed").get(0).getAsJsonObject().getAsJsonArray("samples").set(0,new JsonPrimitive(3));assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(future));
    var offRay=ExplorerReport.decode(fixture());offRay.getAsJsonArray("observed").get(0).getAsJsonObject().getAsJsonArray("at").set(2,new JsonPrimitive(1));assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(offRay));assertThrows(IllegalArgumentException.class,()->ExplorerReport.decode(" ".repeat(ExplorerReport.MAX_BYTES+1)));
    var unknown=ExplorerReport.decode(fixture());unknown.addProperty("version",2);assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(unknown));
  }
}
