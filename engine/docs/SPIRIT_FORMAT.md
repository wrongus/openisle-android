# The spirits: Data/HelpSprite/*.hd

`LiOnHeAdhelpdude`; u32 size at 40, bones at 44. From 56, 81 names of 128 bytes; the first is the body, the rest are
movements, and both spirits keep the same movement in the same place. Some places are empty.

At 10424: u32 1, u32 size, the body (an l3d file with its skins, as in CREATURE_FORMAT.md). Then u32 80, and for each place
with a name: u32 size (itself included) and a clip laid out as in CREATURE_FORMAT.md. What follows the last clip is not read.

The first clip is standing and lists every bone. The others list only the bones they move, so they can be laid over each
other. We use: 2 hover, 6 and 7 blink, 8 to 10 mouth shapes, 12 smile, 19 and 20 look about, 28 to 31 point (each arm out,
then up and down), and a few gestures.
