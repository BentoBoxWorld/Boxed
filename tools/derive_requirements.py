#!/usr/bin/env python3
"""Works out what each of Boxed's own advancements needs, for requirements.yml.

The advancements that come with Boxed are JSON files. This reads what each one asks for
and traces it back to things that the reach check can see in an area's land: blocks,
mobs, biomes and structures. Items are traced through the game's own recipes and loot
tables, so "have a cake" becomes wheat, sugar cane, a cow and a chicken.

It is a model, not the truth: it takes the simplest way of making each thing, ignores
tools and enchanting, and cannot follow everything. What it could not work out is listed
at the end of its output so that those entries can be written by hand.

Usage: derive_requirements.py <vanilla data/minecraft folder> <Boxed advancements folder>
The vanilla folder is data/minecraft from the server jar of the Minecraft version in use.
It prints the YAML for the 'advancements' section of requirements.yml.
"""
import glob
import json
import os
import re
import sys

VANILLA = sys.argv[1]
BOXED = sys.argv[2]


def bare(name):
    return name.replace('minecraft:', '')


def load(path):
    with open(path) as f:
        return json.load(f)


# ---------------------------------------------------------------- the game's data

BLOCKS = {os.path.basename(f)[:-5] for f in glob.glob(VANILLA + '/loot_table/blocks/*.json')}
TAGS = {}
for kind in ('item', 'block', 'entity_type'):
    for f in glob.glob(f'{VANILLA}/tags/{kind}/**/*.json', recursive=True):
        name = os.path.relpath(f, f'{VANILLA}/tags/{kind}')[:-5]
        TAGS[(kind, 'minecraft:' + name)] = [v['id'] if isinstance(v, dict) else v for v in load(f)['values']]
for kind in ('item', 'block', 'entity_type'):
    for f in glob.glob(f'{BOXED}/tags/{kind}/*.json'):
        TAGS[(kind, 'bentobox:' + os.path.basename(f)[:-5])] = load(f)['values']


def expand(kind, tag, seen=()):
    out = []
    for v in TAGS.get((kind, tag), []):
        if v.startswith('#'):
            if v[1:] not in seen:
                out += expand(kind, v[1:], seen + (tag,))
        else:
            out.append(bare(v))
    return list(dict.fromkeys(out))


def items_named(obj):
    """Every item a loot table entry can give."""
    found = set()
    if isinstance(obj, dict):
        if obj.get('type', '').endswith(':item') and 'name' in obj:
            found.add(bare(obj['name']))
        for v in obj.values():
            found |= items_named(v)
    elif isinstance(obj, list):
        for v in obj:
            found |= items_named(v)
    return found


BLOCK_DROPS = {}
for f in glob.glob(VANILLA + '/loot_table/blocks/*.json'):
    block = os.path.basename(f)[:-5]
    for item in items_named(load(f)):
        if item != block:
            BLOCK_DROPS.setdefault(item, set()).add(block)
MOB_DROPS = {}
for f in glob.glob(VANILLA + '/loot_table/entities/**/*.json', recursive=True):
    mob = os.path.relpath(f, VANILLA + '/loot_table/entities')[:-5].split('/')[0]
    for item in items_named(load(f)):
        MOB_DROPS.setdefault(item, set()).add(mob)
FISHED = items_named(load(VANILLA + '/loot_table/gameplay/fishing/fish.json'))
BARTERED = items_named(load(VANILLA + '/loot_table/gameplay/piglin_bartering.json'))

RECIPES = {}
for f in glob.glob(VANILLA + '/recipe/*.json'):
    r = load(f)
    result = r.get('result')
    if isinstance(result, dict) and 'id' in result:
        RECIPES.setdefault(bare(result['id']), []).append(r)

NETHER_MOBS = {'blaze', 'ghast', 'piglin', 'piglin_brute', 'hoglin', 'zoglin', 'magma_cube', 'strider',
               'wither_skeleton', 'zombified_piglin', 'wither'}
END_MOBS = {'ender_dragon', 'shulker'}

