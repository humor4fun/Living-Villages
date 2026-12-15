// A small visual sample; the remaining room functions get a concise directory.
export const ROOM_SHOWCASE=['bedroom','kitchen','library','carpentry_workshop'];
const coreDescriptions={
 bedroom:'A sleeping space with a bed, personal storage and books.',
 master_bedroom:'A larger private sleeping area with clothing storage.',
 guest_bedroom:'A bed and personal storage for a visiting guest.',
 living_room:'Shared seating, books and storage for everyday gatherings.',
 living_kitchen:'Cooking and household storage combined in one shared space.',
 kitchen:'Food preparation with a smoker, washing tub and worktable.',
 sitting_room:'A quiet seating area with books and nearby storage.',
 dining_room:'A dedicated place for shared meals and tableware.',
 library:'Bookshelves and a lectern for reading and reference.',
 study:'A private reading and writing space with book storage.',
 foyer:'An entrance area for arrivals, belongings and a first welcome.',
 storage_room:'Barrels and a worktable for household supplies.',
 wine_cellar:'Fruit, honey, bottles and bottling fittings for juice provisions.',
 utility_closet:'A compact service space for tools and cleaning supplies.',
 private_sitting_room:'A secluded retreat with seating, books and personal storage.'
};
export const roomDescription=room=>coreDescriptions[room.id]??room.description;
