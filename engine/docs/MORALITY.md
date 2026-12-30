# Good and evil

Alignment runs from -1, evil, to 1, good: one for the player's god, one for the creature. A game turn is a tenth of a
second. The rules are openblack's (GPL-3.0; see `THIRD-PARTY.txt`); the numbers are read from `Scripts/info.dat` as the
game starts. Code: `world/Morality.java`, `format/ObjectInfo.Morals`.

What is done adds to a change that waits. Each turn what waits is held between -1 and 1, moves the alignment by that share
of the most it may change in a turn, and is gone. A change the way one already leans counts up to half as much; the other
way, up to half as much again.

## Where the numbers are (Creature Isle's and Ultimate's info.dat)

| What | Where |
|---|---|
| What each effect on each sort of thing counts | 7 rows (burn, crush, hit, heal, fly away, two more) of 14 numbers; healing's row is burning's with the signs turned |
| The player's numbers | 3168 bytes before that: most in a turn, a story's scale, a tree, an amount added to every effect, then one for each of ten ways of dying |
| What the spirits say | 3020 bytes before: 22 rows of 34 text numbers. 15 killing, 16 good doing evil, 17 evil doing good, 19 very good, 20 very evil |
| What people react to | 392 bytes after: 41 records of 80 bytes. +8 turns before noticing again, +28 how near, +68 which want, +72 how much |
| Which sort of thing something is | the 4 bytes before its name |
| A creature's desires | 40 bytes before each name: the change for each turn spent on it |
| A creature's most in a turn, and its scale | in its record (+0x338), and in the balance table (+0x58 of 92 bytes) |
| Giving to a store, and taking | the last quarter of the village record |
| Birds about a temple | the temple heart's record |

## What counts

Harm or healing by a miracle, fire, a throw or a creature; deaths in the player's own villages, twice for a child; animals
given at an altar; trees pulled up or planted; what is put into or taken from a store, by how much it changes the want;
people who see miracles; and how stories end. For the creature: each turn spent on kindness, anger, stealing or teaching,
and on eating a person, besides the harm its own deeds and miracles do.

## What shows it

The hand, the temple and its walls, the sky (three sets of three pictures), the haze and the sea (ours, from the sky), the
music, doves or bats over the temple, the spirits' remarks, the creature's body, and bright specks or dark smoke about it.

## Not here, or ours

Villages whose wants go unmet for long (this needs the game's own scale of wants), disciples, and rival gods' alignment.
A good god who grows better hears the lines for "very good"; openblack notes that the original has these two the wrong way
round. The size of the specks and the smoke is ours.
