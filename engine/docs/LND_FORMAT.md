# .lnd landscape files

Little-endian. Checked against the 13 islands of the base game and Creature Isle.

| Offset | Content |
|---|---|
| 0x000 | u32 block count, including an empty block 0 |
| 0x004 | 1024 bytes: block number at grid `x * 32 + z`, 0 = open sea |
| 0x404 | u32 each: materials, countries, block size (2520), material size (131074), country size (3076), distant textures |
| 0x41C | Distant textures, then blocks 1..n, countries, materials, noise, bump, unidentified trailing bytes |

**Distant texture:** 16 bytes, u32 size (counting itself), 124-byte DDS header, 256x256 DXT3. Holds 16
tiles of 64x64, one per block in file order; tile `s` is at row `s / 4`, column `s % 4`, with x running down.

**Block:** 17x17 vertices of 8 bytes, stored `[x][z]`, then at 2312: u32 number, float world x, float
world z, u32 grid x, u32 grid z, other fields not identified. Neighbouring blocks repeat their shared edge.

**Vertex:** bytes 0-2 zero, 3 baked light, 4 altitude, 5 copy of the light, 6 flags, 7 unknown.
Flags: low 4 bits country, 0x10 water, 0x20 coast, 0x80 cell cut from (x+1,z) to (x,z+1).

**Country:** u32, then for each altitude 0-255: u32 material A, u32 material B, u32 weight of A (0-255).
LandT.lnd has a few uninitialised weights (0xCDCDCDCD).

**Material:** u16 type, 256x256 X1R5G5B5. Noise and bump are 256x256 bytes.

## How this was established

Structure, ordering, flags and blending were tested against the files: block edges match exactly, cell cuts
follow the flatter diagonal, and blended ground was compared with the distant textures. Field meanings
started from general knowledge of the format, which the community has documented publicly, so this was not a
strict clean-room process. Not derived from the files: the height scale (0.67 units per step), the noise
strength (0.5), and how the bump map is used: divided by its average and multiplied over the ground, 8 times across a block, and 40 times when very close. Whether the map is mirrored should be checked
against the real game.
