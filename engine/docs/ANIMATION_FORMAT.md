# Animations: AllAnims.anm

Little-endian. All 471 clips in Ultimate's copy read correctly.

**Archive:** `LiOnHeAd`, then sections: 32-byte name, u32 size, data. Sections `Julien0` onwards hold frames;
`Body` holds the clip list.

**Body:** `MKJC`, u32 count, then per clip u32 header offset, u32 size. Each header is 84 bytes: 32-byte name
(`M_P_Walk_Man`), u32 length in ms, float speed per ms, float distance per pass, float x y z travel (likely),
u32 frame count at 56.

**Frames:** offsets count from the 84-byte header, which is not in the section, so subtract 84. A list of u32
offsets, one per frame, each leading through two more offsets to u32 bone count, u32 offset of the bones.
Each bone is a float 3x3 rotation and a position relative to its parent, as in MODEL_FORMAT.md.

Clips suit a body only if the bone counts match: people have 22, cows 13, sheep 15. Bodies face -z.
