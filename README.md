# Boxed

<!-- BentoBox stats badges: https://download.bentobox.world/admin (Badges tab) -->
[![Servers](https://download.bentobox.world/badge/Boxed/servers.svg)](https://download.bentobox.world/) [![Popularity](https://download.bentobox.world/badge/Boxed/rank.svg)](https://download.bentobox.world/) [![Downloads](https://download.bentobox.world/badge/Boxed/downloads.svg)](https://download.bentobox.world/) [![Minecraft](https://download.bentobox.world/badge/Boxed/mc.svg)](https://download.bentobox.world/)

A game mode where you are boxed into a tiny space that only expands by completing advancements.

## BentoBox Requirements

* Requires BentoBox 3.25.0 or later (Snapshots can be downloaded here: [https://ci.bentobox.world](https://ci.bentobox.world)). BentoBox 3.16.1+ is needed for native region-file cleanup of deleted boxes — see [Reclaiming Disk Space](#reclaiming-disk-space-deleted-island-chunks).
* InvSwitcher - keeps advancements, inventory, etc. separate between worlds on a server.
* Border - shows the box

### First start
The first time Boxed starts it builds its worlds from a hidden seed world and saves the result as template files in `plugins/BentoBox/addons/Boxed/areas/`. This takes around 30 seconds on a modern machine and happens only once. After that the seed world is not loaded at all and Boxed starts in a few seconds. No special amount of RAM is needed.

## How to install

### Quick Start

1. Place Boxed addon into the BentoBox addons folder along with InvSwitcher and Border (use the latest versions!).
2. There is no data pack to install. Boxed's extra advancements are built in. If you have the old BoxedDataPack in your world's `datapacks` folder, take it out: it does nothing on current versions of Minecraft.
3. Restart the server - new worlds will be created. The first start takes a little longer.
4. Login.
5. Type `/boxed` to start.
6. Turn off advancement announcements with `/gamerule announceAdvancements false` to avoid spam, or set `boxed.broadcast-advancements: true` in `config.yml` to have Boxed broadcast them instead.


* You will start next to a tree. There is a chest with some handy items in it. (This is the island blueprint)
* The only area you can operate on is your box that shows as a border.
* To make your box bigger, complete advancements.
* Check your progress with the Advancements screen, (L-key).
* Monsters do not spawn by default outside your box, but your box becomes bigger, and it only takes one block to spawn a mob!
* The box owner can move the box using enderpearls thrown from within the box. Beware! It's a one-way trip.
* The island settings have an option to allow box moving by other ranks (look for the Composter box icon)

### Other comments
* Visitors are not generally protected.
* You can trade with villagers anywhere.
* Boats can be used anywhere.
* Items can be dropped and picked up anywhere.
* Workbenches can be used anywhere.

## Advanced Config

### config.yml
The config is very similar to BSkyBlock, AcidIsland, etc.

Each player will have a land of their own to explore up to the limit of the island distance value. The default is 320, so the land will be 640 x 640 blocks. The land is semi-random, but each player will get roughly the same layout (see the biomes config). Structures such as villages, broken nether gates, shipwrecks, etc. are random and so some players may get them, others not. Strongholds are switched off and do not exist. Each player's land is surrounded by seas of different temperatures. If the border is not solid, then players can theoretically explore other lands.

*World Seed*
The world seed is used to generate the lands. It is recommended to keep this value. If you change it the land may be very different. Note that changing the seed mid-game requires a full reset of your databases and worlds.

Want to use your own terrain or a custom-built map instead? See [Using a Custom Map as the Seed](#using-a-custom-map-as-the-seed).

*Key Boxed-specific settings:*

| Setting | Default | Description |
|---------|---------|-------------|
| `boxed.ignore-advancements` | `false` | If `true`, advancements will not change the size of the box. |
| `boxed.broadcast-advancements` | `false` | If `true`, Boxed will broadcast new advancements. Recommended: set the game rule `/gamerule announceAdvancements false` and use this setting instead. |
| `boxed.deny-visitor-advancements` | `true` | If `true`, visitors cannot earn advancements. Note: visitors will still receive other rewards such as experience. |
| `world.allow-structures` | `false` | Allow vanilla structures to generate in the seed world. |

### Areas (areas.yml)

An *area* is a kind of land that a box can be made in. Every box in the same area has exactly the same land; boxes in different areas have different land, biomes and structures. Out of the box there is one area called `default`.

To add an area, run `/boxadmin areas edit` (or `/boxadmin areas create`, which is the same command). It opens [the area workshop](#the-area-workshop), where you pick a place, check it, add what is missing and save it as an area. No restart is needed. Saving makes a blueprint bundle with the area's name. Players who pick that bundle get a box in that area; bundles that do not name an area use `default`.

You can also do the same by hand: add the area to `areas.yml` and make a blueprint bundle whose unique id is the area's name.

| Command | What it does |
|---------|--------------|
| `/boxadmin areas` | Lists the areas with their row, seed and number of boxes. |
| `/boxadmin areas tp <area>` | Takes you to the land where the area's next box will be, so you can look at it and place structures before any player has a box there. |
| `/boxadmin areas rebuild <area> [regenerate]` | Builds the area's land again at the next restart. With `regenerate` the seed worlds are thrown away first, which is needed after changing the area's seed, centres or biomes. Without it, the land is rebuilt from the seed worlds as they are, which keeps changes made to them by hand. |
| `/boxadmin areas clean [x z]` | Puts the land of the box position you are in (or the one at x, z) back the way it was. Use it after trying out structures in a position nobody has a box in. Positions with a box in use are refused. |
| `/boxadmin areas check [area]` | Plays out how a box grows and reports what is missing. With no name it checks the area being worked on in the workshop, at the place you picked. See [Checking that an area can be played](#checking-that-an-area-can-be-played). |
| `boxadmin areas find <area> [seed\|random] [radius]` | Console only. Looks through a seed for good places to start a box. See [Finding a good place to start](#finding-a-good-place-to-start). |
| `/boxadmin areas edit` | Opens the area workshop and its menu, which lists the steps in order. Pressing F (swap hands) in the workshop opens the same menu. See [The area workshop](#the-area-workshop). |
| `/boxadmin areas spots` | Shows the places the workshop found and picks the middle of the box. |
| `/boxadmin areas biome` | Shows the biomes of the box in the workshop and the ones it lacks, and puts patches of biome on the land. See [Adding biomes](#adding-biomes). |
| `/boxadmin areas structures` | Lists the structures placed in the workshop and takes them away. See [Adding structures](#adding-structures). |
| `/boxadmin areas make [name]` | Saves the place being worked on as an area that players can use, without a restart. The workshop stays open, so another place in the same seed can be saved as another area. |

Areas can be chained so that a player's box in one area has to reach a certain size before the next area is unlocked, and can be closed to new boxes:

| Setting | Description |
|---------|-------------|
| `requires` | The area that unlocks this one. Leave out for an area anyone can start in. |
| `unlocks-next-at` | The size a player's box in this area must reach to unlock the areas that require it. Set it per area to make some harder than others. 0 (the default) means having a box there is enough. |
| `enabled` | Set to `false` to stop new boxes being made in the area. Existing boxes are not affected. |

A player can have one box in each area. `world.concurrent-area` in `config.yml` is how many boxes a player can have at the same time; it is 3 on a new install. Boxed asks InvSwitcher to give each box its own advancements and inventory, and asks Border to keep players inside their box, so you do not have to set those up. Both addons list what was asked for in the console at startup, and each has a `game-mode-requests` section in its config where you can refuse.

```yaml
areas:
  default:
    biomes: biomes.yml
    structures: structures.yml
    unlocks-next-at: 100
  icelands:
    seed: 1234567890
    biomes: biomes-icelands.yml
    structures: structures-icelands.yml
    requires: default
```

You do not have to edit the file to chain areas. `/boxadmin areas chain <area> <first area> <size>` makes players grow a box in the first area to that size before they can start one in the other, `/boxadmin areas chain <area> none` frees it again, and `/boxadmin areas chain` lists the rules. It works at once, with no restart. When a box reaches the size, everyone in its team who is online gets a title, a sound and a message that names the area they unlocked and how to start a box there. Areas made in the workshop get a map as their icon in the box picker; change it in the blueprint bundle like any other.

### Passing an area on

`/boxadmin areas export <area>` writes the area out as a pack in `plugins/BentoBox/addons/Boxed/export/<area>`: its settings, its structures file, its blueprints (leave them out with `noblueprints`) and its land, packed to a little over half the size it has on disk. It takes a few minutes and the server keeps running. A pack is the land exactly as you made it, hand edits included; nothing is generated again.

- **Another server:** put the folder in `plugins/BentoBox/addons/Boxed/import/`. The area is added at the next start, in seconds. Files the server already has (a structures file or blueprint of the same name) are kept.
- **Everyone:** put the folder in `src/main/resources/areas/` before building Boxed. Every server that runs that jar gets the area at its next start. A server is only given a pack once, so an admin who removes the area keeps it removed.

A pack never changes an area the server already has. An area that came from a pack has no seed world, so its land cannot be made again from the seed: if its land file is lost it is unpacked again, and opening it in the workshop starts from the seed's own land, without what was built on it.

Each area owns one east-west row of the world, recorded in `areas/grid.yml`, and its boxes are placed along that row. `/boxadmin place` saves structures to the structures file of the area you are standing in. Requires BentoBox 3.25.0 or later.

Notes:
* Do not remove an area that has boxes in it, and do not edit `areas/grid.yml`.
* Changing an area's seed or biomes after it is built does nothing until you run `/boxadmin areas rebuild <area> regenerate` and restart.
* A row that no area owns has the default area's land. If players have already seen the edge of such a row, those chunks keep the default land after a new area is given that row.

### The End (work in progress)

The End is on unless `world.end.generate` is `false` in `config.yml` (a server that already has a `config.yml` keeps what it says). With it on, every area gets its own End, made at the next start: the game's main End island, copied for every box the same way as the overworld and the Nether. An end portal in a box leads to that box's own End.

Not built yet: the dragon, the end crystals on the pillars, the portal home and an End city. End cities grow on the outer islands, about 1000 blocks from the middle, and a box only has the main island, so one cannot be placed in the workshop's End yet. Until then a player who goes to the End has to use `/box go` to get back.

### Blueprint

Boxed comes with one blueprint, "island", that is used to generate the tree, chest and blocks below down to y = 5. Each area can have its own: see [Choosing the starter blueprint](#choosing-the-starter-blueprint). The default height of the surface is about y = 65, so the blueprint has to be about 60 blocks tall. If you make any good blueprints, please share them!

### The book in the chest

The starter chest holds a book that tells new players how the game works. Its text is not in the blueprint. It is in the locale file, `locales/en-US.yml`, under `boxed.books.welcome`, so it can be changed and translated without touching the blueprint:

```yaml
boxed:
  books:
    welcome:
      title: Boxed
      author: tastybento
      text: |
        Welcome to Boxed!

        Complete advancements to expand your box!
        [page]
        This is on the second page.
```

* The text can use the same colours and formatting as other messages. `[name]` is the player's name.
* It is spread over as many pages as it needs. A line that is only `[page]` starts a new page.
* The book is signed, so players cannot edit it. Add `signed: false` to give a book and quill instead.

To give an area its own book, put a book in that area's blueprint with a first page that is only a tag of your choosing, such as `[desert]`, and add `boxed.books.desert` to the locale file. A book without a tag, or with a tag that has no text, is left as it is. Requires BentoBox 3.25.0 or later.

### advancements.yml
This file contains all the advancements and how much your box should grow if you get one. The file can contain custom advancements if you have them.

There are settings at the top of the file:

| Setting | Default | Description |
|---------|---------|-------------|
| `settings.default-root-increase` | `0` | Score applied when a root (tab-opening) advancement is earned. Typically left at 0 to avoid rewarding players simply for unlocking a new tab. |
| `settings.unknown-advancement-increase` | `1` | Default box increase for any advancement not listed in this file. Useful for Boxed's own advancements and any you add — you don't need to list every new advancement manually. |
| `settings.unknown-recipe-increase` | `0` | Default box increase for recipe advancements not listed in this file. |
| `settings.score-start-biome` | `false` | Some advancements are only for walking into a biome. A player has the one for the biome their box starts in at once, so it does not grow the box: they get the advancement and nothing else. Other biomes count as usual. Set to `true` to have the starting biome count too. |
| `settings.automatic-scoring` | `true` | If `true`, uses a proprietary algorithm to automatically score advancements. If `false`, each advancement must be scored manually. |

Example:
```yaml
# Lists how many blocks the box will increase when advancement occurs
settings:
  default-root-increase: 0
  unknown-advancement-increase: 1
  unknown-recipe-increase: 0
  automatic-scoring: true
  score-start-biome: false
advancements:
  'minecraft:adventure/adventuring_time': 1
  'minecraft:adventure/arbalistic': 1
  'minecraft:adventure/bullseye': 1
  'minecraft:adventure/hero_of_the_village': 1
  'minecraft:adventure/honey_block_slide': 1
  'minecraft:adventure/kill_a_mob': 1
  ...
```
  
### Checking that an area can be played

`/boxadmin areas check <area>` answers the question "can a player in this area actually grow their box?". It looks at the area's land, the starter blueprint and the area's structures file, then plays the game out on paper: starting from a new box, it earns every advancement whose needs are inside the box, grows the box by their scores, and repeats until nothing more can be earned.

It also tells you how much iron ore is under the box while it is small (at sizes 1, 2, 4 and 8) and how much coal, and warns when there is little. The play-through assumes a player can dig out everything in the box, so it can say a box fills its land when in practice the player runs out of iron for tools in the first hour. In the workshop this is fixed for you: when you set the start, and before every check and save, Boxed counts the ore under the start and, if a box of size 2 has fewer than 3 iron ore or a box of size 4 has fewer than 10 iron ore or 6 coal ore, turns stone a few blocks under the start into ore to make up the difference. It tells you how much it added. The ore is out of sight, 4 or more blocks down. If you still get the warning (there was no stone to use, or the area was made before this), move the start, or put some iron in the starter chest.

The command prints one line, for example:

```
The box stops growing at size 263 of 320. 48 advancements earned for 262 points, 1 out of reach, 48 impossible (276 points).
```

and writes the full report to `areas/<area>/reachability.txt`. The report lists:

* what the starter blueprint gives a new box: its blocks and the items in its chests,
* the advancements that can be earned with the starter blueprint alone, whatever the land is like. If this list is long, the start is too easy: take things out of the blueprint or its chest,
* the advancements earned in each round and the box size at the time,
* the advancements that were still out of reach when the box stopped growing, with what was missing and the box size at which it first appears,
* the advancements that are impossible in the area, with the reason,
* the box size at which each biome, mob and structure first comes into the box,
* where a box would run dry: the sizes at which everything within reach has been earned and the next advancement is some way off.

It also writes `areas/<area>/reach-curve.csv`: for each box size, how many advancements are within reach of a box that big and what they score. Open it in a spreadsheet and chart it against the box size to see where there is plenty to do and where there is little. The curve depends only on where things are in the land, not on the scores.

What each advancement needs is set in `requirements.yml`, which is written to the Boxed folder the first time you run the command. Boxed's own advancements are in it too. Their entries were worked out by a tool from what each one asks for and the game's recipes and loot tables, so they are a first guess: they take the simplest way of getting each thing and ignore tools and the time things take. The game's own advancements were written by hand. It is a model: it lists the raw resources an advancement comes down to (blocks, biomes, mobs, structures, other advancements), not every crafting step, and some entries are simplified. Mobs cannot be seen in the land itself, so the file also says which biomes and structures bring which mobs. Monsters that turn up anywhere are listed under `always` with the box size that gives them room: Boxed does not let mobs spawn outside a box and the game does not spawn one within 24 blocks of a player, so a small box has none. Those sizes are estimates. Correct it to suit your server and your data pack. The check takes around half a minute and does not slow the server down.

An advancement that scores points but can never be earned is worth either removing from `advancements.yml` or making possible, for example by placing a structure with `/boxadmin place`.

### Hints

A player who does not know what to do next can run `/box hint`. They are told the easiest advancement their box has everything for, with its description and how much it grows the box. Easiest means the one that grows the box least (the scores in `advancements.yml` are your measure of what an advancement is worth), and of those the one nearest the start of its tab on the advancements screen; the game's own story tab comes first among equals. Only advancements that the land in the box can really give are named, worked out the same way as the area check.

A box is told the same thing until it has done it. Then it has to wait before it is told something new: `hint-cooldown` in `config.yml`, in seconds (300 by default, 0 for no wait). The wait is per box, so a team shares it.

The hints come from a survey of the area's whole land, which takes about half a minute. It is made once, in the background, shortly after the first box of the area is made (or when someone first asks), and kept in the database for as long as the land stays the same. Only one area is surveyed at a time. A player who asks before it is ready is given a general hint instead ("Digging reveals things."), and sees above the hotbar how far the survey has got. The general hints are the lines of `boxed.hint.general` in the locale file, so you can change them or add your own.

If nothing is within reach, the player is told so, with the advancement that comes within reach at the smallest box size and what it still lacks. If the land has nothing more to give, they are told that.

`/boxadmin areas hints <area>` lists the hints a new box of an area would be given if its players did each one and asked again, and where they run out. It is the path players are led along, so it shows where a box gets stuck.

The permission is `boxed.island.hint`, which players have by default.

### The trader for a stuck box

A box is stuck when nothing its players could do next is within reach, but the land has more further out. A wandering trader then comes to the player, either when they ask for a hint or right after the advancement that left the box stuck. The player has to be standing in their box. The trader stays for five minutes.

It sells:

* **What the box lacks**, when that can be carried: the block itself, a pair of saplings when it is wood, a bucket of water or lava, or a pair of spawn eggs for an animal. Monsters, biomes and structures cannot be bought.
* **Land deeds.** Using a deed (right click) in your own box makes the box larger by one, for good. The trader brings as many as the box needs to reach what it lacks, up to `trader.deeds` (5).

It is paid in whichever of cobblestone, dirt, sand, gravel or cobbled deepslate the box has most of: 16 for goods, 32 for a deed.

The trader does not come to the same box again for `trader.cooldown` seconds (1200, one Minecraft day), and `trader.enabled: false` turns it off. All three are in `config.yml`. A box that is stuck by a long way, say 90 blocks short of the next structure, needs many visits; that is a gap in the area, which `/boxadmin areas check` and `/boxadmin areas hints` show before players find it.

### Finding a good place to start

**The easy way is [the area workshop](#the-area-workshop)**, which searches by itself and lets you go and look at each place. The command described here does the same search from the console and only writes a report.

Every box in an area is a copy of the land around one place in the area's seed. By default that place is 0,0, so whether new players start in a forest or in the sea depends on the seed. `/boxadmin areas find <area> [seed|random] [radius]` finds better places for you:

* with no seed it searches the seed the area already has, so you can see how the current place compares,
* with a seed it searches that seed, and with `random` it picks a new seed,
* `radius` is how far from 0,0 to search in blocks. The default is 5000.

The search looks for dry land with a river or the sea a short walk away. If the starter blueprint has no tree and no sapling, it only looks at wooded land. It then generates the land around the best dozen places in a temporary world, which is deleted afterwards, and gives each a score out of 100. The score is highest when the middle is dry land and a small box already holds logs, water at the surface, stone near the surface, iron ore and coal. What the starter blueprint gives counts towards this: the items in its chests and its blocks within 20 blocks above or below the `[spawn_here]` sign. So a blueprint with a tree and some ore makes a desert or a plain as good a start as a forest. The area's biomes file is used, so the land is what a box there would really have. It takes around 10 seconds.

The three best places are shown and the full list is written to `areas/<area>/spots.txt`:

```
100/100  centre: 1664,1536  (forest, river or sea about 32 blocks away, 92% land)
         dry land (100% dry), wood at size 4, water at size 14, stone at size 1, iron ore at size 2, coal at size 2
```

To use a place, set the area's `seed` and `centre` in `areas.yml`, run `/boxadmin areas rebuild <area> regenerate` and restart the server. Boxes that players have already explored do not change, so do this before the area is in use. `centre` moves the overworld only. The Nether has its own setting, `nether-centre`.

#### The Nether fortress

Blaze rods and wither skulls only come from a fortress, and a fortress cannot be placed with `/boxadmin place` the way a bastion can, because the game builds fortresses from code and not from structure files. The only way to give boxes a fortress is to take the Nether from a part of the seed that has one. The search does this for you: it finds the fortresses nearest the middle of the seed's Nether and, for each, lists a `nether-centre` on open ground a short way from a blaze spawner:

```
nether-centre: 272,128  (fortress at size 12, blaze spawner at size 34)
```

If you move the Nether, structures you placed there by hand (the bastion in the default `structures.yml`, for example) will need to be placed again to suit the new land.

The Nether of a box is a copy, so the game does not know the fortress is there and would never spawn its mobs. Boxed does it instead: some of the mobs that spawn on nether bricks in the Nether become wither skeletons, blazes and skeletons, as often as they would in a real fortress. Blaze spawners are copied with the land and work as normal. Turn this off with `world.nether.fortress-mobs` in `config.yml`.

A good start does not mean the area can be finished. Run `/boxadmin areas check <area>` after the restart to see how far a box there can grow.


### The area workshop

The workshop is a set of temporary worlds for trying out a seed and a biome style before they become an area. It finds good places to start, lets you pick one as the middle of the box and shape the land, and then makes the area without a restart.

Run `/boxadmin areas edit`. A dialog box asks for:

* **Area** - a new area, or an existing one to start from.
* **Seed** - leave it empty for a random seed, or to keep the seed of the area you picked. `-1` is always a random seed.
* **Biome style** - see [Biome styles](#biome-styles). A new area starts with the biomes the seed has (the `none` style), and you add the ones that are missing by hand. See [Adding biomes](#adding-biomes).

You are then taken to the temporary world. Press **F** (the swap hands key) there, or run `/boxadmin areas edit` again, for the workshop menu. It has a button for each step, in the order they are usually done:

1. **Places to start** - pick where every box starts.
2. **Check this place** - copies the land around the place and plays out a box in it. You are told how many of the points are within reach, whether the box can grow to fill its land, and how many advancements are held back by a missing biome, structure, mob or block. Typed, it is `/boxadmin areas check` with no name.
3. **Biomes** and **Structures** - add what is missing, then check again.
4. **Save as an area** - give it a name and players can use it at once.

Saving does not close the workshop. You can carry on working, or pick another place in the same seed and save that as another area. **Close the workshop** removes the temporary worlds; areas saved from them are kept, and the worlds become those areas' seed worlds, so their land can be rebuilt later with everything you changed by hand.

The menu also takes you to the Nether and the End of the workshop. The End is the game's own; it is copied as it is when the area is saved.

While you are in the workshop:

* Everyone who comes in is put in creative mode and gets their old game mode back when they leave. If you switch to survival and die, you come back where you died, in creative mode.
* Nothing spawns, so nothing changes the land except you. The monsters that structures come with, such as the piglin brutes of a bastion, stand still where the game put them and cannot be hurt; every box gets its own, which behave as usual.
* You can leave and come back. The workshop, and everything built in it, stays until you close it, including over a server restart. There is one workshop at a time, and other admins can join it.
* If you start from an existing area without changing its seed or biome style, the workshop starts as a copy of the land that area was built from, so changes made to it by hand are kept.

#### Picking the middle of the box

As soon as the world is made, Boxed starts looking through the seed for good places to start a box, in the same way as `/boxadmin areas find`. It looks for dry land with water a short walk away and no mountains within about 130 blocks, so that a new player can see what there is to reach. You can fly around while it works. You are told in chat when the first place is ready and when the search has finished. In between, progress is shown above the hotbar. The first ones arrive within a few seconds and there are up to thirteen.

Click the message, use the menu, or run `/boxadmin areas spots`, to see the places as numbered buttons. Each has a rating in words (strong, promising, possible or unlikely start) and its coordinates; hover over a button to see what the rating is made of. The rating is only for the start: dry land, wood, water, stone and ore close by. It does not say the land has everything a box needs, which is what the check is for. The first place is always where the workshop started: 0,0, or the middle of the area you started from.

Clicking a button:

* takes you there, on the ground under any trees,
* makes it the middle of every box,
* puts a diamond block under your feet to mark it, and
* sets a world border that shows how far a box can grow.

Only you see the diamond block and the border, and neither changes the world. The border also stops you flying out, so hide it with the button in the dialog or `/boxadmin areas spots border` when you want to look further afield. You can pick another place at any time.

The middle does not have to be one of the places found. Stand where you want it and click **Use where I stand** in the dialog, or run `/boxadmin areas spots here`, or give coordinates with `/boxadmin areas spots <x> <z>`. The border moves with it. Run `/boxadmin areas check` afterwards, because a box in a different place has different land.

A biome style other than `none` is laid out around the places that were found, because biomes are fixed when land is generated. A middle of your own keeps whatever biomes the land there already has.

| Command | Description |
|---------|-------------|
| `/boxadmin areas spots` | Shows the places found so far. |
| `/boxadmin areas spots <number>` | Picks a place and takes you there. |
| `/boxadmin areas spots here` | Makes the place you stand the middle of the box. |
| `/boxadmin areas spots <x> <z>` | Makes those coordinates the middle of the box. |
| `/boxadmin areas spots border` | Shows or hides the border. |
| `/boxadmin areas spots nether [number]` | The same for the Nether, from anywhere. |

The permission is `boxed.admin.areas.spots`.

#### Picking the middle of the Nether

The Nether of a box is taken from 0,0 of the seed's Nether unless you say otherwise, and there is usually no fortress there. Blaze rods and wither skulls only come from a fortress, and a fortress cannot be placed like other structures (see [The Nether fortress](#the-nether-fortress)), so the middle of the Nether has to be moved to one.

Go to the workshop's Nether with the button in `/boxadmin areas edit`. The first time, Boxed finds up to three fortresses in the seed, makes the land around each, and picks a place on open ground a short way from a blaze spawner. This takes about a minute and you are told when it has finished.

Press **F** in the Nether, or run `/boxadmin areas spots` there, to see the places. Each says the box size that reaches the fortress and the box size that reaches a blaze spawner. A fortress is often walled in by netherrack, or well above or below where you stand, so each also says how far and which way the nearest blaze spawner is, with its coordinates, for example "31 blocks east at 1439,57,-164". Use `/tp` to go and look. The first place is always where the Nether started, so you can go back to it. Clicking a place takes you there, makes it the middle of the Nether of every box, and shows the diamond block and the border as in the overworld.

Picking a place in the Nether does not move the overworld, and the other way round.

If you use a biome style that lays out the Nether, it is laid out around the fortresses that are far enough from the start for the layouts not to overlap. A fortress close to the start keeps the start's layout.

#### Adding biomes

A box is small, so the land the seed gives it rarely has every biome that players need. Start from the seed's own biomes, see what is missing, and add patches where they suit the land.

Run `/boxadmin areas biome` to see what the box has. The first time, the land of the whole box is made, which takes up to a minute. The report has two parts:

* **Biomes in the box**, each with the box size that first reaches it. `swamp (157)` means a player's box has to grow to size 157 before it takes in any swamp.
* **Biomes that are not in the box**, each with what it is wanted for: the mob it brings (`swamp or mangrove_swamp - frog`) or the advancement that asks for it. These come from `requirements.yml`.

#### Adding everything the box lacks

`/boxadmin areas biome auto` adds the missing biomes by itself. A player gets a list of them with a tick box each and a slider for the patch size; from the console, or with `all` after it, every one is added. This is also what the **Biomes** button of the workshop menu does.

* As few biomes as will do are chosen: if frogs need a swamp or a mangrove swamp, one of them is added, and one that settles several needs at once is preferred.
* Each biome becomes a round patch, as near the middle of the box as there is room. Water biomes go on water and mountain biomes on high ground where the land has them; shores and swamps go on low ground.
* The start of the box (40 blocks around the middle) is left as it is, structures are left alone, patches do not overlap, and a biome the land already has is never covered completely. Cave biomes go under the ground, so they can lie under the middle and under other patches.
* The size you give (48 unless you say otherwise) is the largest a patch will be. If they do not all fit, they are all made smaller, down to 24. If they still do not fit, the ones at the end of the list are left out and you are told which. Biomes that a mob needs come first in the list; biomes that only count towards an advancement that wants every biome there is come last.
* The land under every patch is made again, one patch after another. A full set of forty or so takes about half a minute, and the server keeps running meanwhile.

Add biomes before structures: making land again takes away a whole structure that stands on it, and many structures need their biome to be there first. `/boxadmin areas biome remove all` takes every patch away again, so you can try another size or another choice.

`/boxadmin areas biome auto 32 swamp jungle` adds just the biomes you name, at that size, in places chosen the same way.

#### Adding one biome by hand

To add a biome, stand where it should go and run `/boxadmin areas biome add <biome> [radius]`. This puts a round patch of the biome there, 48 blocks in radius unless you say otherwise (8 to 160). The edge wanders, so it does not look drawn with a compass. The land under the patch is then made again so that it has the ground, plants and trees of the biome. This takes a few seconds.

Things to know:

* **Anything built under a patch is lost,** and so is anything built within about 40 blocks of its edge. Add biomes first and build afterwards.
* **The shape of the land stays.** A patch changes the surface, not the hills. Desert on a wooded hill gives a sandy hill with cactus. Ocean on a hill does not give a sea. Put biomes where they suit the lay of the land.
* **Cave biomes go underground.** A patch of `lush_caves`, `dripstone_caves` or `deep_dark` only changes the caves, and a patch of any other biome only changes the surface. So both can be in the same place.
* **Where patches overlap, the newest wins.**
* **Patches work in the Nether too.** Stand in the workshop's Nether and use a Nether biome.

`/boxadmin areas biome` also lists the patches with their numbers. `/boxadmin areas biome remove <number>` takes one away and makes the land again as it was.

Patches are kept with the area when it is made (`patches` and `nether-patches` in `areas.yml`), and they come back if you start the workshop from that area again with the same seed.

| Command | Description |
|---------|-------------|
| `/boxadmin areas biome` | Lists the patches, the biomes in the box and the biomes it lacks. |
| `/boxadmin areas biome add <biome> [radius] [x z]` | Puts a patch where you stand, or at x, z. |
| `/boxadmin areas biome auto [radius] [all \| biome ...]` | Adds every biome the box lacks, or the ones you name, in places it chooses. |
| `/boxadmin areas biome remove <number \| all>` | Takes a patch away, or all of them. |

The permission is `boxed.admin.areas.biome`.

#### Adding structures

Structures such as village houses, igloos and bastion pieces are placed in the workshop with the same command as in the game world. Stand where one should go and run `/boxadmin place <structure>`, for example `/boxadmin place igloo/top ~ ground ~`. See [structures.yml](#structuresyml) for the rotation, mirror and height options.

The structure appears on the land so you can see how it sits, and it is listed with the area being worked on. When the area is made, the list becomes the area's structures file, and every box gets the structures.

**Whole structures.** A village, a woodland mansion or an ancient city is made of dozens of pieces, which is too fiddly to place one at a time. Give the name of a whole structure instead and the game builds it by its own rules, choosing the pieces and fitting them to the land as it does when it makes a world:

```
/boxadmin place village_plains
/boxadmin place mansion 150 70 -150
```

Tab offers the names: the five kinds of village, `mansion`, `pillager_outpost`, `ancient_city`, `trial_chambers`, `igloo`, `shipwreck`, the ocean ruins, the ruined portals, `trail_ruins`, the abandoned camps and, in the Nether, `bastion_remnant` and `nether_fossil`. It takes a few seconds, because the land around is loaded first.

* A whole structure becomes part of the land, so every box has it. Boxed remembers where it is, so players are told when they are in it, and which monsters came with it, such as a mansion's evokers. The workshop is too peaceful to keep monsters, so they are put in each box when it is made.
* Grass, flowers, snow and trees are taken off the land around the place first and put back afterwards wherever nothing was built. The game lays a village's paths on whatever is on top, and would otherwise lay them on the grass, a block too high, or over the top of a tree. A tree that the village is built through does not come back, as if the village had been there first.
* It cannot be turned, mirrored or sized. The game decides.
* The game may refuse: some structures only fit certain land. Try another place.
* It can only be done in the workshop. A box in the game world is a copy of land, and the game needs the real thing to build on.
* A few structures cannot be built this way because the game needs to make them along with the land: fortresses, ocean monuments, strongholds, mineshafts, temples and buried treasure.
* Putting a biome patch over a whole structure makes the land again and the structure goes. Remove it from the list and build it again.

Things to know about single pieces:

* **Mobs come later.** The workshop has no villagers, piglins or other mobs from structures. They are made when a player's box is made, unless you placed the structure with `NO_MOBS`.
* **Biome patches do not remove structures.** When land is made again for a patch, the structures on it are put back.
* **Only structures inside the box count.** If you move the middle of the box after placing structures, any that are now outside the box are left out when the area is made.
* **Starting from an area brings its structures.** If you start the workshop from an area and keep its seed, its structures file is read and the structures are put on the land. Making the area again writes the file from what is in the workshop, so structures placed in the game world while the workshop was open are not kept.

| Command | Description |
|---------|-------------|
| `/boxadmin place <structure> [x y z] [ROTATION] [MIRROR] [NO_MOBS]` | Places a structure where you stand, or at x, y, z. |
| `/boxadmin place <whole structure> [x y z]` | Has the game build a whole structure where you stand, or at x, y, z. |
| `/boxadmin place undo` | Takes away the single structure placed last. |
| `/boxadmin areas structures` | Lists the structures with their numbers, single ones first. |
| `/boxadmin areas structures remove <number>` | Takes one away. |
| `/boxadmin areas structures remove` | Takes away the structure you are looking at (up to 120 blocks away), or the one you are standing in. |

Taking a structure away makes the land it stood on again, which takes a few seconds, so anything built by hand right there goes too.

From the console, structures go in the workshop's overworld and x, y and z must be given.

The permission for the list is `boxed.admin.areas.structures`.

#### Where a box starts

There are two places that matter, and they need not be the same:

* **The middle of the box** is the middle of the land a box can ever have. It is what you pick under [Picking the middle of the box](#picking-the-middle-of-the-box).
* **The start** is where a new player appears and where the box grows from. Unless you say otherwise it is the middle.

To set the start, stand where a player should first appear, face the way they should look, and run `/boxadmin areas start` or click **Start here** in the workshop menu. The dialog asks whether to give them a welcome chest and whether to fill it. That is all there is to it: nothing has to be built, copied or saved.

A filled chest holds the welcome book, plus two oak saplings and four bone meal when there is no tree trunk inside the box as it is when new (a tree one block outside is no use to a player who cannot reach it). To choose the contents yourself, open the chest: it is shown where it will stand, so right click it (or run `/boxadmin areas start chest`, or use the Open the chest button of the start menu). It opens like any chest. You are in creative mode, so put in whatever a new box should be given, where you want it: enchanted, named or otherwise special items are kept as they are. Close the chest and what is in it is the starter's, written to the area when you save. The chest is not in the land, so nothing you do to it changes the land. Setting the start again makes a new chest with the usual contents, so fill the chest last. To have the welcome book in another place, move it; if you take it out, setting the start again brings it back.

* The player appears exactly where you stood, facing the way you faced.
* With the chest ticked, a chest stands in front of them. Filled, it holds the welcome book, and two saplings and some bone meal if there is no tree within a few blocks, because nothing can be done without wood. Unticked, the player gets the land and nothing else.
* What you chose is shown as blocks only you can see. The sign marks where the player stands; it is not there in a box.
* A box grows from the start. Move a few blocks for a better view or to get out from under a tree, or start in a corner of the land and grow out of it: the box stops at the edge of its land on that side and goes on growing on the others. `/boxadmin areas check` measures from the start, so it tells you what such a box reaches and when.
* It works in each dimension. In the workshop's Nether or End, it sets where a player arrives there, with a chest if you want one.
* **Start here with the blueprint of the area** keeps a blueprint someone built and only moves where it goes: its bedrock is put where you stand, at a height that sets its spawn sign level with your feet.
* **Start in the middle again** undoes it.

When the area is saved, the start is written to `areas.yml` as `start: <east>,<height>,<south>` (blocks from the middle, and the height), the starters are saved as blueprints called `<area>_start`, `<area>_start_nether` and `<area>_start_the_end`, and the area's bundle is set to use them.

| Command | Description |
|---------|-------------|
| `/boxadmin areas start` | Shows the dialog, or where boxes start if typed in the console. |
| `/boxadmin areas start here [nochest] [nofill]` | New boxes start where you stand, with a simple starter. |
| `/boxadmin areas start only` | New boxes start where you stand, with the blueprint of the area. |
| `/boxadmin areas start show` | Shows the starter again. |
| `/boxadmin areas start clear` | New boxes start in the middle again. |

The permission is `boxed.admin.areas.start`.

#### Choosing the starter blueprint

Every area can give new boxes its own blueprint: its own starter blocks, chest and book. Run `/boxadmin areas blueprint`, or click **Starter blueprint** in the workshop menu, to see the blueprints there are and pick one for the area being worked on.

* Picking one shows it at the middle of the box, at the height a new box would get it, as blocks that only you can see. Nothing in the land changes, so you can swap between blueprints as often as you like. The blocks go when you touch them; `/boxadmin areas blueprint show` brings them back.
* `/boxadmin areas check` then scores the land with that blueprint, so you can see what a harder or easier start does to how far a box grows.
* The choice is written to the area's blueprint bundle when you save the area. An area you never chose one for keeps the one it has, and a new area gets the usual one.
* Stand in the workshop's Nether to choose the blueprint for the Nether. Nothing is pasted in the End.
* `/boxadmin areas blueprint default` goes back to the usual one.

To make your own, build it anywhere, mark it with `/boxadmin blueprint pos1` and `pos2`, stand where the middle of the box should be and run `/boxadmin blueprint origin`, then `copy` and `save <name>`. Put a sign that says `[spawn_here]` where the player is to stand: Boxed sets the box so that the sign is on the ground. The new blueprint then appears in the list. If you built it on the workshop's land, take it away again before saving the area, or it will be part of every box. To give the area its own book, see [The book in the chest](#the-book-in-the-chest).

| Command | Description |
|---------|-------------|
| `/boxadmin areas blueprint` | Lists the blueprints and which one new boxes get. |
| `/boxadmin areas blueprint <name>` | Uses that blueprint for the area, in the dimension you are in, and shows it. |
| `/boxadmin areas blueprint show` | Shows the chosen blueprint at the middle of the box again. |
| `/boxadmin areas blueprint default` | Goes back to the usual blueprint. |

The permission is `boxed.admin.areas.blueprint`.

#### Making the area

When you are happy with the land, run `/boxadmin areas make`. A dialog box asks for the name of the area. Then:

1. **The land is copied.** This takes about half a minute and the server keeps running. Progress is shown above the hotbar.
2. **The land is checked.** Boxed works out how far a box can grow in it, in the same way as `/boxadmin areas check`, and shows you the result, for example "The box grows to fill its land (size 320). 70 advancements earned for 415 points, 0 out of reach, 27 impossible".
3. **You confirm, or not.** Nothing has been made yet. If you say "Not yet" you are back in the workshop and can change things and try again.

When you confirm, the area exists straight away and players can pick it. There is no restart. Boxed:

* writes the area to `areas.yml` with its seed, `centre`, `nether-centre`, biome style and patches of biome,
* writes the structures you placed to the area's structures file,
* makes a blueprint bundle with the same name, copied from the first bundle, if there is not one already,
* sends everyone out of the workshop, and
* keeps the workshop's worlds as the seed worlds of the area, so `/boxadmin areas rebuild <area>` builds it again with everything you changed by hand.

Anything you change after the land was copied is not in the area, so run `/boxadmin areas make` again if you change something.

**Replacing an area.** Give the name of an area that already exists to replace its land. This is only allowed while no player has a box in it, because every box in an area must be the same. The area keeps its row and its `requires` and `unlocks-next-at` settings. Its structures file is written again from the structures in the workshop. The default area can be replaced this way on a new server.

From the console, type `boxadmin areas spots <number>` to pick the middle, `boxadmin areas make <name>` to copy and check the land, and `boxadmin areas make <name> confirm` to make the area.

The permission is `boxed.admin.areas.make`.

#### Coming back and discarding

Run `/boxadmin areas edit` again to go back to it, go to its Nether, or discard it. Discarding sends everyone inside to their box (or to spawn if they have none) and deletes the temporary worlds. Players who were inside but offline are sent to their box when they next join.

Everything can also be typed, which is the only way from the console:

| Command | Description |
|---------|-------------|
| `/boxadmin areas edit start <seed\|random\|same> [biome style\|same] [area]` | Starts work on an area. `same` keeps the seed or biome style of the area named. |
| `/boxadmin areas edit go [nether]` | Goes to the area being worked on. From the console it just makes the world. |
| `/boxadmin areas edit discard confirm` | Throws away the area being worked on. |

The permission is `boxed.admin.areas.edit`.

### Placing structures automatically

`/boxadmin areas structures auto` places structures on the workshop's land for you. A player gets a dialog with a slider for each kind of structure; from the console, or to ask for more than ten, name them: `/boxadmin areas structures auto village:3 mansion igloo:2 bee`. With nothing after `auto` the console lists what there is.

The dialog has a tick box, on by default, for **a small structure in every biome that has none**; on the command it is the word `biomes`, alone or with names: `/boxadmin areas structures auto biomes village:2`. After everything you asked for is placed, each biome of the box that still has nothing standing on it gets one small structure that belongs there (a camp, a ruined portal, a shipwreck, an igloo, one of Boxed's own pieces), so that no part of the land is bare. Biomes where nothing small fits, or that have no room, are listed at the end.

Each kind is marked from `requirements.yml`:

* **needed** - some advancement cannot be earned without it,
* **helps** - it is one way to earn an advancement, or brings a mob that one needs,
* **no effect on score**.

They are placed in this order: one of everything that is needed, then one of everything that helps, then one of the rest, and only then the repeats, a round at a time. So asking for 200 villages does not stop the mansion being placed.

Where each one goes:

* in a biome it belongs in (a jungle temple in jungle, an igloo on snow), taken from the game's own rules in `structure-places.yml`, which you can edit,
* inside the box, clear of other structures and of the place a new box starts,
* nearest the middle if it is needed or helps, anywhere if it does not affect the score,
* a group such as `village` uses whichever kind suits the land, and a kind that is not there yet before a second of the same.

Structures under the ground (ancient city, trial chambers, mineshaft, stronghold) can share a place with ones on top. Anything with nowhere to go is left out and reported with the reason. Nothing is undone automatically: use `/boxadmin areas structures remove <number>`.

### Biome styles

A box is small, so Boxed lays chosen biomes out around the middle of it to give players variety: snow, ice, desert, jungle and their plants and animals, all within reach. A biome style is a file that says how. The styles that come with Boxed are:

| Style | File | What it does |
|-------|------|--------------|
| `original` | `biomes.yml` | Each quarter of the box (north-east, south-east, north-west, south-west) has its own list of biomes by distance from the middle. The edges between biomes are straight. |
| `natural` | `biomes/natural.yml` | The same biomes as `original`, with the edges blended so that there are no straight lines. |
| `rings` | `biomes/rings.yml` | Biomes in rings around the middle, the same all the way round. |
| `random` | `biomes/random.yml` | Patches of biomes picked at random from a list. |
| `none` | `biomes/none.yml` | No chosen biomes. Every box has the biomes the seed has at that place. New areas made in the workshop start with this, and biomes are added as patches. |

To make your own style, copy one of the files in the `biomes` folder, give it a new name and change it. It then appears in the workshop under that name. An area uses a style through its `biomes` setting in `areas.yml`, for example `biomes: biomes/natural.yml`.

A style file has a `distribution` section with a part for the `overworld` and a part for the `nether`. Each part uses one of:

* `north-east`, `south-east`, `north-west` and `south-west` - a list for each quarter of the box.
* `rings` - one list used all the way round.
* `patches` - a `size` in blocks and a list of `biomes`. Each patch gets one of the biomes at random. The patch in the middle always gets the first in the list. List a biome twice to make it twice as common.

The lists for quarters and rings are entries of `distance:BIOME`. The distance is a fraction of the area's radius (`world.area-radius` in `config.yml`), so `1.0` is the edge of the biggest possible box, and biomes can be set as far as `2.0`. `CUSTOM` means "leave the biome the seed has".

`blend` at the top of the file is how many blocks the edges between biomes wander. `0`, or leaving it out, gives straight edges.

Biomes are fixed when the land is generated. Changing a style does nothing to an area that is already built until you run `/boxadmin areas rebuild <area> regenerate` and restart.

### structures.yml
This file records which Minecraft structures should be placed in each new player's box when their area is first created. Structures are stored relative to the island center and are placed in overworld (`normal`) and nether sections.

Admins can place structures in-game using the `/boxadmin place` command:

```
/boxadmin place <structure> [x y z] [ROTATION] [MIRROR] [NO_MOBS]
```

| Argument | Description |
|----------|-------------|
| `<structure>` | Minecraft structure name (tab-complete to see available structures) |
| `[x y z]` | Coordinates where the structure should be placed. Use `~` for the current position. For `y` you can also use `ground` to sit the structure on the highest solid block, ignoring water and trees (the sea bed at sea), or `surface` for the top of whatever is there (the water surface at sea). Add an offset to sink or raise it, for example `ground-1` or `surface+3`. |
| `[ROTATION]` | Optional rotation: `NONE`, `CLOCKWISE_90`, `CLOCKWISE_180`, `COUNTERCLOCKWISE_90` |
| `[MIRROR]` | Optional mirror: `NONE`, `LEFT_RIGHT`, `FRONT_BACK` |
| `[NO_MOBS]` | Optional flag to suppress mob spawning from this structure |

To undo the last placed structure: `/boxadmin place undo`

The same command works in [the area workshop](#adding-structures), where the structure is listed with the area being worked on instead.

The structure is saved to the structures file of the area you are in and will be placed in all future boxes of that area. You do not need to be in a box: use `/boxadmin areas tp <area>` to go to an area's land before anyone has a box there. Operators, and players with the Border addon's `boxed.border.bypass` permission, can walk around outside a box; other admins are put in spectator mode.


## Using a Custom Map as the Seed

Boxed does **not** have an "import map" button, but because of how it works you can still get your own custom terrain into player boxes. This section explains how.

### How seeding actually works

Boxed uses two worlds:

1. A hidden **seed world** — `<worldname>/seed` (overworld) and `<worldname>/seed_nether` (nether). This is a normal world generated from the numeric world seed.
2. The **game world** — `<worldname>` and `<worldname>_nether` — that players actually play in.

The **first time** the server starts, Boxed reads the chunks around the centre of the seed world and saves them, with their biomes, as template files: `plugins/BentoBox/addons/Boxed/areas/default/normal.bxt` and `nether.bxt`. Each player's box is then served a copy of that terrain from the template. The seed world is unloaded once the templates are built and is not loaded again.

Two facts make custom maps possible:

* The templates are built from the seed world **on disk**, so anything you change in the seed world can be turned into new templates.
* The templates **copy the seed world's biomes as-is**. There is no biome remapping, so whatever biomes are in the seed world are what players get.

**To rebuild the templates** after changing the seed world, run `/boxadmin areas rebuild default` and restart the server (or stop the server, delete the `.bxt` files and start it again). The seed world's saved chunks are read again and anything not yet generated is generated.

Two limits to keep in mind:

* The seed-world centre is fixed at **x = 0, z = 0** (y ≈ 64). Your custom content must be built around 0,0.
* Only a square of radius **island distance** (the `world.island-distance` value, default 320 → a 640 × 640 area) around 0,0 is copied. Anything outside that is just the surrounding seas and is never used.
* Once a game-world chunk has been generated and saved to disk, it is loaded from disk and is **no longer** taken from the seed world. So changing the seed world only affects boxes/areas that have **not yet been generated**. To push changes into already-explored areas you must regenerate those game-world chunks (see methods below).

> **Always back up your worlds before trying any of this.** These are unsupported, manual techniques.

### Method 1 — Match an existing world's seed (easiest)

If you just want the same *terrain* as a world you already like, set Boxed's seed to that world's numeric seed.

1. Find the seed of the world you like (`/seed` in that world).
2. In `config.yml` set:
   ```yaml
   world:
     generator:
       seed: <that-number>
   ```
3. Optionally enable vanilla structures with `world.allow-structures: true`.
4. Start with **fresh** Boxed worlds (the seed cannot be changed mid-game — delete the Boxed worlds and database, or set this up before first boot).

Notes: this reproduces vanilla terrain for that seed. Boxed still applies its own biome overlay (`biomes.yml`) to the box area, and structures only appear if `world.allow-structures` is enabled. This does **not** let you import hand-built creations — for that use Method 2 or 3.

### Method 2 — Edit the seed world by hand

You can go into the seed world and build, paste, or remove whatever you like.

1. Use a world-management plugin (e.g. Multiverse) to load and teleport into `<worldname>/seed`. It is not loaded by default.
2. Build or WorldEdit/paste your changes **around 0,0**, within the island-distance radius.
3. Stop the server, delete the `.bxt` template files (see above) and start it again. Boxed rebuilds the templates from the seed world, so your edits appear in any box that is generated **after** the restart.

To apply your edits to boxes/areas that already exist, you must regenerate those game-world chunks while leaving the seed world untouched — for example by deleting the relevant region files in `<worldname>` / `<worldname>_nether`, or by resetting/deleting the affected islands so BentoBox reaps their region files (see [Reclaiming Disk Space](#reclaiming-disk-space-deleted-island-chunks)). When the chunks regenerate they are re-copied from the seed world, which is the source of truth.

### Method 3 — Drop in your own world as the seed

This replaces the generated seed world with a world you built or downloaded.

1. Build or obtain a normal (vanilla) Minecraft world. Arrange the terrain you want **centred on 0,0**, covering at least the island-distance radius (default 320 blocks in every direction from 0,0).
2. Stop the server.
3. Copy your world's region files into Boxed's seed world folders, replacing what's there:
   * Overworld: your `region/` → `<worldname>/seed/region/`
   * Nether: your `DIM-1/region/` → `<worldname>/seed_nether/region/`
4. Delete the game-world folders and the `.bxt` template files so they are rebuilt from your new seed world on next boot:
   * `<worldname>` and `<worldname>_nether`
   * `plugins/BentoBox/addons/Boxed/areas/default/*.bxt`
   * Leave the seed worlds (`<worldname>/seed`, `<worldname>/seed_nether`) in place.
5. Start the server. Boxed copies your imported chunks — terrain **and biomes** — into the freshly generated game world.

Biomes: because the game world copies the seed world's biomes unchanged, your imported biomes carry over automatically. The `biomes.yml` overlay only affects chunks that Boxed *generates*; it does not touch the pre-existing chunks you dropped in, so your map's biomes are preserved as-is.

### Tips and gotchas

* The copy radius is `world.island-distance`. If you increase it, your custom content must cover the larger area.
* BentoBox's native region cleanup never touches the seed worlds, so your custom terrain is safe. If you run a third-party chunk-cleaner like Regionerator, exempt the seed worlds (see [Reclaiming Disk Space](#reclaiming-disk-space-deleted-island-chunks)) or your custom seed terrain may be deleted and boxes will stop matching.
* All boxes share the same captured terrain, so every player gets the same custom map layout.


## Flags

Boxed registers two flags unique to this gamemode.

### ALLOW_MOVE_BOX (World Setting)
Controls whether box-moving via ender pearl is enabled at all in this world. This is a world-level toggle visible in the BentoBox admin settings.

* **Type:** World Setting
* **Default:** Enabled

### MOVE_BOX (Protection Flag)
Controls which rank of island member is allowed to move the box by throwing ender pearls from within it. Only shown and active when `ALLOW_MOVE_BOX` is enabled.

* **Type:** Protection (Island Setting)
* **Default:** Owner only
* **Icon:** Composter

Players can find this setting under `/box settings` (look for the Composter icon).


## Placeholders

The following PlaceholderAPI placeholders are registered by Boxed:

| Placeholder | Description |
|-------------|-------------|
| `%boxed_island_advancements%` | The number of advancements earned by the player's island (based on the player's island membership). |
| `%boxed_visited_island_advancements%` | The number of advancements earned by the island the player is currently standing on. |


## Boxed's own advancements

Boxed comes with about 300 advancements on top of the game's own, in ten tabs of their own (building, caving, collection, combat, exploration, livestock, nether structures, ocean, redstone and villages) and in the game's tabs. They used to be a separate data pack. Now Boxed gives them to the server itself when it starts, so there is nothing to install and nothing is added to your world folder.

Each one grows the box by `settings.unknown-advancement-increase` in `advancements.yml` (1 by default) unless you list it there with a score of its own, by the part of its name after the colon, for example `ocean/riptide`.

### Removing some

The jar holds more advancements than Boxed uses: 415 in all. The `removed` list in `advancements.yml` names the ones that are left out, and it starts with 113 on it:

* **The forestry tab.** Almost all of it could be earned with the tree a new box starts with.
* **Things that only have to be made**, such as a torch, a chest or a piston. A box is a column of land from the sky to bedrock, so even a tiny one has wood, stone and ore, and these could all be earned before the box had grown at all.
* **Copies of the game's own advancements.** These were earned twice for the same thing.

An advancement on the list is not given to the server, so it cannot be earned and does not show. Anything that followed on from it follows on from the one before instead. To bring one back, take its line off the list. To remove another, add its whole id, for example `bentobox:ocean/riptide`. The first advancement of a tab can only be removed along with everything else in the tab, which removes the tab.

`/boxadmin areas check <area>` lists every advancement by the box size that brings it within reach, which is how to find ones that are too easy.

### Changing them or adding your own

Advancements are JSON files in the format of Minecraft 26.3. Put a file in Boxed's folder to add an advancement or replace one of Boxed's:

```
plugins/BentoBox/addons/Boxed/advancements/<namespace>/<tab>/<name>.json
```

For example `advancements/bentobox/ocean/riptide.json` replaces Boxed's `bentobox:ocean/riptide`, and `advancements/myserver/quests/first.json` adds `myserver:quests/first`. The files Boxed comes with are inside its jar, in the `advancements` folder, if you want one to start from. Restart the server, or run `/minecraft:reload`, to pick up changes.

Some things to know:

* **Lists.** A data pack can have tags, such as "every kind of boot". Boxed cannot make tags without a data pack, so it keeps lists of its own in `advancements/tags/item`, `tags/block` and `tags/entity_type`. Where an advancement says `"items": "#bentobox:boots"`, Boxed writes the list out in full before the server sees it. A list can name other lists and the game's own tags. You can add lists of your own in the same folders.
* **An advancement the server already has is left alone.** If a data pack provides an advancement with the same name, the data pack's is used.
* **Three are given by Boxed, not the game:** `caving/dripstone`, `caving/in_gravel` and `nether_structures/loot_bastion`. The game can only check the kind of damage or the loot in a chest for advancements that come from a data pack.
* **A mistake in a file** is reported in the console when Boxed starts, and the other advancements still load.

## Reclaiming Disk Space (Deleted Island Chunks)

**As of BentoBox 3.16.1, BentoBox reclaims disk space natively — you no longer need a third-party plugin for this.** (The region-file housekeeping sweep was added in 3.15.0; admin deletes were routed through it in 3.16.1.)

### Boxed cleans up its own boxes

When a box is deleted or reset, Boxed puts its land back the way it was: every chunk of the box's position that has been generated, in the overworld and the Nether, is compared with the area's template and anything different is restored. Structures, mobs and dropped items are removed too. This is done a little each tick and takes around a minute for a well-explored box. When it finishes, the console says so and the position is free for a new box, which gets its structures placed afresh. Boxes waiting to be cleaned when the server stops are picked up when it starts again.

This does not depend on the region-file housekeeping described below, which Boxed worlds rarely benefit from: neighbouring box positions share region files, so a region can almost never be deleted while any neighbour is in use. The housekeeping is still safe to leave on.

### How BentoBox housekeeping works

When an island is deleted or reset, BentoBox does **not** wipe blocks immediately. Instead it *soft-deletes* the island: the owner is cleared, the box is locked, and the island is flagged `deletable` in the database. The actual world data is reclaimed later by deleting the `.mca` region files from disk — far cheaper than regenerating chunks block-by-block.

A background **housekeeping sweep** does the reaping automatically. It is on by default:

| Setting (BentoBox `config.yml`) | Default | Description |
|---------|---------|-------------|
| `island.deletion.housekeeping.deleted-sweep.enabled` | `true` | Reaps region files for islands BentoBox itself soft-deleted (e.g. `/box reset`, admin delete). Never touches active or unvisited islands. |
| `island.deletion.housekeeping.deleted-sweep.interval-hours` | `24` | How often the deleted-island sweep runs. |
| `island.deletion.housekeeping.age-sweep.enabled` | `false` | Opt-in: also reaps region files older than `min-age-days`, even if never reset. Use to reclaim abandoned boxes. |
| `island.deletion.housekeeping.age-sweep.min-age-days` | `60` | Minimum age before the age-based sweep will reap a region. |

A region is only reaped if **every** island overlapping it is deletable — a single active neighbour protects the whole region. To reap immediately instead of waiting for the next sweep, run:

```
/boxadmin purge deleted
```

### Your seed worlds are safe

The sweep only scans gamemode island worlds and only the region files belonging to **deletable islands**. Boxed's seed worlds (`boxed_world/seed`, `boxed_world/seed_nether`) contain no islands, so they are never scanned and never reaped — your captured seed terrain is left intact. No exemption configuration is required.

> The old advice to set `deletion.keep-previous-island-on-reset` no longer applies — that setting is ignored in current BentoBox; deletion is handled by the housekeeping sweep described above.

### Regionerator (legacy / optional)

You can still run [Regionerator](https://github.com/Jikoo/Regionerator) if you prefer, but it is no longer necessary for Boxed. If you do use it, exempt the seed worlds so it doesn't delete the terrain the templates are built from. Add these entries to the `worlds` section of the Regionerator config:

```yaml
worlds:
  boxed_world/seed:
    days-till-flag-expires: -1
  boxed_world/seed_nether:
    days-till-flag-expires: -1
  default:
    days-till-flag-expires: 0
```


