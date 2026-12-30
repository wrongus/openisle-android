# OpenIsle

An independent, open-source engine that reads the landscapes and maps of *Black & White* (2001) from your own
installed copy, including Creature Isle and the Ultimate mod when they are installed. It contains no game files and is not affiliated with or endorsed by the game's owners.
"OpenIsle" is a placeholder name.

## Run

Double-click **OpenIsle.exe** (Windows, 64-bit). It needs Java, version 8 or later, and finds the one on your computer; a copy
of Java in a folder called `runtime` beside it is used first. Windows may warn about a program it hasn't seen before: it
isn't signed. On other systems, `java -jar OpenIsle.exe` starts the same file. It looks for
the game in the usual places and asks if it can't find it. The game folder is only ever read.
If something goes wrong, what happened is written to `.openisle/errors.txt` in your user folder.

| Command | What it does |
|---|---|
| `java -jar OpenIsle.exe "C:\path\to\Black & White"` | Use a specific folder |
| `java -jar OpenIsle.exe --check` | Load every map and report problems |
| `java -jar OpenIsle.exe --shot "C:\path\to\Black & White" UltimateLand1 out.png` | Save a picture without opening a window |

## Build

Needs a JDK, version 17 to 24: `gradlew jar`. The result goes in `build/libs`. For the Windows program, `launcher/build.sh` puts a small starter, written in
Go, in front of that file (it needs Go, llvm-rc and llvm-cvtres).

## Layout

- `audio`: sound files, mixing, and what the world sounds like
- `creature`: desires, decisions and actions
- `film`: plays the game's films
- `format`: file readers, no other dependencies
- `guide`: the good and evil spirits
- `hand`: picking up, throwing, stroking and slapping
- `start`: the splash, the start menu and what it sets
- `script`: runs the game's quest scripts, and what they ask of the world
- `temple`: the rooms inside, their scrolls and buttons, and the map in the pool
- `world`: terrain geometry, height queries, picking and ground blending
- `render`: the `Renderer` interface, drawing through jMonkeyEngine, and drawing with the processor instead
- `app`: window, input and finding the game folder

## Ultimate is the master version

When the Ultimate mod is installed, OpenIsle follows it: its maps come first and replace the ones they are
based on. Data files are looked up in `Ultimate`, then `CreatureIsle`, then the main game folder, because
Ultimate relies on the rest of the package. Maps only the original has are under "More from the original game".
Without Ultimate, the original game and Creature Isle are listed in full.

**Reference behaviour:** `BWUltimate.exe` is the definitive version of the game. Match what it does by playing
it and by its patch notes. Do not copy or adapt code from it.

Objects use the game's own models. Things with no known model yet (pots, a few map features) are simple
shapes, and see-through buildings are planned ones. Point at something to see its name.

## Starting up

With Ultimate installed the game opens as Ultimate does: the maker's picture, a loading screen, the splash, and then the
start menu, where Story Type chooses between the original story and Creature Isle. If you have a saved game you meet the
Main Menu first; a new game is under Options, then Players. Press **+** during a game for the menu again.

