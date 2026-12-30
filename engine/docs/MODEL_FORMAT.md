# Models: AllMeshes.g3d and info.dat

Little-endian. Checked against all 704 models in Ultimate's copy (identical to Creature Isle's).

**Archive:** `LiOnHeAd`, then sections: 32-byte name, u32 size, data. Texture sections are named by hex id.

**Texture:** u32 size, u32 id, u32 type, u32 DDS size, 124-byte DDS header, DXT1 or DXT3 pixels.

**MESHES:** `MKJC`, u32 count, u32 offset of each model.

**Model (L3D0), u32 at:** 4 flags, 8 size, 12 submesh count, 16 offset of the submesh offset list.

**Submesh:** u32 flags, primitive count, offset of primitive offsets, bone count, bones offset.
Flags: 0x20000000 near, 0x40000000 middle, 0x80000000 far, 0x2000 collision hull, 0x1000 window glow (likely),
0x3F0 alternative states (likely; 0x10 looks like a ground shadow).

**Primitive:** u32 type (0 plain, 2 solid, 4 glow, 9 cut-out), u8 alpha cut-off, 3 bytes, u32 texture id, u32 colour,
then u32 vertex count/offset, triangle count/offset, bone group count/offset, blend count/offset.

**Vertex:** float x y z, u v, normal x y z. **Bone group:** u16 vertex count, u16 bone.

**Bone:** i32 parent, first child, next sibling, float 3x3 rotation, float position. Vertices are row vectors:
`v * child * parent`. This puts a villager's feet at 0 and head at 1.6.

## info.dat

Tables of fixed-size records. Field positions are relative to each record's name.

| Table | First name | Record | Model at | Index |
|---|---|---|---|---|
| Buildings | ABODE_A | 444 | +52 | tribe * 16 + kind |
| Trees | Beech Tree | 306 | +236 | type |
| Rocks, fences | Short Celtic Fence | 288 | +268 | type |
| Small objects | Mobile Egyptian Barrel | 264 | +244 | type |
| Animals | Lion | 704 | +488 | type |
| Villagers | Celtic Housewife Female | 920 | +508 | tribe * 7 + job |
| Features | by name | | +268 | |

Other fields read, relative to the record's name: buildings +76 grown people it holds, +80 children, -192 the wood it costs;
trees +84 wood; animals +80 food (float); villagers +496 the body used under the age of 13. An L3D header has a count at +64
and an offset at +68 for a list of points: a house's door and chimney, among others.

Worship sites: `<Tribe> Worship Site` +84 wood it costs, +272 its altar's model. `B_WORSHIP_l3d.zzz` is the wall; its origin is the temple's, and it is turned
by the temple's angle plus a multiple of 1/7 turn. A village centre's model has its totem beside it as a part of its own. People and animals +80: what their life is worth.

Map script angles turn a model's x axis to (cos a, sin a) in world x, z, checked against fence lines.
As with LND_FORMAT.md, this began from general knowledge of the community's documentation.

### Miracles

Two tables near the start. Each record begins with its name; offsets are from there. Meanings are our reading, checked against figures players have published.

| Table | First record | Size | Fields |
|---|---|---|---|
| What they do | `FIRE` | 272 | 48 seconds (float), 64 float, about how much can be cast, 68 prayer power to charge, 76 and 120 metres, 80 harm, 100 1 = good, 2 = bad, 128 / 136 / 140 the cost divided by 4 / 40 / 400 |
| How they look | `STORM` | 388 | 300 model of the icon, 304 its scale |

A name ending in `_PU1` or `_PU2` is a stronger kind; it shares the plain one's looks. Records called `NONE` are empty.
Triangles of type 4 in the shared archive are light: they are left out of ordinary bodies, and kept for the miracles' own (606 to 641).

Map scripts: `CREATE_NEW_TOWN_SPELL(village, "NAME")`, `CREATE_FIRE_FLY("x,z")`, `FIRE_FLY_SPELL_REWARD_PROB(NAME, chance)`.
`Data/blobs.raw` with `blobsa.raw` holds stars, smoke and balls, 8 by 8 pictures of 32 dots; skin 121 of the archive holds flames the same way.

Food and wood, by name in `info.dat`, 244 bytes in: `Hand Food` 408, `Hand Wood` 414, `Magic Food` 613, `Mobile Magic Wood` 320, `Food Pile` 336 (at a worship site), `Storage Pit Food Pile` 310.
Skin 123 holds the swirl of teleports, bubbles and the spiritual shield, the physical shield's web, and rain.

### Influence and belief

Offsets are from the start of each record's name, as above; what they mean is our reading.

| Record | Offset | Meaning |
|---|---|---|
| miracle | +144 | belief each witness gains; the game shows it times 1000 |
| most other things | +208 | the same, for being thrown, given or seen |
| building | -12 | metres added to its village's influence |
| Citadel Heart | +308 | metres of influence round a temple |

## How the hand holds things

In an object record of `info.dat`, the float at +224 is how far up the object the hand grips it, as a share of its height (trees 0.25, people 0.75, food and wood 0.5). The float at +228 is the radius of the grip in metres (0.6 for food and wood). For food and wood, +264 is the amount at which the bundle has its full size (1600), and +284 to +296 are the grab rates and the most one handful can hold (20000). The meaning of these fields was worked out from their values.

A few of Creature Isle's own models (numbers below 100), such as the ballista's bow and the sunflower, are made only of surfaces of type 4, which elsewhere are glows. They are solid.
