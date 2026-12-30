# Sounds: Audio/**/*.sad

Little-endian. Checked on 32 files: all 7,009 samples decode, and 96 compared with another decoder never differ by more
than 2 in 32,768.

**File:** `LiOnHeAd`, then sections: 32-byte name, u32 size, data.

- `LHFileSegmentBankInfo`: a title.
- `LHAudioWaveData`: every sample end to end. Most are whole RIFF files: plain 16-bit, Microsoft ADPCM, or MPEG Layer II
  (format 0x50). Music has no headers: its pieces are one MPEG stream cut into 17,535-byte lengths.
- `LHAudioBankSampleTable`: u16 count, u16, then 640 bytes each: 256-byte original file name; u32 at 260 number, 268 size,
  272 offset. Likely: 580 flags, 584 is -1 if it loops, 604 how much quieter, 612 how much the pitch varies; float 616 and
  620 the distances it starts to fade and is gone.
- `LHAudioAnimArrayTable`: u32 count, u32 6, then 24 bytes each: size, alignment, object, surface, action, and a place in the
  next table. 0x0FFF0000 is "any". Numbers are those in `SoundObject.h` and `SoundAction.h`. For people, size is man,
  woman, child; for creatures large, medium, small.
- `LHAudioWaveNumTable`: at each place, a count and that many sample numbers to choose from, counted from 1.

**Speech** is in `Dialogue`, named after the text (`HELP_TEXT_LOST_BROTHER_05`).

**SmallSounds.SAS**, text: an animation's name and object number, then lines of milliseconds, action, a number, and 1 if more
follow.