# Things the tracing cannot work out, or gets wrong, written by hand. A value is a list of
# needs, all of which must be met. None means it cannot be had in Boxed.
BY_HAND = {
    'water_bucket': ['set:iron', 'block:water'],
    'lava_bucket': ['set:iron', 'block:lava || nether-block:lava'],
    'milk_bucket': ['set:iron', 'entity:cow|goat|mooshroom'],
    'powder_snow_bucket': ['set:iron', 'block:powder_snow'],
    'bucket': ['set:iron'],
    'iron_ingot': ['set:iron'],
    'iron_nugget': ['set:iron'],
    'gold_ingot': ['set:gold'],
    'gold_nugget': ['set:gold'],
    'copper_ingot': ['set:copper'],
    'redstone': ['set:redstone'],
    'stick': ['set:wood'],
    'charcoal': ['set:wood'],
    'coal': ['set:fuel'],
    'glass': ['set:glass'],
    'leather': ['set:leather'],
    'emerald': ['set:villager || block:emerald_ore|deepslate_emerald_ore'],
    'experience_bottle': ['set:villager'],
    'enchanted_book': ['after:story/enchant_item'],
    'name_tag': ['set:villager || block:water'],
    'saddle': ['set:villager || block:water'],
    'nautilus_shell': ['entity:drowned || block:water'],
    'trident': ['entity:drowned'],
    'heart_of_the_sea': ['structure:shipwreck/*|underwater_ruin/*'],
    'totem_of_undying': ['structure:woodland_mansion/*'],
    'elytra': None,
    'dragon_egg': None,
    'dragon_breath': None,
    'dragon_head': None,
    'shulker_shell': None,
    'chorus_fruit': None,
    'chorus_flower': None,
    'end_stone': None,
    'nether_star': ['after:nether/summon_wither'],
    'netherite_ingot': ['after:nether/obtain_ancient_debris', 'set:gold'],
    'netherite_scrap': ['after:nether/obtain_ancient_debris'],
    'blaze_rod': ['after:nether/obtain_blaze_rod'],
    'ender_pearl': ['entity:enderman'],
    'slime_ball': ['entity:slime || entity:panda'],
    'honey_bottle': ['set:bees', 'set:glass'],
    'honeycomb': ['set:bees'],
    'obsidian': ['after:story/form_obsidian'],
    'crying_obsidian': ['set:crying-obsidian'],
    'potion': ['set:glass', 'block:water'],
    'written_book': ['block:sugar_cane', 'set:leather', 'entity:chicken', 'entity:squid|glow_squid'],
    'enchanted_golden_apple': ['structure:*'],
    'music_disc': ['entity:creeper', 'entity:skeleton'],
    'diamond': ['after:story/mine_diamond'],
    'player_head': None,
    'bell': ['set:villager'],
    'sponge': None,
    'wet_sponge': None,
    'budding_amethyst': None,
    'egg': ['entity:chicken'],
    'blue_egg': ['entity:chicken'],
    'brown_egg': ['entity:chicken'],
    'cod_bucket': ['set:iron', 'entity:cod'],
    'salmon_bucket': ['set:iron', 'entity:salmon'],
    'pufferfish_bucket': ['set:iron', 'entity:pufferfish'],
    'tropical_fish_bucket': ['set:iron', 'entity:tropical_fish'],
    'axolotl_bucket': ['set:iron', 'entity:axolotl'],
    'tadpole_bucket': ['set:iron', 'entity:frog'],
    'turtle_scute': ['entity:turtle', 'block:seagrass'],
    'armadillo_scute': ['entity:armadillo'],
    'goat_horn': ['entity:goat'],
    'echo_shard': ['structure:ancient_city/*'],
    'trial_key': ['structure:trial_chambers/*'],
    'filled_map': ['block:sugar_cane', 'set:iron', 'set:redstone'],
    'globe_banner_pattern': ['set:villager'],
    'chainmail_boots': ['set:villager'],
    'chainmail_leggings': ['set:villager'],
    'iron_horse_armor': ['structure:*'],
    'golden_horse_armor': ['structure:* || nether-structure:*'],
    'diamond_horse_armor': ['structure:* || nether-structure:*'],
    'lingering_potion': None,
    'wheat': ['block:short_grass|tall_grass|wheat|hay_block|fern'],
    'wheat_seeds': ['block:short_grass|tall_grass|wheat|fern'],
    'bread': ['block:short_grass|tall_grass|wheat|hay_block|fern'],
    'hay_block': ['block:short_grass|tall_grass|wheat|hay_block|fern'],
    'sugar': ['block:sugar_cane || set:bees || entity:witch'],
    'paper': ['block:sugar_cane'],
    'book': ['block:sugar_cane', 'set:leather'],
    'bone_meal': ['entity:skeleton || block:bone_block || nether-block:bone_block'],
    'bone': ['entity:skeleton || block:bone_block || nether-block:bone_block'],
    'string': ['entity:spider|cave_spider|cat || block:cobweb'],
    'feather': ['entity:chicken|parrot'],
    'gunpowder': ['entity:creeper|witch || nether-entity:ghast'],
    'piglin_banner_pattern': ['nether-structure:bastion/*'],
    'netherite_upgrade_smithing_template': ['nether-structure:bastion/*'],
}
STRUCTURES = {
    'village_plains': 'village/plains/*', 'village_desert': 'village/desert/*',
    'village_savanna': 'village/savanna/*', 'village_snowy': 'village/snowy/*', 'village_taiga': 'village/taiga/*',
    'pillager_outpost': 'pillager_outpost/*', 'shipwreck': 'shipwreck/*', 'shipwreck_beached': 'shipwreck/*',
    'ocean_ruin_cold': 'underwater_ruin/*', 'ocean_ruin_warm': 'underwater_ruin/*',
    'ruined_portal': 'ruined_portal/*', 'igloo': 'igloo/*', 'ancient_city': 'ancient_city/*',
    'mansion': 'woodland_mansion/*', 'trail_ruins': 'trail_ruins/*', 'trial_chambers': 'trial_chambers/*',
    'bastion_remnant': 'NETHER:bastion/*', 'nether_fossil': 'NETHER:nether_fossils/*', 'end_city': None,
    'fortress': 'FORTRESS', 'stronghold': None, 'monument': 'monument/*', 'mineshaft': 'mineshaft/*',
    'mineshaft_mesa': 'mineshaft_mesa/*', 'desert_pyramid': 'desert_pyramid/*', 'jungle_pyramid': 'jungle_pyramid/*',
    'swamp_hut': 'swamp_hut/*', 'buried_treasure': 'buried_treasure/*',
}
NETHER_BIOMES = {'nether_wastes', 'soul_sand_valley', 'crimson_forest', 'warped_forest', 'basalt_deltas'}
END_BIOMES = {'the_end', 'end_highlands', 'end_midlands', 'small_end_islands', 'end_barrens'}

