package com.humor4fun.livingvillages;

import java.util.*;

/** Issue 50 prerequisite, deliberately independent of native actions and item serialization. */
final class RancherPolicy {
  private RancherPolicy() {}

  static final Map<String, List<String>> FEED = Map.of(
      "cow", List.of("wheat"), "sheep", List.of("wheat"),
      "pig", List.of("carrot", "potato", "beetroot"),
      "chicken", List.of("wheat_seeds", "beetroot_seeds", "melon_seeds", "pumpkin_seeds",
          "torchflower_seeds", "pitcher_pod"));

  /** Caller-order independent proof; this never invokes mating or creates offspring. */
  static boolean paidPair(String first,String second,String firstCustody,String secondCustody,String custody,String paidFirst,String paidSecond,boolean partial){
    return !partial&&text(first)&&text(second)&&!first.equals(second)&&text(custody)&&custody.equals(firstCustody)&&custody.equals(secondCustody)&&text(paidFirst)&&text(paidSecond)&&!paidFirst.equals(paidSecond)
        &&(first.equals(paidFirst)&&second.equals(paidSecond)||first.equals(paidSecond)&&second.equals(paidFirst));
  }

  record Point(int x, int y, int z) {}

  record Herd(int version, String id, String world, String dimension, String village,
      String staff, String authorizedBy, String species, Point min, Point max,
      List<String> animals, int limit, int breedingReserve, int feedReserve) {
    Herd {
      if (version != 1 || !text(id) || !text(world) || !text(dimension) || !text(village)
          || !text(staff) || !text(authorizedBy) || !text(species) || !FEED.containsKey(species))
        throw new IllegalArgumentException("Invalid herd authorization; preserve saved record");
      if (!point(min) || !point(max) || min.y != max.y || max.x - min.x < 2
          || max.x - min.x > 11 || max.z - min.z < 2 || max.z - min.z > 11)
        throw new IllegalArgumentException("Paddock interior must be level and 3–12 blocks wide and deep");
      if (Math.floorDiv(min.x - 1, 16) != Math.floorDiv(max.x + 1, 16)
          || Math.floorDiv(min.z - 1, 16) != Math.floorDiv(max.z + 1, 16))
        throw new IllegalArgumentException("Paddock and its perimeter must fit in one chunk");
      if (limit < 2 || limit > (species.equals("chicken") ? 16 : 12)
          || breedingReserve < 2 || breedingReserve > limit || feedReserve < 0 || feedReserve > 64)
        throw new IllegalArgumentException("Invalid herd population or reserve limit");
      if (animals == null || animals.size() > limit
          || animals.stream().anyMatch(a -> !text(a)) || new HashSet<>(animals).size() != animals.size())
        throw new IllegalArgumentException("Authorize explicit unique existing animal identities");
      animals = List.copyOf(animals);
    }

    boolean inside(double x, double y, double z) {
      return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
          && x >= min.x && x < max.x + 1 && z >= min.z && z < max.z + 1
          && y >= min.y && y < min.y + 2;
    }
  }

  // Boxed booleans intentionally distinguish unknown ownership/readiness from false.
  record Animal(String id, String world, String dimension, String species,
      double x, double y, double z, boolean alive, boolean loaded, String name,
      boolean ownershipKnown, Boolean tamed, Boolean owned, Boolean leashed,
      Boolean adult, Boolean nativeCanBreed, Boolean inLove) {
    boolean protectedAnimal() {
      return !ownershipKnown || name == null || !name.isEmpty()
          || !Boolean.FALSE.equals(tamed) || !Boolean.FALSE.equals(owned)
          || !Boolean.FALSE.equals(leashed);
    }
  }

  static void authorized(Herd herd, Animal animal) {
    if (animal == null || !herd.animals.contains(animal.id)
        || !herd.world.equals(animal.world) || !herd.dimension.equals(animal.dimension)
        || !herd.species.equals(animal.species) || !animal.alive || !animal.loaded
        || !herd.inside(animal.x, animal.y, animal.z))
      throw new IllegalArgumentException("Load the original authorized living animal in its assigned paddock");
    if (animal.protectedAnimal())
      throw new IllegalArgumentException("Named, tamed, owned, leashed or unresolved animals remain player-managed");
  }

  static Herd propose(Herd herd, List<Animal> observed, List<Herd> existing) {
    if(herd.animals.isEmpty())throw new IllegalArgumentException("Authorize at least one existing living animal");
    for (var other : existing) {
      if (!other.world.equals(herd.world) || !other.dimension.equals(herd.dimension)) continue;
      if (other.id.equals(herd.id) || other.animals.stream().anyMatch(herd.animals::contains))
        throw new IllegalArgumentException("An existing herd already owns this identity; explicit release is required");
      if (other.min.y == herd.min.y && other.min.x <= herd.max.x && other.max.x >= herd.min.x
          && other.min.z <= herd.max.z && other.max.z >= herd.min.z)
        throw new IllegalArgumentException("Assigned paddocks may not overlap");
    }
    for (var id : herd.animals) {
      var found = observed.stream().filter(a -> a != null && id.equals(a.id)).toList();
      if (found.size() != 1)
        throw new IllegalArgumentException("Resolve exactly one existing animal for every authorized identity");
      authorized(herd, found.getFirst());
    }
    return herd;
  }

