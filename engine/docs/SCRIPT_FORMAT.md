# Quest scripts: Challenge.chl

Little-endian. Worked out from the file itself and from how its scripts use each operation; names below are ours.

**File:** `LHVM`, u32 version (8); u32 count and that many zero-ended names of shared variables; u32 count of
instructions, 20 bytes each; then a list of scripts that start by themselves, the scripts, and a block of text.
Ultimate's file has 989 scripts and 311,802 instructions, and all are read.

**Instruction:** i32 operation, mode, value type, value, source line.

**Script:** name, source file name, type, first own variable, own variable names, first instruction, parameter count,
number. Variables count from 1: shared ones first, then the script's own.

| Operation | Meaning |
|---|---|
| 0 | end |
| 1, 20 | jump if false, jump. A jump back ends the script's turn |
| 2, 3 | push a value or variable; pop |
| 4 to 10 | add, ask the world (value = which request), subtract, negate, multiply, divide, remainder |
| 11 to 19 | not, and, or, =, not =, >=, <=, >, < |
| 21 | true once that many seconds have passed |
| 22, 25 to 28 | start and stop watching a condition, and what to do when it comes true |
| 23 | change a value's type |
| 24 | run a script and wait, or (mode 2) run it alongside |
| 29, 30 | swap or tuck a copy further down; copy from further down |
| 32, 33 | read and store through a variable's number |

Values are one 4-byte cell; places take three. We run ten turns a second.

**Requests:** `script/Stage` lists each one made so far beside its number. Animation numbers for people are positions in
`AllAnims.anm`; for creatures, positions in the species' own list. Text numbers are those in `InfoScript1.txt`, and
`InfoScript2.txt` gives the words and who says them. Request 72 gives a creature one of its actions: the number is the place in `info.dat`'s table of them,
256 bytes each with the name first (`Undefined` is 0, `EatAlive` 11, `Fight` 21). Request 181 gives it one desire, counted from 0 in the table that starts with `DesireToImpress`.

# Viewpoints: camera.edt

`LiOnHeAd`, a 32-byte section name, u32 size, the editor's own notes, then 68-byte records: 32-byte name (`Cam163`), u32,
float x y z to stand at, float x y z to look at, two more floats. Scripts use the number.
Ultimate has 597.

**Tracks** follow: 32-byte name (`Track21`), u32 size of what follows, then at +44 u32 number of points, at +56 u32 milliseconds
from end to end, at +76 the points as float x y z, and after them points in between that we don't use. The next one starts at 36 + size.
Ultimate has 56: paths for sharks, for the hand in the opening, and for people.

## Lists, and what variables begin as

Operation 34 takes a variable's number off the stack and puts its value there: lists are runs of shared variables, so `Pin[n]` is the variable
`n` places after `Pin`. Only Creature Isle's scripts use it so.

After the scripts come a count of bytes and the words of the text, then 4100 bytes of nothing, then a count and, for each shared variable, a kind
(u32), its first value (f32) and its name, starting with one called `Null variable` that is never used. Five rounds of bowling, for one, are only
written there.

The text a script passes about is an offset into the file's own block of strings. Request 148 stops scripts by name, given as a list with commas between.

Creature Isle's scripts have nine more operations, 36 to 44: tangent, sine, cosine, arctangent, arcsine, arccosine, arctangent of two, square root and size without sign. Angles are in degrees, and so, oddly, are the results of the first three.