UNKNOWN = []


class Never(Exception):
    pass


def mob_need(mobs):
    mobs = [m for m in mobs if m not in END_MOBS]
    if not mobs:
        raise Never('only comes from the End, and there is no End in Boxed')
    over = [m for m in mobs if m not in NETHER_MOBS]
    nether = [m for m in mobs if m in NETHER_MOBS]
    parts = []
    if over:
        parts.append('entity:' + '|'.join(sorted(over)))
    if nether:
        parts.append('nether-entity:' + '|'.join(sorted(nether)))
    return ' || '.join(parts)


def block_need(blocks):
    names = '|'.join(sorted(blocks))
    # A block can be in either world. The Nether only counts once it has been reached.
    return f'block:{names} || nether-block:{names}'


MEMO = {}


class Loop(Never):
    """Tracing came back to something it was already tracing."""


def item_needs(item, trail=()):
    """The needs for having an item: a list, all of which must be met. Raises Never."""
    item = bare(item)
    if item in MEMO:
        if isinstance(MEMO[item], Exception):
            raise MEMO[item]
        return MEMO[item]
    if item in trail or len(trail) > 8:
        raise Loop('loop')
    try:
        result = trace(item, trail)
    except Loop:
        # Not remembered: it may be traceable when come at from somewhere else
        raise
    except Never as e:
        MEMO[item] = e
        raise
    MEMO[item] = result
    return result


