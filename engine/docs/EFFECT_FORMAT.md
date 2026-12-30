# Effects: Data/Spells/ZSpellFiles/SF_*_txt.zzz

A 32-bit length, then text squeezed with zlib. The text has a list of properties, then blocks:

    BEGINPROPERTIES / PROPERTY name TYPE value... / ENDPROPERTIES
    BEGINCLASS kind name  ...the same...  ENDCLASS

Types: BOOL, INTEGER, FLOAT, STRING, ENUM, PERSIS_PNTR (the name of another block, or NULL_STRING), ARRAY SIZE n values,
SOUND_ACTION name and four switches. `Hierarchies` and `InitiallyCreated` hold 25 numbers, one for each group of rules.

A rule belongs to a `Group`, may have a `Condition`, and may give the particles it makes groups of their own (`NextGroups`). A
*Creator* says what a particle looks like: a cell of a 256 by 256 sheet, a body from AllMeshes, a soft cloud, or light on the ground.
A *FloatProvider* is a number worked out each step from the size or strength of the effect.

The format and the rules follow openblack's `components/psys` and `src/Particles`. Rules that aren't handled are passed over;
`Effects.java` lists those that are.
