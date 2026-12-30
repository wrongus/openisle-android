# Fonts: .met and .fnt

The game's lettering (`f1`, `f3`, `j0` in `Data`). Little-endian. The menus use `j0`.

**.met:** how tall every letter is (int), the font's name (128 UTF-16 letters), how many letters follow (int), then 28 bytes each:

| At | Type | Meaning |
|---|---|---|
| 0 | short | the letter, in Unicode |
| 2 | short | width of its picture |
| 4 | short | unknown |
| 8, 12, 16 | float | space before, the letter itself, space after |
| 20, 24 | int | where its shape is in the .fnt, and how many bytes |

**.fnt:** each shape is one bit a dot, row by row, as lengths of clear and inked runs in turn, clear first. A length of 255
means the real one follows in two bytes. The runs of every letter in all three fonts add up exactly to width times height.