def trace(item, trail):
    if re.fullmatch(r'netherite_(sword|pickaxe|axe|shovel|hoe|helmet|chestplate|leggings|boots|spear)', item):
        # Made from diamond gear with a template that only a bastion has
        return ['after:story/mine_diamond', 'after:nether/obtain_ancient_debris', 'set:gold',
                'nether-structure:bastion/*']
    if re.search(r'(_planks|_log|_wood|_stem|_hyphae)$', item) or item in ('bamboo_block', 'stripped_bamboo_block'):
        # Any wood will do for most things, and one kind is as good as another here
        return ['set:wood']
    if 'copper' in item and not item.endswith('_ore') and item != 'raw_copper':
        # Copper things are made from copper, and weather with time
        return ['set:copper'] + (['set:bees'] if item.startswith('waxed_') else [])
    for key in (item, re.sub(r'^music_disc_.*', 'music_disc', item)):
        if key in BY_HAND:
            if BY_HAND[key] is None:
                raise Never('only comes from the End, or cannot be had in survival')
            return list(BY_HAND[key])
    sources = []
    if item in BLOCK_DROPS:
        sources.append(block_need(BLOCK_DROPS[item] | ({item} if item in BLOCKS else set())))
    if item in MOB_DROPS:
        try:
            sources.append(mob_need(MOB_DROPS[item]))
        except Never:
            pass
    if item in FISHED:
        sources.append('block:water')
    best = None
    for recipe in RECIPES.get(item, []):
        try:
            needs = recipe_needs(recipe, trail + (item,))
        except Never:
            continue
        if best is None or len(needs) < len(best):
            best = needs
    if sources:
        # Dropped by something, or made if making it is as simple
        return [merge(sources + (best if best is not None and len(best) == 1 else []))]
    if item in BLOCKS:
        # Something that is found lying about, or made
        found = block_need({item})
        if best is None:
            return [found]
        if len(best) == 1:
            return [found + ' || ' + best[0]]
    if best is not None:
        return best
    if item in BARTERED:
        return ['nether-entity:piglin', 'set:gold']
    if RECIPES.get(item):
        # Every recipe led back here
        raise Loop('loop')
    UNKNOWN.append(item)
    raise Never('nothing is known about how to get ' + item)


def recipe_needs(recipe, trail):
    ingredients = []
    for key in ('ingredient', 'base', 'addition', 'template', 'input', 'material'):
        if key in recipe:
            ingredients.append(recipe[key])
    ingredients += recipe.get('ingredients', [])
    ingredients += list(recipe.get('key', {}).values())
    needs = []
    for ingredient in ingredients:
        for need in ingredient_needs(ingredient, trail):
            if need not in needs:
                needs.append(need)
    if not ingredients:
        raise Never('a recipe with nothing in it')
    return needs


def ingredient_needs(ingredient, trail):
    if ingredient in ('#minecraft:planks', '#minecraft:logs', '#minecraft:logs_that_burn', '#minecraft:wooden_slabs',
                      '#minecraft:wooden_tool_materials'):
        return ['set:wood']
    options = ingredient if isinstance(ingredient, list) else [ingredient]
    items = []
    for o in options:
        items += expand('item', o[1:]) if o.startswith('#') else [bare(o)]
    best = None
    single = []
    for item in dict.fromkeys(items):
        try:
            needs = item_needs(item, trail)
        except Never:
            continue
        if len(needs) == 1:
            single.append(needs[0])
        if best is None or len(needs) < len(best):
            best = needs
    if best is None:
        raise Never('no way to get any of ' + ', '.join(items[:4]))
    if len(best) == 1 and single:
        # Any one of several simple things will do
        merged = merge(single)
        return [merged]
    return best


def merge(needs):
    """Joins needs that are alternatives into one, putting the names of each kind together."""
    by_kind = {}
    other = []
    for need in needs:
        for part in need.split(' || '):
            m = re.fullmatch(r'((?:nether-)?(?:block|entity|biome|structure)):([^ *]+)', part)
            if m:
                names = by_kind.setdefault(m.group(1), [])
                for n in m.group(2).split('|'):
                    if n not in names:
                        names.append(n)
            elif part not in other:
                other.append(part)
    parts = [kind + ':' + '|'.join(sorted(names)) for kind, names in by_kind.items()] + other
    return ' || '.join(parts)


# ---------------------------------------------------------------- an advancement

