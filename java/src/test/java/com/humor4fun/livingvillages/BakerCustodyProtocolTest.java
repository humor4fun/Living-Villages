package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

/** Real checked WAL/reopen regressions; no server, mocked journal or duplicated transition graph. */
class BakerCustodyProtocolTest {
  private static int checks;
  private static void check(boolean ok, String message) { checks++;if (!ok) throw new AssertionError(message); }
  private static NbtCompound item(String id, int count) {
    var n = new NbtCompound();n.putString("id", id);n.putInt("count", count);return n;
  }
  private static NbtCompound address(long pos, int slot) {
    var n = new NbtCompound();n.putLong("pos", pos);n.putUuid("store", UUID.randomUUID());n.putInt("slot", slot);return n;
  }
  private static NbtCompound recipe(String recipe, int count) {
    var n = NativeCustody.prepared(address(1, 0), address(2, 0), item(recipe.equals("baker_flour") ? "living_villages:flour" : "minecraft:wheat", count));
    n.putString("recipe", recipe);n.putInt("recipeCustody", 2);
    n.put("inputSnapshot", n.getCompound("payload").copy());n.put("creditPayload", item(recipe.equals("miller_flour") ? "living_villages:flour" : "minecraft:bread", recipe.equals("miller_flour") ? 3 : 1));
    n.putString("opaqueFutureMetadata", "must stay unchanged");return n;
  }
  private static NbtCompound phase(NbtCompound r, String value) {
    var n = r.copy();n.putString("phase", value);
    if (Set.of("done", "aborted").contains(value))
      for (String key : Set.of("payload", "inputSnapshot", "creditPayload")) n.remove(key);
    return n;
  }
  private static NbtCompound intent(NbtCompound r, int slot) {
    var n = r.copy();var at = r.getCompound("source").copy();at.putInt("slot", slot);
    n.put("remainder", at);n.putString("recipeStage", "remainder_admit");return n;
  }
  private static NbtCompound finalIntent(NbtCompound r, boolean cancel) {
    var n = phase(r, "admit");n.putBoolean("returning", cancel);
    n.put("admission", n.getCompound(cancel ? "source" : "destination").copy());return n;
  }
  private static final class Wal implements AutoCloseable {
    final Path file;final String id;
    Wal() throws IOException {
      file = Files.createTempDirectory("baker-wal-unit-").resolve("journal.nbt");id = new CustodyJournal(file).issue();
    }
    NbtCompound get() throws IOException { return new CustodyJournal(file).get(id); }
    void put(NbtCompound n) throws IOException {
      new CustodyJournal(file).put(id, n);check(get().equals(n), "Exact committed record survives reopen");
    }
    void refuse(NbtCompound n) throws IOException {
      var bytes = Files.readAllBytes(file);var before = get();boolean rejected = false;
      try { new CustodyJournal(file).put(id, n); } catch (IOException expected) { rejected = true; }
      check(rejected, "Invalid transition must be rejected: " + n);
      check(Arrays.equals(bytes, Files.readAllBytes(file)), "Refusal preserves committed file bytes");
      check(Objects.equals(before, get()), "Refusal preserves reopened authority");
    }
    public void close() throws IOException {
      try (var paths = Files.walk(file.getParent())) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  @Test void fiveStepRemainderProtocolReopensEveryCommitAndRetriesUncreditedOutput() throws Exception {
    for (String recipeId : List.of("baker_bread", "miller_flour", "baker_flour")) {

    try (var w = new Wal()) {
      w.put(recipe(recipeId, 12));w.put(phase(w.get(), "owned"));w.put(intent(w.get(), 1));
      w.put(intent(w.get(), 2)); // Loaded absent receipt: select a different empty source-half slot.
      var proved = w.get();proved.putString("recipeStage", "remainder_done");w.put(proved);
      w.put(finalIntent(w.get(), false));w.put(phase(w.get(), "owned"));
      var retry = finalIntent(w.get(), false);retry.getCompound("admission").putInt("slot", 3);w.put(retry);
      w.put(phase(w.get(), "done"));
      var replay = w.get();replay.putString("phase", "owned");w.refuse(replay);
    }

    }
  }

  @Test void wholeTwelveCancellationBeforeProofAndOnlyThreeAfterProofRemainDistinct() throws Exception {
    for (String recipeId : List.of("baker_bread", "miller_flour", "baker_flour")) {

    for (boolean hasIntent : new boolean[] {false, true}) try (var w = new Wal()) {
      w.put(recipe(recipeId, 12));w.put(phase(w.get(), "owned"));
      if (hasIntent) {
        w.put(intent(w.get(), 0));var reset = w.get();reset.remove("recipeStage");reset.remove("remainder");reset.putBoolean("returning", true);w.put(reset);
        w.refuse(intent(w.get(), 1)); // Cancellation cannot become another manufacture attempt.
      }
      w.put(finalIntent(w.get(), true));check(w.get().getCompound("payload").getInt("count") == 12, "Unproved cancellation retains whole original");
      check(!w.get().contains("remainder"), "No authority says nine wheat escaped");w.put(phase(w.get(), "done"));
    }
    try (var w = new Wal()) {
      w.put(recipe(recipeId, 12));w.put(phase(w.get(), "owned"));w.put(intent(w.get(), 0));
      var proved = w.get();proved.putString("recipeStage", "remainder_done");w.put(proved);
      var reset = w.get();reset.remove("recipeStage");reset.remove("remainder");reset.putBoolean("returning", true);w.refuse(reset);
      w.put(finalIntent(w.get(), true));check(w.get().getString("recipeStage").equals("remainder_done"), "Collected public nine retains proved authority for only-three return");
      w.put(phase(w.get(), "done"));
    }
    try (var w = new Wal()) {
      w.put(recipe(recipeId, 3));w.put(phase(w.get(), "owned"));w.refuse(intent(w.get(), 0));
      w.put(finalIntent(w.get(), false));w.put(phase(w.get(), "done"));
    }

    }
  }

  @Test void authorityMutationsAndGenericSamePhaseRemainRefusedWithBytesIntact() throws Exception {
    for (String recipeId : List.of("baker_bread", "miller_flour", "baker_flour")) {

    try (var w = new Wal()) {
      w.put(recipe(recipeId, 12));w.put(phase(w.get(), "owned"));
      List<Consumer<NbtCompound>> changes = List.of(
          n -> n.putString("recipe", "other"), n -> n.remove("recipe"),
          n -> n.putInt("recipeCustody", 1), n -> n.getCompound("inputSnapshot").putInt("count", 9),
          n -> n.getCompound("payload").putInt("count", 9), n -> n.getCompound("creditPayload").putInt("count", 2),
          n -> n.getCompound("source").putLong("pos", 99), n -> n.getCompound("destination").putUuid("store", UUID.randomUUID()),
          n -> n.putString("opaqueFutureMetadata", "rewritten"), n -> n.putInt("version", 3),
          n -> n.getCompound("creditPayload").putString("id", "minecraft:diamond"),
          n -> { n.getCompound("inputSnapshot").putInt("count", 2);n.getCompound("payload").putInt("count", 2); },
          n -> n.getCompound("inputSnapshot").putString("components", "invented"),
          n -> n.put("admission", n.getCompound("destination").copy()),
          n -> n.putString("recipeStage", "remainder_done"), n -> n.getCompound("remainder").putLong("pos", 99));
      for (var mutate : changes) { var n = intent(w.get(), 1);mutate.accept(n);w.refuse(n); }
      w.refuse(finalIntent(w.get(), false)); // Cannot skip remainder payment.
      w.put(intent(w.get(), 1));
      var reset = w.get();reset.remove("recipeStage");reset.remove("remainder");w.refuse(reset);
      var wrongProof = w.get();wrongProof.putString("recipeStage", "remainder_done");wrongProof.getCompound("remainder").putInt("slot", 2);w.refuse(wrongProof);
      var done = w.get();done.putString("recipeStage", "remainder_done");w.put(done);
      w.refuse(intent(w.get(), 1));
      w.put(finalIntent(w.get(), true));var reverse = phase(w.get(), "owned");reverse.putBoolean("returning", false);w.refuse(reverse);
    }
    try (var w = new Wal()) {
      w.put(recipe(recipeId, 12));w.put(phase(w.get(), "aborted"));
      var changed = w.get();changed.putBoolean("returning", true);w.refuse(changed);
    }
    try (var w = new Wal()) {
      var generic = NativeCustody.prepared(address(3, 0), address(4, 0), item("minecraft:diamond", 1));
      w.put(generic);w.put(phase(w.get(), "owned"));var changed = w.get();changed.putString("unknown", "arbitrary owned mutation");w.refuse(changed);
      var injected = recipe(recipeId, 12);injected.putString("phase", "owned");w.refuse(injected);
    }

    }
  }

  @Test void malformedReopenAndInitialLaterPhasesPreserveRawFile() throws Exception {
    for (String recipeId : List.of("baker_bread", "miller_flour", "baker_flour")) {

    try (var w = new Wal()) {
      var early = recipe(recipeId, 12);early.putString("phase", "owned");w.refuse(early);
      w.put(recipe(recipeId, 12));var root = CustodyJournal.read(w.file);root.getCompound("operations").getCompound(w.id).putString("recipeStage", "invented");
      CustodyJournal.write(w.file, root);var raw = Files.readAllBytes(w.file);boolean refused = false;
      try { new CustodyJournal(w.file); } catch (IOException expected) { refused = true; }
      check(refused && Arrays.equals(raw, Files.readAllBytes(w.file)), "Unsupported reopened stage preserves raw file");
    }

    }
  }

  @Test void exactThreeRecipePayloadShapesAndMalformedInitialAuthority() throws Exception {
    for(String recipeId:List.of("baker_bread","miller_flour","baker_flour")) {
      var valid=recipe(recipeId,3);NativeCustody.require(valid);
      check(valid.getCompound("creditPayload").getInt("count")== (recipeId.equals("miller_flour")?3:1),"Exact recipe yield");
      List<Consumer<NbtCompound>> malformed=List.of(
          n->n.getCompound("creditPayload").putInt("count",64),
          n->n.getCompound("creditPayload").putString("id","minecraft:diamond"),
          n->{n.getCompound("inputSnapshot").putString("id","minecraft:sugar");n.getCompound("payload").putString("id","minecraft:sugar");},
          n->n.getCompound("creditPayload").putString("components","opaque"),
          n->n.getCompound("inputSnapshot").putByte("count",(byte)3),
          n->n.putString("recipe","unregistered_flour"),
          n->n.put("sortInput",new NbtCompound()));
      for(var mutate:malformed)try(var w=new Wal()) {var bad=valid.copy();mutate.accept(bad);w.refuse(bad);}
      for(String other:List.of("baker_bread","miller_flour","baker_flour"))if(!other.equals(recipeId))try(var w=new Wal()) {
        w.put(recipe(recipeId,12));w.put(phase(w.get(),"owned"));var changed=intent(w.get(),1);changed.putString("recipe",other);w.refuse(changed);
        // Even a fully well-typed replacement recipe cannot change committed authority.
        var coherent=intent(w.get(),1);var replacement=recipe(other,12);coherent.putString("recipe",other);
        for(String key:Set.of("inputSnapshot","payload","creditPayload"))coherent.put(key,replacement.get(key).copy());w.refuse(coherent);
      }
    }
  }

  public static void main(String[] args) throws Exception {
    var t = new BakerCustodyProtocolTest();t.fiveStepRemainderProtocolReopensEveryCommitAndRetriesUncreditedOutput();
    t.wholeTwelveCancellationBeforeProofAndOnlyThreeAfterProofRemainDistinct();t.authorityMutationsAndGenericSamePhaseRemainRefusedWithBytesIntact();
    t.malformedReopenAndInitialLaterPhasesPreserveRawFile();t.exactThreeRecipePayloadShapesAndMalformedInitialAuthority();System.out.println("Baker actual CustodyJournal/reopen checks passed: " + checks);
  }

  @Test void packagedCakeWalReopensExactFoodAndBucketsAndRejectsCreditTampering() throws Exception {
    try(var w=new Wal()){
      var input=BakeryBatchRecipeTest.box("bakery_cake");
      var r=NativeCustody.prepared(address(1,0),address(2,0),input);
      r.putString("recipe","bakery_cake");r.putInt("recipeCustody",3);r.put("inputSnapshot",input.copy());r.put("creditPayload",BakeryBatchRecipe.bake(input,"bakery_cake"));
      w.put(r);w.put(phase(w.get(),"owned"));
      var changed=w.get();changed.getCompound("creditPayload").putString("id","minecraft:blue_shulker_box");w.refuse(changed);
      w.refuse(intent(w.get(),1));w.put(finalIntent(w.get(),false));w.put(phase(w.get(),"owned"));w.put(finalIntent(w.get(),false));w.put(phase(w.get(),"done"));
      var replay=w.get();replay.putString("phase","owned");w.refuse(replay);
    }
  }
}