  static List<String> pair(Herd herd, List<Animal> population, int pendingBirths) {
    if (pendingBirths < 0 || pendingBirths > herd.limit)
      throw new IllegalArgumentException("Resolve local population and pending native births");
    var ids = new HashSet<String>();
    for (var animal : population)
      if (animal == null || !text(animal.id) || !ids.add(animal.id) || !animal.loaded || !animal.alive
          || !herd.world.equals(animal.world) || !herd.dimension.equals(animal.dimension)
          || !herd.inside(animal.x, animal.y, animal.z))
        throw new IllegalArgumentException("Resolve complete unique loaded paddock population");
    if (population.size() + pendingBirths >= herd.limit)
      throw new IllegalArgumentException("Local population limit reached; move livestock or finish pending births");
    var ready = population.stream().filter(a -> herd.animals.contains(a.id)
        && !a.protectedAnimal() && herd.species.equals(a.species)
        && Boolean.TRUE.equals(a.adult) && Boolean.TRUE.equals(a.nativeCanBreed)
        && Boolean.FALSE.equals(a.inLove)).sorted(Comparator.comparing(Animal::id)).toList();
    if (ready.size() < herd.breedingReserve)
      throw new IllegalArgumentException("Keep the configured number of eligible adult breeding stock");
    for (int i = 0; i < ready.size(); i++) for (int j = i + 1; j < ready.size(); j++) {
      var first = ready.get(i); var second = ready.get(j);
      double dx = first.x - second.x, dy = first.y - second.y, dz = first.z - second.z;
      if (dx * dx + dy * dy + dz * dz <= 9) return List.of(first.id, second.id);
    }
    throw new IllegalArgumentException("Bring two eligible authorized adults within native working reach");
  }

  static String feed(String species, Map<String, Integer> counts, int reserve) {
    if (!text(species) || !FEED.containsKey(species) || reserve < 0 || reserve > 64 || counts == null
        || counts.entrySet().stream().anyMatch(e -> !text(e.getKey()) || e.getValue() == null || e.getValue() < 0))
      throw new IllegalArgumentException("Resolve real ordinary species feed");
    for (var feed : FEED.get(species)) if (counts.getOrDefault(feed, 0) >= reserve + 2) return feed;
    throw new IllegalArgumentException("Supply two species feed items above the configured feed reserve");
  }

  /** Physical stock plan only; mixed accepted foods retain one total reserve. */
  static List<String> feedPlan(String species,Map<String,Integer> counts,int reserve,int unpaid){
    if(!text(species)||!FEED.containsKey(species)||reserve<0||reserve>64||unpaid<1||unpaid>2||counts==null||counts.entrySet().stream().anyMatch(e->!text(e.getKey())||e.getValue()==null||e.getValue()<0))
      throw new IllegalArgumentException("Resolve real ordinary species feed");
    long total=0;for(var id:FEED.get(species))total+=counts.getOrDefault(id,0);
    if(total<reserve+unpaid)throw new IllegalArgumentException("Supply species feed above the configured feed reserve for every unpaid parent");
    var selected=new ArrayList<String>();for(var id:FEED.get(species))for(int n=0;n<Math.min(counts.getOrDefault(id,0),unpaid)&&selected.size()<unpaid;n++)selected.add(id);
    return List.copyOf(selected);
  }

  record Block(boolean loaded, Boolean solid, Boolean fluid, Boolean passable, Boolean closedAnimalBarrier) {}
  interface Reader { Block read(Point p); }
  private static Block loaded(Reader reader, Point point) {
    var block = reader.read(point);
    if (block == null || !block.loaded)
      throw new IllegalArgumentException("Load the entire paddock and perimeter");
    return block;
  }
  static void inspect(Herd herd, Reader reader) {
    for (int x = herd.min.x; x <= herd.max.x; x++) for (int z = herd.min.z; z <= herd.max.z; z++) {
      var floor = loaded(reader, new Point(x, herd.min.y - 1, z));
      if (!Boolean.TRUE.equals(floor.solid) || !Boolean.FALSE.equals(floor.fluid))
        throw new IllegalArgumentException("Restore safe solid paddock flooring");
      for (int y = herd.min.y; y <= herd.min.y + 1; y++) {
        var air = loaded(reader, new Point(x, y, z));
        if (!Boolean.TRUE.equals(air.passable) || !Boolean.FALSE.equals(air.fluid))
          throw new IllegalArgumentException("Restore two clear dry blocks above the paddock floor");
      }
    }
    for (int x = herd.min.x - 1; x <= herd.max.x + 1; x++) for (int z = herd.min.z - 1; z <= herd.max.z + 1; z++) {
      if (x != herd.min.x - 1 && x != herd.max.x + 1 && z != herd.min.z - 1 && z != herd.max.z + 1) continue;
      var lower = loaded(reader, new Point(x, herd.min.y, z));
      if (!Boolean.FALSE.equals(lower.fluid)) throw new IllegalArgumentException("Restore the paddock enclosure");
      if (Boolean.TRUE.equals(lower.closedAnimalBarrier)) continue;
      var upper = loaded(reader, new Point(x, herd.min.y + 1, z));
      if (!Boolean.TRUE.equals(lower.solid) || !Boolean.TRUE.equals(upper.solid) || !Boolean.FALSE.equals(upper.fluid))
        throw new IllegalArgumentException("Close gates and restore the paddock enclosure");
    }
  }

  private static boolean text(String value) { return value != null && !value.isEmpty() && value.length() <= 200; }
  private static boolean point(Point p) {
    return p != null && p.x >= -29999984 && p.x <= 29999984 && p.z >= -29999984
        && p.z <= 29999984 && p.y >= -63 && p.y <= 509;
  }
}