def items_of(predicate):
    """The item names an item predicate allows, or None if it allows anything."""
    v = predicate.get('items') if isinstance(predicate, dict) else None
    if v is None:
        return None
    out = []
    for o in v if isinstance(v, list) else [v]:
        out += expand('item', o[1:]) if o.startswith('#') else [bare(o)]
    return out


def any_item(names):
    """One of these items will do."""
    single = []
    best = None
    reason = None
    for name in names:
        try:
            needs = item_needs(name)
        except Never as e:
            reason = e
            continue
        if len(needs) == 1:
            single.append(needs[0])
        if best is None or len(needs) < len(best):
            best = needs
    if best is None:
        raise reason or Never('nothing to have')
    return [merge(single)] if len(best) == 1 else best


def entity_types(condition):
    """The mobs an entity condition allows, or None if it does not say."""
    found = []

    def walk(o):
        if isinstance(o, dict):
            t = o.get('minecraft:entity_type')
            if t is not None:
                for v in t if isinstance(t, list) else [t]:
                    found.extend(expand('entity_type', v[1:]) if v.startswith('#') else [bare(v)])
            for k, v in o.items():
                if k not in ('minecraft:vehicle', 'minecraft:passenger', 'minecraft:targeted_entity'):
                    walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(condition)
    return list(dict.fromkeys(found)) or None


def location_needs(condition):
    """Needs that come from where something has to be: biomes, structures, blocks, dimension."""
    needs = []

    def walk(o):
        if isinstance(o, dict):
            if 'biomes' in o:
                v = o['biomes']
                names = [bare(b) for b in (v if isinstance(v, list) else [v])]
                if all(n in END_BIOMES for n in names):
                    raise Never('needs the End, and there is no End in Boxed')
                over = [n for n in names if n not in NETHER_BIOMES and n not in END_BIOMES]
                nether = [n for n in names if n in NETHER_BIOMES]
                parts = (['biome:' + '|'.join(over)] if over else []) + (
                    ['nether-biome:' + '|'.join(nether)] if nether else [])
                needs.append(' || '.join(parts))
            if 'structures' in o:
                v = o['structures']
                names = [bare(s) for s in (v if isinstance(v, list) else [v])]
                parts = []
                for n in names:
                    s = STRUCTURES.get(n)
                    if s == 'FORTRESS':
                        parts.append('nether-block:nether_bricks')
                    elif s and s.startswith('NETHER:'):
                        parts.append('nether-structure:' + s[7:])
                    elif s:
                        parts.append('structure:' + s)
                if not parts:
                    raise Never('needs a structure that cannot be placed in a box: ' + ', '.join(names))
                needs.append(merge(parts))
            pos = o.get('position', {}).get('y', {}) if isinstance(o.get('position'), dict) else {}
            if isinstance(pos, dict) and pos.get('min', 0) > 400:
                raise Never('needs to fly, and wings only come from the End')
            if o.get('dimension') in ('minecraft:the_end',):
                raise Never('needs the End, and there is no End in Boxed')
            if o.get('dimension') == 'minecraft:the_nether':
                needs.append('after:story/enter_the_nether')
            if 'block' in o and isinstance(o['block'], dict) and 'blocks' in o['block']:
                needs.extend(block_names_needs(o['block']['blocks']))
            if o.get('type') == 'minecraft:match_block' and 'blocks' in o:
                needs.extend(block_names_needs(o['blocks']))
            if o.get('type') == 'minecraft:match_tool':
                names = items_of(o.get('predicate', {}))
                if names:
                    needs.extend(any_item(names))
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(condition)
    return needs


def block_names_needs(v):
    names = []
    for o in v if isinstance(v, list) else [v]:
        names += expand('block', o[1:]) if o.startswith('#') else [bare(o)]
    # A block that is placed or stood on has to be had as an item first
    return any_item(names)


def equipment_needs(condition):
    needs = []

    def walk(o):
        if isinstance(o, dict):
            eq = o.get('minecraft:equipment')
            if isinstance(eq, dict):
                for predicate in eq.values():
                    names = items_of(predicate)
                    if names:
                        needs.extend(any_item(names))
                    if 'predicates' in predicate and any('enchant' in k for k in predicate['predicates']):
                        needs.append('after:story/enchant_item')
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(condition)
    return needs


