# The temple: Data/Citadel

Checked with all seven rooms and fifteen towers. Little-endian.

**`.zzz`:** u32 unpacked size, then zlib data: a model as in MODEL_FORMAT.md, with skins inside as in CREATURE_FORMAT.md.

## Rooms: engine/

`main`, `savegame`, `creature`, `challenge`, `options`, `credits` (the Library) and `multi` (the Future Room), each with
`water`, `dome` or `floor` files beside it. `lo` files are simpler copies. All rooms share one set of coordinates, with the
main hall in the middle, the way in at +z, and the others through its doors. `movement` covers all of them and is probably
where the camera may go; we don't use it.

**Baked light:** u32 at 72 points to a block: u32 size, vertices, submeshes, offset of coordinates, offset of records.
Coordinates are two floats for every vertex of the file in order. Records are 32 bytes, one per submesh: u32 2 or 4 (0 =
none), u32 0, u32 skin number of the light map, u32 colour, rest 0. We draw colour = skin * light map * 2, a little lifted.

**Materials:** type 4 is see-through by the skin's alpha. The floors of the main hall, the Challenge Room and the Library
are, so we draw the room upside down beneath them.

**Surfaces filled in while running:** 2 triangles with no skin and coordinates 0 to 1: a picture. 12 triangles: a scroll's
page. Single triangles without a skin above the doors are markers.

**Buttons:** skin 0xf762332e. In the main hall each is there twice, raised and pressed in. In the Save Game Room each
frame has three: a yellow arrow in (save), a green arrow out (load), a red cross (delete).

**`.cam`:** u32 size, milliseconds, frames; per frame six floats: camera, then the point it looks at. The first frame is
in the doorway.

**`.glw`:** u32 record size (196), then lights: u32 type (0 all round, 1 spot), float colour x3, position x3, target x3; name at
124. Names mark places: `PICTURE SPOT_SIZE_0_01` to `21` point at the frames, in order.

## Towers: OutsideMeshes/

`b_templeXY`: X = 0 to 2, how tall; Y = 0 to 4, good to evil. They name a skin they leave out: `good`, `neutral` or `evil`
0 to 3 `.16b`, a 16-byte header then 256x256 pixels of 4 bits each of alpha, red, green, blue. What picks 0 to 3 is unknown;
we give each player one.

## Words: Scripts/InfoScript2.txt

UTF-16 in Ultimate. `ADD_TEXT(n, narrator, "HELP_TEXT_NAME", "words")`. `$I` and `$s` are filled in, `$m1` and `$g1` are button
and gesture pictures.

## Doors

The World Room's doors are pairs of separate pieces with skin 0xf79ccf2a, each hung on its outer edge. The files hold no
movement for them, so how they swing is ours. All rooms share one set of coordinates.
