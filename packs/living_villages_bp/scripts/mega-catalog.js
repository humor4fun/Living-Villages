// Original voxel interpretations, never imported replicas or branded assets.
// Dimensions are deliberately bounded by the existing recoverable 90k-cell limit.
const entry=(name,inspiration,form,w,d,h,tier,features)=>({name,inspiration,form,w,d,h,tier,features});
export const MEGAS={
 mega_eiffel:entry("Sky lattice monument","Eiffel Tower","lattice",31,31,89,1,"Four splayed legs, cross braces, two observation decks and a needle"),
 mega_sphinx:entry("Great guardian sphinx","Great Sphinx of Giza","sphinx",37,61,31,1,"Reclining lion, extended paws, royal head and an interior gallery"),
 mega_clock:entry("Grand bell clock tower","Elizabeth Tower / Big Ben","clock",25,25,101,1,"Four static clock faces, belfry, corner turrets and a pointed crown"),
 mega_empire:entry("Empire skyline tower","Empire State Building","empire",29,29,103,3,"Art Deco setbacks, repeated window bays, observation floor and mast"),
 mega_stadium:entry("Grand football stadium","Wembley and bowl stadiums","stadium",63,47,27,2,"Marked football pitch, goals, stepped stands, player tunnels and roof edges"),
 mega_pyramid:entry("Great pyramid monument","Great Pyramid of Giza","pyramid",53,53,31,1,"Four sloping faces, processional entrance and a treasury chamber"),
 mega_colosseum:entry("Grand ring amphitheatre","Colosseum","colosseum",49,43,37,2,"Oval arena, repeated arched arcades, tiered galleries and entrances"),
 mega_parthenon:entry("High column temple","Parthenon","parthenon",41,53,31,1,"Perimeter colonnade, raised cella and triangular pediments"),
 mega_pantheon:entry("Grand oculus rotunda","Pantheon in Rome","pantheon",43,43,45,2,"Columned portico, drum, hemispherical shell and open oculus"),
 mega_taj:entry("Moon garden mausoleum","Taj Mahal","taj",47,47,39,3,"Central dome, four minarets, symmetric halls and cross garden paths"),
 mega_hagia:entry("Great pendentive hall","Hagia Sophia","hagia",43,47,43,3,"Central dome, cascading half domes, buttresses and slender towers"),
 mega_notre:entry("Twin bell cathedral","Notre-Dame de Paris","notre",37,57,41,2,"Twin front towers, rose window, long nave and flying buttress rhythm"),
 mega_basil:entry("Many domes cathedral","Saint Basil's Cathedral","basil",43,43,47,3,"Clustered bulbous domes, central spire and connected galleries"),
 mega_angkor:entry("Temple mountain complex","Angkor Wat","angkor",49,49,37,3,"Five stepped sanctuary towers, concentric terraces and an axial approach"),
 mega_borobudur:entry("Terraced stupa sanctuary","Borobudur","borobudur",49,49,35,2,"Square terraces, circular upper rings, small stupas and central crown"),
 mega_chichen:entry("Four stair step temple","El Castillo at Chichen Itza","chichen",49,49,37,1,"Nine stepped terraces, four ceremonial stairs and a summit sanctuary"),
 mega_petra:entry("Carved treasury monument","Al-Khazneh at Petra","petra",47,31,55,1,"Two storey column facade, broken pediment, central tholos and inner treasury"),
 mega_himeji:entry("White tiered mountain keep","Himeji Castle","himeji",43,43,47,3,"Stacked keeps, sweeping overhanging roofs and walled approach"),
 mega_forbidden:entry("Imperial axial palace","Forbidden City","forbidden",57,53,29,2,"Three ceremonial courts, roofed halls and paired side pavilions"),
 mega_versailles:entry("Grand garden palace","Palace of Versailles","versailles",63,43,31,3,"Long palace wings, central royal hall and formal garden parterres"),
 mega_neuschwanstein:entry("Fairytale ridge castle","Neuschwanstein Castle","neuschwanstein",43,49,41,3,"Asymmetric keep, tall slender turret, courts and steep rooflines"),
 mega_alhambra:entry("Court of arches palace","Alhambra","alhambra",53,53,31,2,"Enclosed arcaded court, cross paths and corner defensive towers"),
 mega_mont:entry("Terraced abbey citadel","Mont-Saint-Michel","mont",43,43,47,3,"Layered hill terraces, abbey crown and winding exterior approach"),
 mega_pisa:entry("Leaning arcade tower","Leaning Tower of Pisa","pisa",29,29,83,1,"Offset stacked arcade rings, open belfry and a spiral visitor stair"),
 mega_cn:entry("Needle observation tower","CN Tower","needle",29,29,103,3,"Slender shaft, broad observation pod and long broadcast needle"),
 mega_space:entry("Saucer observation tower","Space Needle","space",33,33,79,2,"Three sloping supports, saucer observation deck and a central mast"),
 mega_burj:entry("Stepped desert supertower","Burj Khalifa","burj",29,29,105,3,"Three-wing floor plate, spiraling setbacks and a needle spire"),
 mega_chrysler:entry("Radiant crown skyscraper","Chrysler Building","chrysler",31,31,91,3,"Setback tower, repeated window bays and a tiered fan crown"),
 mega_flatiron:entry("Triangular city tower","Flatiron Building","flatiron",37,43,53,2,"Wedge plan, narrow prow, window grid and strong cornice"),
 mega_brandenburg:entry("Six passage ceremonial gate","Brandenburg Gate","brandenburg",57,29,43,1,"Six paired columns, five passages, entablature and abstract chariot crown"),
 mega_arc:entry("Grand triumphal arch","Arc de Triomphe","arc",43,35,55,1,"Huge central vault, paired piers, sculpted relief bands and viewing roof"),
 mega_bridge:entry("Twin tower raised viaduct","Tower Bridge","bridge",63,31,43,2,"Two castle towers, upper walkway and suspended dry-land deck"),
 mega_opera:entry("Great sail opera house","Sydney Opera House","opera",57,47,33,2,"Overlapping pointed sail shells, broad podium and performance halls"),
 mega_spiral:entry("Spiral gallery museum","Solomon R. Guggenheim Museum","spiral",43,43,45,2,"Widening spiral exterior, central atrium and rising gallery promenade"),
 mega_crystal:entry("Great glass exhibition hall","Crystal Palace","crystal",63,47,29,2,"Repeating glass bays, long nave, taller transept and planted exhibition courts")
};
export const MEGA_TYPES=Object.fromEntries(Object.entries(MEGAS).map(([id,m])=>[id,m.name]));
export const MEGA_VARIANTS=Object.fromEntries(Object.keys(MEGAS).map(id=>[id,[id+"_heritage",id+"_terraces",id+"_grand"]]));
export const MEGA_LABELS=Object.fromEntries(Object.entries(MEGA_VARIANTS).flatMap(([id,vs])=>vs.map((v,i)=>[v,["Heritage composition","Garden terraces","Grand ceremonial composition"][i]])));
export const MEGA_TIERS={1:{buildings:6,residents:12},2:{buildings:10,residents:24},3:{buildings:14,residents:40}};
export function megaRequirement(id){return MEGAS[id] ? MEGA_TIERS[MEGAS[id].tier] : undefined;}
// Housed managed residents remain counted while unloaded. Original villagers
// are not guessed from a changing loaded-entity census.
export function megaEligibility(v,id){const need=megaRequirement(id);return !need || v.completed.length>=need.buildings && v.residents.filter(r=>r.home).length>=need.residents;}