STATS = {
    'eat_cake_slice': 'ITEM:cake', 'tune_noteblock': 'ITEM:note_block', 'pot_flower': 'ITEM:flower_pot',
    'interact_with_campfire': 'ITEM:campfire', 'bell_ring': ['set:villager'], 'time_since_rest': [],
}
PROJECTILES = {
    'arrow': ['after:adventure/shoot_arrow'],
    'spectral_arrow': ['after:adventure/shoot_arrow', 'nether-block:glowstone'],
    'trident': ['entity:drowned'], 'llama_spit': ['entity:llama|trader_llama'],
    'evoker_fangs': ['structure:woodland_mansion/*'], 'fireball': ['nether-entity:ghast'],
    'small_fireball': ['nether-entity:blaze'], 'shulker_bullet': None,
}
BOATS = set(expand('entity_type', 'minecraft:boat')) | {'boat', 'chest_boat'}


def stats_needs(condition):
    """Needs from statistics a player must have: things used, mined or done."""
    needs = []

    def walk(o):
        if isinstance(o, dict):
            for stat in o.get('stats', []) if isinstance(o.get('stats'), list) else []:
                kind = bare(stat.get('type', ''))
                name = bare(stat.get('stat', ''))
                if kind == 'used':
                    needs.extend(item_needs(name))
                elif kind == 'mined':
                    needs.append(block_need({name}))
                elif kind == 'custom':
                    how = STATS.get(name)
                    if isinstance(how, str):
                        needs.extend(item_needs(how[5:]))
                    elif how is None:
                        UNKNOWN.append('statistic ' + name)
                    else:
                        needs.extend(how)
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(condition)
    return needs


def damage_needs(damage):
    """Needs from how a player has to be hurt, or hurt something."""
    needs = []
    text = json.dumps(damage)
    for key in ('direct_entity', 'source_entity'):
        for m in re.finditer('"' + key + r'": \{"minecraft:entity_type": "minecraft:([a-z_]+)"', text):
            mob = m.group(1)
            if mob in PROJECTILES:
                if PROJECTILES[mob] is None:
                    raise Never('needs a shulker, and there is no End in Boxed')
                needs.extend(PROJECTILES[mob])
            elif mob == 'endermite':
                needs.append('entity:enderman')
            else:
                needs.append(mob_need([mob]))
    if '"blocked": true' in text:
        needs.extend(['set:wood', 'set:iron'])
    if 'is_freezing' in text:
        needs.append('block:powder_snow')
    if 'bypasses_invulnerability' in text:
        raise Never('needs the void, which a box does not have')
    return needs


def vehicle_needs(condition):
    needs = []

    def walk(o, riding):
        if isinstance(o, dict):
            if riding and 'minecraft:entity_type' in o:
                t = o['minecraft:entity_type']
                names = []
                for v in t if isinstance(t, list) else [t]:
                    names += expand('entity_type', v[1:]) if v.startswith('#') else [bare(v)]
                if all(n in BOATS or n.endswith(('_boat', '_raft')) for n in names):
                    needs.append('set:wood')
                elif 'skeleton_horse' in names:
                    needs.append('size:32')
                else:
                    needs.append(mob_need(names))
            for k, v in o.items():
                walk(v, k in ('minecraft:vehicle', 'minecraft:passenger'))
        elif isinstance(o, list):
            for v in o:
                walk(v, riding)
    walk(condition, False)
    return needs


EFFECTS = {
    'conduit_power': ['structure:shipwreck/*|underwater_ruin/*'],
    'dolphins_grace': ['biome:*ocean'],
    'hero_of_the_village': ['set:villager', 'entity:pillager'],
    'bad_omen': ['entity:pillager'],
    'levitation': None,
    'darkness': ['structure:ancient_city/*'],
    'wither': ['nether-entity:wither_skeleton'],
    'mining_fatigue': None,
    'poison': ['entity:spider|cave_spider|witch|bee|pufferfish'],
    'hunger': ['entity:zombie|husk'],
    'nausea': ['entity:pufferfish'],
    'blindness': ['block:*'],
    'glowing': ['entity:skeleton'],
    'haste': ['after:nether/create_beacon'],
    'absorption': ['set:gold', 'block:*_leaves'],
    'resistance': ['after:nether/create_beacon || after:nether/brew_potion'],
}