- **Splash:** drag the cursor through the lights. Space, Enter or Escape goes on.
- **Works now:** Story Type, Difficulty (picks the Hard Mode map; the first land has none), Game Start, Tribe, Tribes
  randomiser, Colour (your symbol and the temple's light), Temple, Unlimited Draw Distance (no haze), Reset All.
- **Kept, but does nothing yet:** Spells randomiser, Creature Isle Ring, Eternal Special Villagers, Creature Building.
- Skirmish and online games are shown in grey: they aren't made.

**From the game:** the scene behind the menu, run from its own script (camera, lens, hour, music, the creature's moves);
the pictures, sky, symbol and lettering; and where every control sits. **Watched and matched:** the look of the panel, the loading
screen and the splash. **Ours:** how the lights move, the flicker round the symbol, and the hour's effect on the light.

To go straight to the first map, for testing: `java -Dopenisle.skip=1 -jar OpenIsle.exe`

## The menu on Escape

Laid out from pictures of Ultimate's, page by page, with its words read from the game (`start/MainMenu.java`).

- **Options:** how loud, how fine the picture is, AutoSave (every five minutes and on quitting, in a slot of its own), Push Scrolling.
- **Players:** each has their own saved games, creature, settings and symbol, in `.openisle/players`. The first keeps theirs where they always were.
  Edit Tattoo (`start/Tattoos.java`) puts symbols on the creature's skin; drag one off again to remove it.
- **Advanced:** help, text, tips and which hand.
- **Controls:** double-click an action, then press a key, a mouse button or the wheel. If something else had it, the two change places. The usual
  keys are Ultimate's (`start/Keys.java`).
- **Statistics:** `world/Tally.java` counts what has happened, and keeps it with a saved game.

Skirmish and online games are shown but can't be chosen yet. Talk and villagers' names have keys that do nothing yet. Our own
readings, not taken from the game: what "Influence" is a share of, how long a creature's year is, that Time Played is in minutes, and that a click on a symbol moves on to the next.

## The opening story

A new game with Game Start on its first setting opens as the original does: the family on the beach, the boy in the sea,
the prayer, the film, the great hand, your two spirits, the walk to the village, its welcome, the temple going up, the
lessons in moving, turning, zooming and giving, and the way into the temple. Then come the creatures. Space skips a
line. Escape skips the film, or goes straight on to the next time you have something to do.

- The temple stands finished once its builders are done. A tree set down beside them speeds them up.
- Signposts can be clicked and read.
- **Not made yet:** signposts aren't kept in the Library.

**From the game:** the two scripts that tell it, and with them every line, shot, movement and pause; the film; the music; the finer
bodies for close shots; the hand, its movements and its path from the sky; the sharks' paths; and the recordings of someone's
hand that show how to play. **Ours:** where exactly the hand meets the boy, how fast the temple rises and how it looks half
built, how the dancers and builders spread out, and lifting the camera a little on the beach, which was lower when the scenes were made.

For testing: `java -Dopenisle.skip=1 -Dopenisle.story=1 -jar OpenIsle.exe` starts with the beach.

## The gate stones

After the opening, click the gold scroll by the great gates. Their keeper wants three carved stones, and the stones sparkle
where they lie: one is out on the land, one belongs to the family of the Lost Brother, and one has to be carved by the sculptor
from a rock you bring him. Set each down by the stone plinth and it climbs onto the stack. With all three the gates
open and the creatures are waiting. A saved game remembers how far you have come.

**From the game:** the quest's own scripts, with their words, shots and order; the stones, the plinth, and the movements of gates and plinth.
**Ours:** how near a stone must be, how it flies to the plinth, and the look of the sparkle.

## The village store

Hold the right button on the heap of food or wood in a village store; the longer you hold, the more you take. It stays in the hand.
Click again and it all runs out where you point; hold, and it pours for as long as you hold; flick, and the load is thrown and bursts where it lands.
In the hand it is a bundle: a sheaf of wheat, or crossed logs. The hand is a fist round it, in the game's own grip, and closes where the game's object table says: half way up, on a grip 0.6 m thick. A tree is held a quarter of the way up. On the ground, grain runs into one smooth pile that swells as it falls, and wood becomes a pile of logs. Piles that touch become one. Pour into a store to give it,
onto a building site to help, or inside a worship site to feed its people. You can pick a pile up again, and villagers carry them in. Trees dropped on a store become wood, and animals become food. The stack in the store grows and shrinks with what is there.

## Worship

Hold the right button on the totem in the middle of a village centre and move the mouse up or down. The higher it is, the more of the
grown people walk to the worship site by your temple and dance there. Tap the totem to send them home and call fresh ones.

- **The site:** each tribe has its own place by its god's temple. Your villagers build it once the temple stands; it takes 700 wood.
- **The dance:** in through the gap in the wall, then round the altar, facing it, arms raised, and on their knees. Each dancer gives prayer energy, and more if
  there are trees or rocks to look at. The light over the altar grows with what is stored; the more worshippers, the more it can hold.
- **Needs:** worshippers grow hungry and tired; two flags to the left of the way in show how much. The food lies inside the left wall.
- **The lazy:** if you keep filling their store for them, some slip in at the side door and hide. The red beads count them.
  Villagers carry food over from the store, and you can drop food there yourself. The tired rest at the altar, and change places with the rested.
- **Too much of it:** with the totem at the top nobody is left to bring food, and they starve. The spirits warn you.
- **The altar:** a person, animal or tree dropped on it is sacrificed, and its life is stored as prayer power. Animals dropped on the food become food.
- Drop a villager at the site to save them the walk; the totem goes up to make room for them. Other gods' villages worship too.

What the altar holds is spent on miracles.

**From the game:** where the sites stand (seven places round a temple, as on the maps that have them), the wall, altars, statues, flags and beads, what a site
costs, what a life is worth, every dance and prayer movement, resting at the altar, and the words.
**From the Black & White wiki and its pictures of the original:** what each part of a site is for, the way in, and where the altar stands: 30 m from the middle of the
temple with the statue behind it, measured from a picture. The maps' own figure for a site, 43.4 m, is not where the altar is drawn.
**Ours:** the order of the dance, as the files with its steps (`scripts\Dance\...`) are only named in `info.dat` and not in the game's folders;
how fast they tire, how much energy each gives and can keep, how laziness grows, and that a third of other gods' people worship.

## Miracles

A village's miracles float over six stone hands at its centre, and over larger ones on the wall of its worship site. Right-click one to charge it from the altar's
prayer power; when it is ready it appears in your hand. Right-click the icon again to change your mind.

**With gestures:** draw a clockwise spiral on the land with the hand, no button held. The icons of your miracles appear in the bottom right corner, each over its shape:
draw one, let the hand rest, and that miracle charges. Then cast it with the right button. A spiral the other way brings up the creature's. An R repeats the last one, as does the R key.
A spiral drawn while a miracle is in your hand makes it the stronger kind, if one of your villages has it. Shaking the hand from side to side puts a miracle back.

| Miracle | Shape | How to cast it |
|---|---|---|
| Food, wood, water | S, 3, W | Hold right and it pours. Water grows crops and trees and puts out fires |
| Fireball | Up and down, quickly | Flick and let go. Stronger ones throw 3 and 8 |
| Lightning | U | Hold right over the target |
| Heal | Heart | Click |
| Mega-blast | Five-pointed star | Click, and stand back |
| Forest | J, then an arch | Click. Palms by the sea, pines high up |
| Storm | U upside down | Hold right and draw a circle. Stronger ones bring lightning and a tornado |
| Spiritual and physical shield | [ and ] | Hold right and draw a circle. The first stops miracles, the second stops things that are thrown |
| Teleport | A house | Click twice, for the two ends. Villagers use it when it saves them a walk |
| Doves, wolves | Square spiral, none known | Click |
| Eleven for the creature | None known | Click on your creature |

- **Those that last** (storms, shields, forests, teleports) go on for as long as the altar can feed them. Pick up the icon in the middle to end one.
- **Fire** spreads, blackens trees, ruins houses and kills people. Villagers run to put it out.
- **One-shot miracles** are glowing bubbles. Tap one to break it into your hand; hold to pick it up. Give it to your creature and it casts it; drop it on the altar for its power.
- **Fireflies** gather by rocks at night, and at dawn some have become bubbles. A new game starts with up to three.
- The first land's village has no miracles of its own, just as on Ultimate's map, so there you depend on bubbles.
- For testing only: `java -Dopenisle.test=1 -jar OpenIsle.exe` adds a menu that puts any of them in the hand.

**From the game** (`info.dat`, the models, the maps and the text): which miracles there are and which village has which; what each costs to charge; how far, how hard and how long they work;
the icons, stone hands, burnt trees, web and rainbow shields, the swirl of a teleport, the lights of healing and blast, the pictures of flames, smoke and stars, and the bubble's skin; what fireflies are likely to leave; how each is cast; the names and advice.
**From the Black & White wiki and players' guides, where the files don't say:** the shapes (`info.dat` only names some), that a spiral makes a held miracle stronger, that the symbols for fire, water and teleport are a flame, a cloud and a swirl, how many fireballs, how much food and wood, how many trees, tapping bubbles and shaking the hand.
**Ours:** charging takes five seconds; what lasting ones need each second (a four-hundredth of their cost, a number in the table whose meaning we guessed); how fast things burn, grow and heal; the
size of the blast; how shapes are recognised; the domes' roundness; which of the game's sounds goes with what, as its own bank of miracle sounds isn't in the folders; and what rivals do, which is nothing yet.

On the second to fifth lands the player's people come through a vortex in the original. That story isn't made, so the village's centre, store and first seven homes stand
where the map plans them, with its first families.

## jMonkeyEngine

jMonkeyEngine 3.9 runs the game's window: its loop, mouse, keyboard, drawing and sound. It is carried inside
`OpenIsle.exe`; see `THIRD-PARTY.txt`.

- `app/Window.java` is the window. It tells the game (`Viewer`) of the mouse and keys, and gives it a turn for each picture.
- `render/JmeRenderer.java` draws the world on the graphics card, straight to the window. Its programs are under `resources`.
- `render/JmeBrush.java` puts menus, words, films and everything else over it, also on the card.
- `audio/JmeSpeakers.java` sends the sound to the speakers through its OpenAL.

| Key | What it does |
|---|---|
| Alt+Enter or F11 | the whole screen, or a window again; remembered for next time |
| F10 | the engine's own switches, which are no part of the game: other maps, sound, resolution and so on |

| F12 | our own figures for finding faults: speed, graphics card, position, and panels on the creature and the village |

Nothing is written over the play unless it is asked for (F1 lists the controls), as the game shows only its leashes and the shapes of miracles.
F12 names the graphics card in the top left corner, and `graphics.txt` in `.openisle` in your user folder says what happened. If the card can't be
used, an ordinary window opens instead and the processor does the drawing (`SoftwareRenderer`), aiming at the same picture.
`java -Dopenisle.software=1 -jar OpenIsle.exe` asks for that.

## Influence and belief

Each god's power reaches only so far. The glowing curtain in the god's colour is its edge. Inside it you can lift,
throw, tap and cast miracles. Outside it the hand has a little power left, which goes faster the further out it is and
comes back inside, sooner with more worshippers. When it has gone the hand fades and has a cross over it, and
the spirits say why nothing happens. Creatures are never bound by it.

The temple, each village centre you own and every building in use add to it. A village that is yours has a
statue of your creature for its totem.

A village comes over once it believes in you more than in its own god, or in nobody. Its people are impressed by
miracles, things thrown over their heads, food and wood when they are short of them, and your creature. Numbers rise
over them, and the hand held over their centre for two seconds shows how much is still needed. They tire of seeing the
same thing, and a shield stops them seeing anything. Its miracles then become yours: its people walk to your temple and
build a worship site there, which can take a while from far away.

From the game's files: what each village believes at first, the caps, how far each land lets power reach, what every
miracle, object and creature is worth to each who sees it, what each building adds, where quests lend or take
away power, all the words and sounds, and the statues. Our reading of those files: the 250 in "Citadel Heart" as a
temple's reach in metres, the last number but two in each building's record as what it adds, and land balance 0 as
impressiveness. Ours: how near people must be to see, how fast they tire, how fast the hand's power goes, how the
curtain looks, and rivals' colours. Rival gods don't act yet, so they win nobody over.

## Close-up detail

The ground has the game's relief map laid over it, which older versions left out, and the skins of buildings, trees and people are smoothed when you are near.
On screens where Windows draws everything larger, the picture now uses all of the screen's dots, and fewer if the computer can't keep up.
How often the relief map repeats, and how strong it is, was chosen by eye.

## Village life

Point at a store or village centre for what the village has: food, wood, people, homes, and what it wants most. The flags at the centre
say the same: the higher the flag, the greater the want.

- **Food:** villagers sow and reap fields and fish where there is water near. They eat at home or at the store. The hungry weaken, and then die.
- **Wood:** they fell trees, carry the wood in, and the trees grow again.
- **Homes:** when a village is crowded and has the wood, it builds on the plots the map planned for it.
- **People:** children are born where there is room and food, grow up and take up work, and the old die.
- **Day and night:** they go home to sleep. The hour moves on by itself, except while a story is being told.

A village the map gives no store, as on the fourth land, has nowhere to work for, and nobody starves there. Saved games keep all of this.

**From the game** (`info.dat`, the models and the map scripts): what each village starts with, how much each kind of tree and animal is worth, what each house
costs and how many it holds, the planned plots, the heaps, flags, tools, and the movements of each kind of work.
**Ours, to be tuned against Ultimate:** how fast people hunger, work, are born and age; how many go to each job; and how long a day is.
Villages here have farmers, fishers, foresters and builders. Shepherds, traders and disciples you choose yourself aren't made.

## Movement

People, animals and birds use the game's own clips at the game's own walking speeds. What they decide to do
is our own, in `world/Life` and, for villagers, `world/Resident` and `world/Villages`, not Ultimate's. A clip only plays on a body with the same number of bones. Press P to pause.

## Creatures

You have one creature. The first time you play, the ape, cow and tiger wait in the glade: click one, then click it
again to be sure. Creature > Change it for swaps its body later; its mind, needs and lessons stay. It starts near your
temple site on every map that has a script. Press 1 to watch it; the F12 panel shows its desires, where each starts to act (white line), and what it is doing. The Creature menu changes
alignment, build, strength, size and the speed of time.

**From the game:** bodies, skins, animations, action names, and each desire's strength and trigger (our reading
of two fields in info.dat).
**Ours, to be tuned against Ultimate:** how fast needs grow, what each species eats, how targets are chosen, sizes,
and drinking from streams.

## Quests

On the first land these can all be played, each from its scroll:

| Quest | Where it starts | What to do |
|---|---|---|
| The Lost Brother | the house by the road | find him and bring him home |
| The Singing Stones | the hippy's hut | bring five missing stones to the circle, in the order that makes a scale; click a stone to hear it |
| Throwing Stones | above the beach | knock the rock off its pillar with the pile of stones |
| The Lost Flock | the shepherd's house | bring his ten sheep back; five will do for a reward |
| The Hermit | his hut on the hill | impress him with a big creature, or flatten his hut |
| The Pied Piper | the creche | leash your creature to the piper, then have it put him down at his cave |
| The Explorers | the ark on the beach | bring wood, then grain, then two animals; they sing |
| The Saviour | above the bay | five men are drowning where your hand can't reach: click one with the leash, then the shore |
| The guardian | the pass in the south, after the fighting lesson | beat him, or feed him twice from a distance; then open the chest |
| The vortex | below the temple, after the storm | throw in food, wood and people, then click the scroll to go to the second land |
| Magic mushrooms | the hut on the point | drop the one that shakes most in the cauldron |

The first three wait from the start. The Explorers begin once you have a creature, and the rest each follow one of its lessons, as on the original land. Everything said, where the camera goes and every ending come from the game's
own compiled script, `Ultimate/Scripts/CreatureIsles/Challenge.chl`, read from your folder while playing. Click or press Space to skip a line.
Most end with a Miracle Dispenser, which makes a new miracle every ten minutes and is saved with the game. An unfinished quest starts again from its scroll after loading.

**From the game:** the quests, words, people, animations, scenes, rewards and which miracle each dispenser gives.
**Ours:** what each numbered request does, worked out from how the scripts use it; when the sailors' words come in their song; how the ark sails; how many mushrooms and how
they shake, and your power round the cauldron; how strays join the shepherd; that a creature of 12 m counts as full grown; and how a rock is knocked off.
**Not yet:** the sheep that the shepherd offers as a new body for your creature.

## The creature's lessons

On the first land they follow one another once you have chosen a creature. Sable the trainer waits by the scroll at its pen; the guide's scrolls are where he stands.

| Lesson | What to do |
|---|---|
| Home | stroke it until it feels better |
| Food | hold an animal, a villager, a tree or a handful of grain over it and press the Action Button |
| Reward and punishment | it throws Sable: slap it, or stroke it |
| The leash | take the rope, lead it to the tree, then click the cow |
| Tying it up | double-click the tree |
| The guide | follow the scroll into the next valley, then bring your creature close |
| Impressing a village | tap the food miracle, then hold it over the Aztec store; win the village; wake the guide |
| The Guide's secret | wake him, follow him up the mountain, and keep your creature near |
| Fighting | click him to strike there, your own creature to block, the ground to step aside; holding the button makes a harder blow |

The guide is a ram, a lion or a bear, whichever the game's script picks for your creature. Lessons learnt are saved with the game; one left half way starts again.

**From the game:** the order, words, scenes, places and reactions; the names and numbers of a creature's actions and desires (`info.dat`); the guide's body and every movement in the fight.
**From openblack:** how much a blow hurts; and the vortex: how it opens and closes, levels the ground, and carries things in and throws them out. Its pictures and movements are the game's own, from `Data/Textures` and `Data/Spells`.

**Ours:** how strength comes back, how the two choose their moves, and the ring of lights; the original's arena isn't made. No miracles in a fight yet. How the storm looks and how often it does harm. On the second land the creature and whatever was sent ahead arrive where its script says; the rest of that land's story isn't made.

## The game's own effects

Miracles, storms, fireballs, the vortex and grain running through the hand are played from the game's effect files,
`Data/Spells/ZSpellFiles` (see `docs/EFFECT_FORMAT.md`). What each rule in them does is ported from openblack. Without those files, or without jMonkeyEngine,
the older, home-made effects are used. Lightning's branches, burning houses, the teleport's pool and rain are still home-made, and
forests, flocks of birds and creature miracles don't use their files yet. How big clouds are, and how far light spreads on the ground,
are our guesses.

## Creature Isle

Choose Creature Isle in the start menu. The whole opening scene plays from the game's script: the ark, the shipwreck, the campfire, your
creature coming through the vortex, and the spirits. Then the first village is yours. 

**The Brotherhood.** Then bring your creature to the Dojo, near 1258, 1025, where a gold scroll hangs, and click it. Rufus the lion tells how
he lost his god and how Mercurio, Eve and the others came together. It is the game's own script: every shot, title card, creature,
battle and storm, about six minutes; Space skips what is being said. It plays once, and a saved game remembers. The band they wear is the game's; Appearance in the
start menu puts one on your own creature.

**The first Trial: bowling.** Once the Brotherhood has spoken, a scroll hangs over a lane on the west side of the isle, near 614, 1292. Click it to
play ten-pin bowling, five rounds, against Madino the cow. In the Trial your creature bowls: pick up the marker (Action Button), throw it down
the lane, and your creature bowls at where it lands, harder the further it went. Beat the cow and it is won; after that you may click the scroll
and bowl by hand, for fun. The scroll near the pins gives up. **From the game:** the rules, scoring, cow, words, boards, pins, and the weights,
springs and friction of everything that rolls (`PhysicsConstants.txt`, `info.dat`). How such things push on each other is openblack's.
**Ours:** nothing hurts the cow, and the ball leaves a creature's hand straight for its target. **Not yet:** Tyke's part in it.

**The Dojo.** Whoever you beat is welcomed there by Rufus, and their plinth comes up out of the ground. Click a raised plinth and that creature
comes out of the cave with two scrolls: one swaps your creature for its kind, the other starts a fight. Click the scroll twice to be sure. The
silver scroll by the cave has Rufus say which Trials are open. **From the game:** the ceremony, the cave, the words, the swap and the fight's
rules. How the plinths rise is openblack's. **Not yet:** the tattoo for beating all eighteen.

**Herding the sheep.** The scroll near 1158, 2143. Ten sheep on the plain run from your creature: lead it round behind them, on a leash, and
drive them into the pen. The wolf steals strays and carries them into the hills; get near him and he flees. **From the game:** everything the
sheep and the wolf do.

**The wolf's hide and seek.** His scroll, near 1554, 2409, comes once the sheep are in. He turns invisible, and your creature has five minutes to come
within 50 metres of him, three times in a row. Follow his paw prints and listen for him. The clock is the game's own.

**The Races.** Once two Trials are won, a scroll hangs near 1575, 1234. The tortoise races your creature round seven stone gates, by any route you
like. Lead it on a leash. Lose, and you may click the scroll again. **From the game:** the tortoise, the gates, the striped track, the words and
the prize. How creatures walk and run, everywhere, is now openblack's figure for the original, and faster than before.

**Tyke.** The scroll near 1140, 1291 has the elder send you for an egg, which sits in a tree on the coast near 238, 415. Carry it to the hot pools
near 613, 1434. The chick that hatches follows your creature. The elder at the wonder, near 1093, 1206, sets his lessons: the fields, the store, four
miracles, then building; do each with your creature where he can see. When he knows them all he has his own welcome at the Dojo. The scroll near
1127, 1234 leaves him with the babysitter. Shift+C finds him.

- He hatches as good as can be, which is the yellow chick, and knows no right from wrong. As he turns, he becomes a brown hen, or something dark.
- He copies what your creature does, or takes up the same wish.
- What he learns of right and wrong comes from your creature. It scolds him for what it has itself been taught not to do, and praises him for what
  it has been taught to do; where someone gets hurt, its own nature counts too. So teach your creature well. Your hand works on him as well.
- He learns a miracle by seeing it worked, by your creature or by you. How many times it takes is the game's own number for each miracle: Tyke
  needs three in ten of it, so three castings of Food, or five of Fireball. The creature miracles count too, and are worked on each other in play.
- Take a leash from the pen and click him with it. While he is on it he stays by your hand, or by what you tie him to, instead of following.
- Your creature heals and feeds him by miracle, if it knows how, and sleeps when he is tired.

**The two of them together.** When either wants company they dance, sit, sleep, drink, eat from a field, throw a toy to and fro, kiss, talk, joke, argue,
mope, howl, show off, give each other toys, stare at strangers, and set off to help a village or to wreck one. Your creature also takes him aside to show
him Food, Wood, Fireball, Lightning Bolt and Storm. Stroke or slap either one as they do it and they will want it more, or less. Dancing together
teaches him to dance. **From the game:** which things there are for each wish, and how strong a wish is. **From openblack:** what happens in each, and for how long.
**Ours:** how often each is chosen, and how fast they come to want company. Two are missing: the hilltop, and stones thrown in the sea.

**Tyke in the main game.** Tick Tyke under Play Game and Ultimate's egg waits by your temple. Click it, and again to be sure, to hatch him; click it
later to put him back. Once raised on the isle he may come to the main game without the tick. Where the tick stands in the menu is our guess.
**Ours:** how much each scolding or word of praise teaches. **Not yet:** his part in the other Trials, and teleport stones; left far behind,
he turns up nearby.

**The young.** Small creatures have large heads, hands and feet, which even out as they grow, as openblack found in the original.

**The Zebra's Trial.** Once three Trials are won, a scroll hangs near 2645, 2695. Flitter's friend has a mule's head, and needs three herbs from
places nobody can climb to. Pick him up, drop him on the ballista, aim with the mouse, and hold the left button for power: let go to fire. Blue rings
rise from the herbs. Escape backs out of a shot. **From the game:** the ballista and how it moves, the scope with its wheel, rope and compass, the words,
the brew. How far he flies is openblack's figure for the original's bodies. **Ours:** how little he bounces.

**Zedi's Trial.** Once four Trials are won, a scroll hangs near 2734, 1177. Zedi the rhino fights your creature. As in any fight, right-click him high,
in the middle or low to strike, longer for a harder blow; your own creature to block; the ground to step aside. Block when he swings. Stand too far off
and he uses his power: it shoves your creature, throws rocks, calls down bolts, or hides him while nothing hurts him. He heals himself three times. Lose, and click the scroll again.
**From the game:** all he does and when, the words, the slowed last blow. **From openblack:** what the moves he is given mean, and the pace of fights,
which are slower than before everywhere. **Ours:** how much a miracle hurts in the ring.

**Not yet:** the other Trials.

**Footprints.** Creatures leave the game's own hands, paws, hooves and claws on the land, which fade in five seconds, as openblack found.

## Eyes, hair and bearing

Creatures have the game's own eyes: they look at what the creature is looking at, or at you while you touch it, blink every few seconds,
droop when it is tired and shut when it sleeps. Apes, horses, wolves, mandrills, tigers and chimps have their hair, manes and whiskers, which
hang and swing as they move and change colour and length with the creature's nature. And a creature carries itself as what it has become: the
evil slink, the good stand tall, and thin and fat ones move in their own ways, by degrees.

**From the game** (`Data/CTR`, `Data/Eyeball.l3d`, `Data/Eyelid.l3d`, `Data/C_Ape_Hair.raw`): all of it. How it is put to use is openblack's work.
**Ours:** what they look at. **Not yet:** the head doesn't turn by itself to follow the eyes.

## The spirits

The good and evil spirits float in on their own sides of the screen when a quest calls them, and speak, blink, gesture and
point. A small arrow marks the exact spot they mean.

**From the game** (`Data/HelpSprite`): bodies, and every movement, including three mouth shapes.
**Ours:** where they float when a script doesn't say, which gesture goes with which line, and the lip movement, which follows how loud and how sharp
the recorded voice is at that moment.

## Sound

The Sound menu and the Options Room set the volume. Everything comes from the game's `Audio` folder:

- **Speech** is found by the name of the line on screen. Lines without a recording show for as long as they take to read.
- **Actions** follow the game's own tables: what sort of body did what, on what ground, and when during a movement.
  How far a sound carries is in there too.
- **Surroundings:** country, shore, sea, high wind and streams, mixed by where the camera is; the mix is ours.
- **Music:** the land's tune by good or evil and by the nearest village's people; the temple's own; and what quests ask for.
  Quests give music by number, in the order of the game's own list of tunes. Some of it belongs to people and things, such as the missionaries'
  song on Creature Isle's ark: each file says how far it carries, and it fades with distance. The land's own music waits while a scene plays. Which
  comes first is openblack's finding.

MPEG audio is decoded by our own code in `audio/Layer2`. Without a sound card everything still runs, silently.
`-Dopenisle.record=out.pcm` writes the sound to a file instead (16-bit stereo, 22,050 Hz), for making films.

## The hand

| Mouse | What it does |
|---|---|
| Right-click a person, animal, tree or small rock | Pick it up; it stays in the hand |
| Right-click again | Put it down, or flick as you let go to throw |
| Hold right on a village store | Take food or wood; the longer, the more |
| Right-click with food or wood in the hand | It all runs out; hold to pour, flick to throw |
| Right-click a miracle's icon | Charge it |
| Hold or click right with a miracle in the hand | Cast it |
| Hold right on a village's totem, move up or down | Set how many go to worship; a tap changes them over |
| Hold right on a creature, move slowly | Stroke |
| Hold right on a creature, move fast | Slap; faster is harder |
| Hold right on empty ground | Look around |
| Hold left | Grab the land and pull |
| Hold left at the edge of the screen | Turn and tilt around what is in the middle |
| Left twice | Go there |
| Hold both, or turn the wheel | Zoom |

The Hand menu switches between right and left hand, and between good, neutral and evil looks. A hard fall kills, and
people and animals drown in the sea.

## The temple

Every map with a village or a temple site has your temple. Right-click it to go in, or press Enter; Space brings it
into view. Click to use a door, button, picture or scroll; drag to look around; the wheel turns pages; Escape leaves.
Time stops while you are inside. Walking between
rooms is one unbroken flight, through doors that open; click to skip it. The flight into each room is the game's own, and
the way between them is ours.

- **World Room:** the whole land in the pool. Click it to go there. The buttons round the edge show or hide pins for
  creatures and temples. The scroll counts your people.
- **Save Game Room:** 21 frames. Save into an empty one, load or delete a full one.
- **Creature Cave:** your creature and its scrolls: attributes, mind and what it has been taught.
- **Challenge Room:** a picture of each challenge you have met, how many are done, and a reminder at the press of its
  button. The rest of this land's are listed by name.
- **Options Room:** which hand, volume, detail and help; it also says how good or evil you are.
- **Library** and **Future Room:** the game's tips and credits, and what the future holds.

Saved games are ours, not the original's: they are kept in `.openisle/saves` in your user folder and can't be opened by
Black & White, nor can its saves be opened here. They hold the map, camera, where everybody and everything is, villages, challenges, and
your creature's looks, needs and lessons. Saves from before there was only one creature still load.

**From the game, read while running:** the tower, rooms, light, camera flights, buttons, map pins, scroll paper, and all
names and scroll text (`InfoScript2.txt`). Which land a challenge belongs to comes from matching titles to the script
archive's file names, so some are missing.
**Ours:** the map's modelling, what each scroll lists where the game's own data isn't simulated yet, which tip goes on which
Library scroll. The influence button shows every god's border on the map. The challenge and miracle
buttons move but have nothing to show yet.

## All the creatures

Ultimate has nineteen, and all are here with their own bodies, movements, voices, looks for good and evil, fat and thin, strong
and weak: ape, cow, tiger, leopard, wolf, lion, horse, tortoise, zebra, brown bear, polar bear, sheep, chimp, ogre, mandrill, rhino,
gorilla, chicken and crocodile, and the Ogre's three other shapes. A new game still begins with the ape, the cow and the tiger.

**The Breeder.** Once you have a creature, a man waits by his kennels near 1899, 3411 on Land 1. Click the silver scroll
over him and he brings out a leopard, a horse, a mandrill, a gorilla and a rhino. Click one, bring your creature near, and click it
again to be sure; click your own to call it off. Their minds change places, so what yours has learnt, and its size and its
nature, go with you. He keeps the old one in case you want it back.

**From the game** (`info.dat`): how strong each is in a fight and how much blows hurt it, how many times it must see a
miracle to learn it (apes and chimps are quickest, tigers slowest), its nature at birth, its statue on village centres, and
everything the Breeder says and does. **Ours:** what each likes to eat, and how much its nature at birth tells.
F12, Creature, Change it for swaps to any of them at once.

## What creatures learn

A stroke or slap within 15 seconds is judged against the last thing the creature did: both that exact choice
("eating a sheep") and, less strongly, that kind of choice ("eating animals"). The result changes what it picks
next time. The F12 panel shows the last lesson and its strongest opinions. Lessons are kept in `.openisle` in your user
folder, never in the game folder. "Forget everything it was taught" in the Creature menu clears them.

**From the game:** the hand's body, skins and gestures, and the creatures' reactions.
**Ours, to be tuned against Ultimate:** the learning rule and its numbers, touch speeds, throwing strength, and how
hard a fall kills.

## Leash and learning

Three leashes hang as hoops by the creature's pen: rope (learning), rainbow (compassion) and spiked (aggression).

| Do this | And |
|---|---|
| right-click a hoop, then the creature | he is on it; right-click him again to let him off |
| L; V and B | leash and unleash; the leash before, and the next |
| right-click the ground | he hurries there; if it is by water and he is thirsty, he drinks |
| right-click a thing | he does something with it |
| right-click a thing twice | he is tied to it, and keeps busy with it; tied to a villager he follows and learns their work |
| right-click the rope, then the ground | sets its length |
| shake the hand | drops it |

**Learning.** Miracles are learnt by watching you cast them, work by watching villagers: farming, the store, building, fishing and dancing. The
Leash of Learning makes it much faster, and he copies you. A light bulb over his head shows how much of it he has. What he knows is on the scrolls in his room in the temple.

**Wishes.** All of: helping, anger, impressing villages, play, fear, healing himself, attention, showing how he feels, scratching, rest and copying.
Kind and cruel deeds change his nature, as the game's tables say. He won't attack your own village.

**From the game:** the pictures and sounds of the leashes, how they are used, the light bulb, action names, the list of what can be learnt and from whom, and each desire's strength and trigger.
**Ours, to be tuned against Ultimate:** where the hoops hang, the length of rope, how many times he has to see a thing and how far he can see.

## Good and evil

What you do makes your god good or evil, and what your creature does makes it so, each by itself. Healing, feeding people who
need it, planting trees and kind endings to stories are good; burning, throwing, drowning, sacrificing and emptying a store
that is needed are evil. The hand, temple, sky, music, birds over the temple, spirits and the creature's body all show it.
The numbers are the game's own and small: one death moves you by a few thousandths. See `docs/MORALITY.md`. To see the
looks at once, F12's Hand menu sets good, neutral or evil. Villages whose wants you ignore don't count against you yet.

## Not done yet

Teaching a creature by hand to use the toilet in one place, herding, trade, disciples and missionaries, wonders, artifacts, scaffolds, rival gods' miracles, the other lands' challenges, mist
and weather. The game's distant ground textures are skipped, so field and footprint decals are missing. The sea
and sky are our own stand-ins. Features inside `BWUltimate.exe` (AI, menus, playable Ogres, Hard Mode rules)
still have to be written.

## Contributing

Don't add game files. License: GPL-3.0.

Some parts are ported from [openblack](https://github.com/raffclar/openblack), also GPL-3.0; `THIRD-PARTY.txt` lists them, and
each says so where it stands. openblack's own notes say that its first source is a decompilation of the original game, so
those parts can't be called independent of the original's code. Everything else was worked out from the game's data files.
