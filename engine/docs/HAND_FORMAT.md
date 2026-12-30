# Recorded lessons: Data/HandDemo/*.hnd

Someone's mouse and view, moment by moment. Little-endian records of 124 bytes, with no header.

| At | What |
|---|---|
| 0 | i32: 1 the move button went down, 2 it came up, 3 the action button went down, 4 it came up, 0 nothing |
| 4 to 48 | what was under the hand; not used |
| 52, 56 | float: the mouse, from 0 to 1 across and down |
| 60 to 83 | float x y z of where the view stands, then of what it looks at |
| 84 | flags: which sort of turn or tilt is on; not used |
| 92 | i32: 1 where the spoken lesson moves on to its next line |
| 96 | u32 milliseconds |
| 100 to 123 | what was picked up and how much; not used |

Scripts start one by number (request 259: 48 drag, 0 rotate, 7 pitch, 53 zoom, 13 givewood), ask whether it has reached the next
such mark (329), and whether it has finished (260). We hold it at a mark until the script has asked.