def criterion_needs(c):
    trigger = bare(c['trigger'])
    cond = c.get('conditions', {})
    needs = []
    if trigger == 'impossible':
        return None
    needs += location_needs(cond)
    needs += equipment_needs(cond)
    needs += stats_needs(cond)
    needs += vehicle_needs(cond)
    if 'damage' in cond or 'killing_blow' in cond:
        needs += damage_needs({k: cond[k] for k in ('damage', 'killing_blow') if k in cond})
    if trigger == 'tame_animal' and 'entity' not in cond:
        needs.append('entity:wolf|cat|parrot|horse|donkey|llama')
    if trigger == 'bred_animals' and not any(k in cond for k in ('child', 'parent', 'partner')):
        needs.append('entity:cow|sheep|pig|chicken|rabbit|horse|wolf|cat|goat')
    if trigger == 'slide_down_block' and 'blocks' not in cond:
        needs.append('set:bees')
    if trigger == 'target_hit':
        needs += ['set:redstone', 'after:adventure/shoot_arrow']
    for key in ('item', 'rod', 'fired_from_weapon'):
        names = items_of(cond.get(key, {}))
        if names:
            needs += any_item(names)
        if 'predicates' in cond.get(key, {}) and any('enchant' in k for k in cond[key]['predicates']):
            needs.append('after:story/enchant_item')
    for predicate in cond.get('items', []):
        names = items_of(predicate)
        if names:
            needs += any_item(names)
        if any('enchant' in k for k in predicate.get('predicates', {})):
            needs.append('after:story/enchant_item')
        if any('potion' in k for k in predicate.get('predicates', {})):
            needs.append('after:nether/brew_potion')
    for key in ('entity', 'child', 'parent', 'partner', 'villager', 'zombie', 'bystander', 'source', 'victims'):
        if key in cond:
            mobs = entity_types(cond[key])
            if mobs:
                needs.append(mob_need(mobs))
    if trigger in ('villager_trade', 'cured_zombie_villager', 'hero_of_the_village', 'avoid_vibration',
                   'kill_mob_near_sculk_catalyst'):
        needs.append('set:villager')
    if trigger in ('brewed_potion',):
        needs.append('after:nether/brew_potion')
    if trigger == 'effects_changed':
        for effect in cond.get('effects', {}):
            e = EFFECTS.get(bare(effect))
            if bare(effect) in EFFECTS and e is None:
                raise Never('needs an effect that only comes from the End or an ocean monument')
            needs += e if e else ['after:nether/brew_potion']
    if trigger in ('enter_block', 'slide_down_block', 'bee_nest_destroyed') and 'blocks' in cond:
        v = cond['blocks']
        names = []
        for o in v if isinstance(v, list) else [v]:
            names += expand('block', o[1:]) if o.startswith('#') else [bare(o)]
        if trigger == 'enter_block':
            needs.append(block_need(names))
        else:
            needs += any_item(names)
    if trigger == 'changed_dimension':
        if cond.get('to') == 'minecraft:the_end' or cond.get('from') == 'minecraft:the_end':
            raise Never('needs the End, and there is no End in Boxed')
        needs.append('after:story/enter_the_nether')
    if trigger == 'nether_travel':
        needs.append('after:story/enter_the_nether')
        needs.append('size:' + str(max(8, int(cond.get('distance', {}).get('horizontal', {}).get('min', 0) / 8))))
    if trigger in ('levitation',):
        raise Never('needs a shulker, and there is no End in Boxed')
    if trigger in ('construct_beacon',):
        needs.append('after:nether/create_beacon')
    if trigger in ('enchanted_item',):
        needs.append('after:story/enchant_item')
    if trigger in ('channeled_lightning', 'lightning_strike'):
        needs.append('entity:drowned' if trigger == 'channeled_lightning' else 'set:copper')
    if trigger == 'avoid_vibration':
        needs.append('block:sculk_sensor|calibrated_sculk_sensor || structure:ancient_city/*')
    if trigger == 'kill_mob_near_sculk_catalyst':
        needs.append('block:sculk_catalyst || structure:ancient_city/*')
    if trigger in ('killed_by_arrow', 'shot_crossbow'):
        needs.append('after:adventure/ol_betsy')
    if trigger in ('summoned_entity',) and not any(n.startswith(('entity', 'nether-entity')) for n in needs):
        pass
    if trigger in ('fall_from_height', 'ride_entity_in_lava', 'started_riding', 'using_item', 'target_hit',
                   'item_durability_changed', 'used_totem', 'recipe_crafted', 'thrown_item_picked_up_by_entity',
                   'thrown_item_picked_up_by_player', 'player_interacted_with_entity', 'fishing_rod_hooked',
                   'filled_bucket', 'consume_item', 'placed_block', 'item_used_on_block', 'inventory_changed',
                   'location', 'player_killed_entity', 'bred_animals', 'tame_animal', 'entity_hurt_player',
                   'player_hurt_entity', 'entity_killed_player', 'tick', 'summoned_entity', 'allay_drop_item_on_block',
                   'effects_changed', 'villager_trade', 'brewed_potion', 'enter_block', 'changed_dimension',
                   'nether_travel', 'construct_beacon', 'enchanted_item', 'channeled_lightning', 'lightning_strike',
                   'killed_by_arrow', 'shot_crossbow', 'slide_down_block', 'bee_nest_destroyed',
                   'cured_zombie_villager', 'hero_of_the_village', 'avoid_vibration',
                   'kill_mob_near_sculk_catalyst'):
        return needs
    UNKNOWN.append('trigger ' + trigger)
    return needs


