# Creatures

Checked with the ape, cow and tiger. Little-endian.

## Bodies: Data/CreatureMesh/*.l3d

As in MODEL_FORMAT.md, plus skins inside the file: u32 count at 56, u32 offset list at 60. Each skin is a u32 id and
256x256 16-bit pixels, 4 bits each of alpha, red, green, blue. The thin, fat, weak and strong files list skins they
do not contain. All seven bodies of a species share the same points, so they can be blended.

## Animations: Data/CTR/*.CBN, named by Data/ctrspec28.txt

| Offset | Content |
|---|---|
| 0 | `LiOnHeAdCreature` |
| 44 | u32 section count (likely), u32 spec version at 48, u32 at 52 |
| 56 | Seven 32-byte body names: base, evil, good, thin, fat, weak, strong |
| 280 | u32 offset of each clip, counted from 44; 0 = this species has none |

The spec lists clips in the same order, under group headings: `move`, `face`, `static`, `individual` and so on.
The two headings ending in `-spare` also take up one slot each. Miss that and every later name is off by one or two;
with it, all 525 loop flags agree with the spec's type letters.
Each has a type letter (C, N, W, L or D; C and W mostly loop).

**Clip:** u32 length in ms, u32 loops, float speed, distance, x, y, z, u32 frames, bones, turning bones, moving
bones; then the bone numbers of each; then per frame three floats per turning bone and three per moving bone.
Bones not listed keep their pose from the first clip, standing.

**Turning:** radians about x, y, z of the upright body, not of the bone, applied in the order z, x, y to the rest pose.
Relative to the parent: `rest * turn * inverse(parent rest)`. Found by trying each convention: this one keeps feet
within about 0.1 units of the ground across 116 poses per species.

## After the movements

In order: a second list of movements for each of the evil, good, thin and fat bodies the species has, mostly partial; tufts of hair (76 bytes a
hair, rooted on a triangle, with a look for each nature); sounds for each movement; then hands, feet, eyes and lids, each a place on a triangle.
A movement with no evil version is the plain one turned by the difference between the two stands: `turn * inverse(stand) * evil stand`.
Some rest bones are mirrored, so three axes squared up by a cross product come out wrong. Layout and rules are openblack's findings.

## The hand: Data/CTR/hh.HBN, named by Data/hndspec5.txt

The same layout as a creature file, starting `LiOnHeAdHand`, with 26 gestures. The bodies are l3d files with skins
inside. The stored hand is a left hand; we mirror it for a right one. Its material is type 4, blended by the skin's
alpha, which fades the wrist out.

## Desires: info.dat

40 records of 432 bytes. The numbers of a record stand before its name, so counted from a name (`DesireToImpress` is the first) the strength is
at -52, the level that triggers action at -36, and up to eight indexes of causes (`HungerFromLowEnergy`) at -112. Causes are 148-byte records from
`ImpressFromWatchingPlayer`; actions are 337 records of 256 bytes. Which field is which is our reading of the values.
