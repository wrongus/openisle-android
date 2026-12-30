# Films: .bik

The game's films are Bink, version `BIKi`. The program has its own decoder, `film/Film`, for pictures only: these films have no
sound of their own, and the music is started by the script.

The way Bink packs pictures was worked out by the FFmpeg project. The decoder follows the format as FFmpeg documents it in code,
and the constant tables it needs (`film/bink.tables`: quantisers, patterns, code lengths and scan order) are FFmpeg's, from
libavcodec, under the LGPL 2.1 or later, which allows use in a GPL-3.0 program. See https://ffmpeg.org.

Every picture of the four films with the game was compared with FFmpeg's own output and is the same, byte for byte, before
colour conversion. Colours are then converted from the limited range by the BT.601 rule.

`Data/INTRO.bik`: 640 by 360, 24 a second, 1,601 pictures.