IMPOSSIBLE_TRIGGER = {
    # Not really impossible triggers, but too particular to trace
    'bentobox:village/complete_catalogue': ['entity:cat', 'set:villager'],
    'bentobox:caving/activate_shrieker': ['structure:ancient_city/* || block:sculk_shrieker'],
    # Has to be harvested with Silk Touch
    'bentobox:caving/mushroom_block': ['block:brown_mushroom|red_mushroom|brown_mushroom_block|red_mushroom_block',
                                       'after:story/enchant_item'],
    'bentobox:caving/dripstone': ['block:pointed_dripstone'],
    'bentobox:caving/in_gravel': ['block:gravel'],
    'bentobox:nether_structures/loot_bastion': ['nether-structure:bastion/*'],
}


def advancement_needs(key, j):
    if key in IMPOSSIBLE_TRIGGER:
        return IMPOSSIBLE_TRIGGER[key]
    criteria = j.get('criteria', {})
    groups = j.get('requirements') or [[name] for name in criteria]
    needs = []
    for group in groups:
        # One of the group will do: take the easiest that can be done at all
        best = None
        reason = None
        single = []
        for name in group:
            try:
                n = criterion_needs(criteria[name])
            except Never as e:
                reason = e
                continue
            if n is None:
                continue
            n = list(dict.fromkeys(n))
            if len(n) == 1:
                single.append(n[0])
            if best is None or len(n) < len(best):
                best = n
        if best is None:
            raise reason or Never('cannot be earned')
        if len(best) == 1 and len(single) > 1:
            best = [merge(single)]
        for n in best:
            if n not in needs:
                needs.append(n)
    # The game does not ask for the one before to be earned first, so nor does this
    return needs


def main():
    out = []
    counts = {'worked out': 0, 'never': 0, 'nothing needed': 0}
    for ns in ('bentobox', 'minecraft'):
        for f in sorted(glob.glob(f'{BOXED}/{ns}/**/*.json', recursive=True)):
            key = ns + ':' + os.path.relpath(f, f'{BOXED}/{ns}')[:-5]
            j = load(f)
            if 'parent' not in j:
                continue
            try:
                needs = advancement_needs(key, j)
            except Never as e:
                out.append(f"  {key}:\n    - 'never:{e}'")
                counts['never'] += 1
                continue
            if not needs:
                out.append(f'  {key}: []')
                counts['nothing needed'] += 1
            else:
                out.append(f'  {key}:\n' + '\n'.join("    - '" + n.replace("'", "''") + "'" for n in needs))
                counts['worked out'] += 1
    print('\n'.join(out))
    print('# ' + ', '.join(f'{v} {k}' for k, v in counts.items()), file=sys.stderr)
    print('# could not trace: ' + ', '.join(sorted(set(UNKNOWN))), file=sys.stderr)


main()
