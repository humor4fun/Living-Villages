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
    var report=ExplorerReport.updatedBook(original,fixture());assertTrue(ItemStack.areEqual(original,before));assertEquals(1,report.getCount());assertEquals(pages.pages().get(0),report.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).pages().get(0));assertTrue(report.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).pages().size()>1);assertTrue(String.join("",report.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).stream(false).toList()).contains("iron_ore"));assertEquals(original.get(DataComponentTypes.CUSTOM_NAME),report.get(DataComponentTypes.CUSTOM_NAME));assertEquals("must survive",report.get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("other:personal"));assertEquals(fixture(),ExplorerReport.itemPayload(report));
    var stale=ExplorerReport.decode(fixture());stale.addProperty("sequence",6);assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(report,ExplorerReport.encode(stale)));assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(report,"bad"));assertEquals(fixture(),ExplorerReport.itemPayload(report));
  }
  @Test void invalidFutureSamplesOffRayAndOversizeNeverBecomeReportEvidence() throws Exception {
    var future=ExplorerReport.decode(fixture());future.getAsJsonArray("observed").get(0).getAsJsonObject().getAsJsonArray("samples").set(0,new JsonPrimitive(3));assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(future));
    var offRay=ExplorerReport.decode(fixture());offRay.getAsJsonArray("observed").get(0).getAsJsonObject().getAsJsonArray("at").set(2,new JsonPrimitive(1));assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(offRay));assertThrows(IllegalArgumentException.class,()->ExplorerReport.decode(" ".repeat(ExplorerReport.MAX_BYTES+1)));
    var unknown=ExplorerReport.decode(fixture());unknown.addProperty("version",2);assertThrows(IllegalArgumentException.class,()->ExplorerReport.encode(unknown));
  }
  @Test void nativePagesAppendWithoutDuplicationAndRefuseCapacityOrEditedText() throws Exception {
    var book=new ItemStack(Items.WRITABLE_BOOK);var data=new NbtCompound();data.putString(ExplorerReport.ID,"fixture_expedition");book.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));var diary=new RawFilteredPair<String>("Personal original",java.util.Optional.of("Filtered original"));book.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,new WritableBookContentComponent(List.of(diary)));var updated=ExplorerReport.updatedBook(book,fixture());var retry=ExplorerReport.updatedBook(updated,fixture());assertTrue(ItemStack.areEqual(updated,retry));assertEquals(diary,retry.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).pages().get(0));assertTrue(String.join("",retry.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).stream(false).toList()).contains("iron_ore"));assertTrue(ExplorerReport.nativePages(fixture()).stream().allMatch(p->p.length()<=256));
    var full=book.copy();full.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,new WritableBookContentComponent(java.util.Collections.nCopies(50,diary)));var before=full.copy();assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(full,fixture()));assertTrue(ItemStack.areEqual(before,full));
    var edited=updated.copy();var pages=new java.util.ArrayList<>(edited.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).pages());pages.set(1,RawFilteredPair.of("Player edits must survive"));edited.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,new WritableBookContentComponent(pages));assertThrows(IllegalArgumentException.class,()->ExplorerReport.updatedBook(edited,fixture()));assertEquals("Player edits must survive",edited.get(DataComponentTypes.WRITABLE_BOOK_CONTENT).pages().get(1).raw());
  }

}
