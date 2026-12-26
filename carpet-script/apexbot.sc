list_concat(a, b) -> (
    res = []; 
    for(a, put(res, length(res), _)); 
    for(b, put(res, length(res), _)); 
    res
);

__config() -> {
    'scope' -> 'global',
    'commands' -> {
        'spawn <name>' -> 'spawn_bot',
        'start <startbot> <starttargets>' -> 'pbx_start',
        'stop' -> 'stop_fight',
        'stop <bots>' -> 'pbx_stop',
        'kill' -> 'kill_all',
        'kill <bots>' -> 'pbx_kill',
        'gamerule <rule> <value> <scope>' -> 'gamerule_set',
        'gamerule <rule>' -> 'gamerule_get',
        'gamerule' -> 'gamerule_list',
        'team create <newteamname>' -> 'pb_team_create',
        'team delete <teamname>' -> 'pb_team_delete',
        'team add <teamname> <teamwho>' -> 'pbx_team_add',
        'team remove <teamname> <targets>' -> 'pbx_team_remove',
        'team list' -> 'pb_team_show',
        'debug <bot>' -> 'pbx_debug',
        'stats <bot>' -> 'pbx_stats',
        'kit create <kit>' -> 'pb_kit_create',
        'kit delete <kit>' -> 'pb_kit_delete',
        'kit list' -> 'pb_kit_list',
        'kit give <kit> <kitwho>' -> 'pbx_kit_give',
        'kit equip <kit>' -> 'pb_kit_equip',
        'difficulty list' -> 'list_difficulty_looked',
        'difficulty <level> <who>' -> 'pbx_difficulty',
        'combat_mode <mode> <who>' -> 'pbx_combat_mode'
    },
    'arguments' -> {
        // 1. Inner map opens {
        // 2. suggester uses _(args) -> [] (safer for older versions)
        // 3. Inner map closes }  <--- CRITICAL
        // 4. Comma separates arguments in outer map  <--- CRITICAL
        'name' -> {'type' -> 'term', 'suggester' -> _(args) -> []},

        // 'text' is needed for @ and ! (it takes the rest of the line)
        'who' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_who_options()},
        'teamwho' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_team_options()},
        'targets' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_team_remove_targets_suggest(args)},
        'kitwho' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_kit_options()},
        'bots' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_bot_options()},
        'startbot' -> {'type' -> 'term', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_options(_online_bot_names())},
        'starttargets' -> {'type' -> 'text', 'case_sensitive' -> false, 'suggester' -> _(args) -> pbx_start_targets_suggest(args)},
        'bot' -> {'type' -> 'term', 'case_sensitive' -> false, 'suggester' -> _(args) -> _online_bot_names()},
        'teamname' -> {'type' -> 'term', 'suggester' -> _(args) -> map(pb_teams(), slice(_, 3))},
        'newteamname' -> {'type' -> 'term', 'suggester' -> _(args) -> []},
        'rule' -> {'type' -> 'term', 'suggester' -> _(args) -> list_concat(keys(global_gamerules), ['all'])},
        'value' -> {'type' -> 'term', 'suggester' -> _(args) -> ['true', 'false', 'auto']},
        'mode' -> {'type' -> 'term', 'suggester' -> _(args) -> ['diamond_smp', 'sword', 'mace', 'cpvp', 'tnt_minecart']},
        'level' -> {'type' -> 'term', 'suggester' -> _(args) -> ['easy', 'medium', 'hard', 'extreme', 'list']},
        'kit' -> {'type' -> 'term', 'suggester' -> _(args) -> keys(global_pvp_kits)},
        'scope' -> {'type' -> 'term', 'suggester' -> _(args) -> (
            res = ['global'];
            for(_online_bot_names(), res += _);
            res
        )}
    }
};

global_bots = {};   // botname -> state map
global_t = 0;       // global tick counter

// Persistence state - loaded at top level on every /script load
global_saved_difficulty = {};
global_saved_combat_mode = {};
global_bot_gamerules = {};

// Delay restore by 1 tick to ensure entities are loaded
// Fires on /script load apexbot and on server start
__on_start() -> (
    schedule(1, 'restore_bots');
    // Sync vanilla team membership for all online players with our persistent file
    for(player('all'), pb_sync_player_team(query(_, 'name')))
);

// --- PLAYER LISTS ---
// Every command that takes players accepts names, selectors and !exclusions:
//   Steve Alex      those two
//   @a !Steve       @a without Steve
//   !Steve !Alex    everyone except those two

// Split on spaces, but not inside the [...] or {...} of a selector
pbx_tokens(text) -> (
    out = [];
    cur = '';
    depth = 0;
    for(split('', text),
        if(_ == '[' || _ == '{', depth += 1, _ == ']' || _ == '}', depth += -1);
        if(_ == ' ' && depth <= 0,
            if(cur != '', out += cur);
            cur = '',
            cur = cur + _
        )
    );
    if(cur != '', out += cur);
    out
);

pbx_special(tok) -> slice(tok, 0, 1) == '!' || slice(tok, 0, 1) == '@';

// The player who typed the command, or null for the console and command blocks.
// (player() would give whoever is closest to them.)
pb_caller() -> (
    e = system_info('source_entity');
    if(e != null && query(e, 'type') == 'player', e, null)
);

// One name, selector or UUID -> list of entities, or null (with a message)
pbx_lookup(tok) -> (
    if(slice(tok, 0, 1) == '@',
        p = pb_caller();
        if(p && (p ~ 'permission_level') < 2,
            print('ApexBot: you need operator permissions to use selectors');
            return(null)
        );
        return(entity_selector(tok))
    );
    found = first(player('all'), lower(query(_, 'name')) == lower(tok));
    if(found == null && (tok ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F-]{27}$') != null, found = entity_id(tok));
    if(found == null,
        print('ApexBot: no online player named ' + tok);
        return(null)
    );
    [found]
);

// everyone = what the !exclusions are taken from when nothing else is listed.
// A misspelled name cancels the whole command, so nobody gets included by accident.
pbx_resolve(tokens, everyone) -> (
    included = [];
    excluded = {};
    listed = false;
    for(tokens,
        tok = _;
        negated = slice(tok, 0, 1) == '!';
        if(negated, tok = slice(tok, 1));
        found = pbx_lookup(tok);
        if(found == null, return(null));
        if(negated,
            for(found, put(excluded, query(_, 'uuid'), true)),
            listed = true;
            for(found, included += _)
        )
    );
    seen = {};
    res = [];
    for(if(listed, included, everyone),
        id = query(_, 'uuid');
        if(!has(excluded, id) && !has(seen, id),
            put(seen, id, true);
            res += _
        )
    );
    if(length(res) == 0, print('ApexBot: that leaves nobody'); return(null));
    res
);

pbx_who(text) -> pbx_resolve(pbx_tokens(text), player('all'));

// Same, but for bots. Returns names.
pbx_bot_list(tokens) -> (
    // a single plain name goes straight through, so the usual error messages still apply
    if(length(tokens) == 1 && !pbx_special(tokens:0),
        real = first(_online_bot_names(), lower(_) == lower(tokens:0));
        return(if(real != null, [real], [tokens:0]))
    );
    found = pbx_resolve(tokens, map(_online_bot_names(), player(_)));
    if(found == null, return([]));
    names = map(filter(found, is_fake(_)), query(_, 'name'));
    if(length(names) == 0, print('ApexBot: no bots match that'));
    names
);

// /apexbot start <bot> <targets>
// <bot> can be @a (all bots) or an individual bot name
// <targets> can be @a, player names, or @a !name exclusions
pbx_start(startbot, starttargets) -> (
    bot_arg = startbot;
    target_text = starttargets;
    if(bot_arg == null || target_text == null,
        print('ApexBot: usage /apexbot start <bot> <targets>, e.g. start Bot1 @a');
        return()
    );

    // Resolve which bots to start
    if(lower(bot_arg) == '@a',
        bots = _online_bot_names(),
        bots = pbx_bot_list([bot_arg])
    );
    if(length(bots) == 0, return());

    // Resolve targets
    ids = pbx_resolve(pbx_tokens(target_text), player('all'));
    if(ids == null, return());

    for(bots,
        bot_name = _;
        filtered = ids;
        bot_player = first(player('all'), lower(query(_, 'name')) == lower(bot_name));
        if(bot_player != null,
            bot_uuid = query(bot_player, 'uuid');
            filtered = filter(ids, query(_, 'uuid') != bot_uuid)
        );
        if(length(filtered) == 0,
            print('ApexBot: that leaves nobody for ' + bot_name)
        ,
            start_bot(bot_name, filtered)
        )
    );
);

pbx_stop(text) -> (
    tokens = pbx_tokens(text);
    names = pbx_bot_list(tokens);
    // with a selector or !name, silently skip bots that were never registered
    if(length(tokens) > 1 || pbx_special(tokens:0), names = filter(names, has(global_bots, _)));
    for(names, stop_bot(_))
);

// One player by name, ignoring case. Returns the real name, or null (with a message)
pbx_one_name(name) -> (
    found = first(player('all'), lower(query(_, 'name')) == lower(name));
    if(found == null, print('ApexBot: no online player named ' + name); return(null));
    query(found, 'name')
);

pbx_debug(bot) -> (
    nm = pbx_one_name(bot);
    if(nm != null, debug_bot(nm))
);

pbx_stats(bot) -> (
    nm = pbx_one_name(bot);
    if(nm != null, show_stats(nm))
);

// /apexbot kill <bots>: like kill, but only for the chosen bots
pbx_kill(text) -> (
    names = filter(pbx_bot_list(pbx_tokens(text)),
        has(global_bots, _) || (player(_) != null && is_fake(player(_)))
    );
    if(length(names) == 0, print('ApexBot: no bots to remove'); return());
    for(names,
        if(has(global_bots, _), tr_abort(_, global_bots:_));
        cmd(_, 'kill');
        delete(global_bots, _);
        delete(global_saved_difficulty, _);
        delete(global_saved_combat_mode, _);
        delete(global_bot_gamerules, _)
    );
    save_bots();
    print('ApexBot: removed ' + join(', ', names))
);

// /apexbot team add <teamname> <members>
pbx_team_add(teamname, who) -> (
    if(!pb_team_exists('pb_' + teamname), print('ApexBot: team ' + teamname + ' does not exist'); return());
    found = pbx_resolve(pbx_tokens(who), player('all'));
    if(found != null, pb_team_join(found, teamname))
);

pbx_team_remove(teamname, targets) -> (
    t = 'pb_' + teamname;
    if(!pb_team_exists(t), print('ApexBot: no team named ' + teamname); return());

    // Names of members who are offline can't be looked up as players, so they are matched by name
    members = team_list(t);
    for(global_pb_team_members:t, nm = _; if(first(members, lower(_) == lower(nm)) == null, members += nm));
    online = map(player('all'), lower(query(_, 'name')));
    online_toks = [];
    leaving = [];
    for(pbx_tokens(targets),
        tok = _;
        member = first(members, lower(_) == lower(tok));
        if(pbx_special(tok) || first(online, _ == lower(tok)) != null || member == null,
            online_toks += tok,
            leaving += member
        )
    );
    if(length(online_toks) > 0,
        found = pbx_resolve(online_toks, filter(player('all'), pb_team_of(_) == t));
        if(found == null, return());
        for(found, if(pb_team_of(_) == t, leaving += query(_, 'name')))
    );
    if(length(leaving) == 0, print('ApexBot: none of those are in team ' + teamname); return());

    for(leaving, run('team leave ' + _); pb_team_forget(_));
    _pvp_team_save();
    print('ApexBot: removed ' + join(', ', leaving) + ' from team ' + teamname)
);

// Suggest members of the chosen team (online and offline), plus online players and @a
pbx_team_remove_targets_suggest(args) -> (
    res = ['@a'];
    seen = {'@a' -> true};
    teamname = null;
    if(args != null && type(args) == 'map' && has(args, 'teamname'),
        teamname = args:'teamname'
    );
    if(teamname != null,
        t = 'pb_' + teamname;
        if(pb_team_exists(t),
            for(team_list(t),
                if(!has(seen, _), put(seen, _, true); res += _)
            )
        )
    );
    for(player('all'),
        nm = query(_, 'name');
        if(!has(seen, nm), put(seen, nm, true); res += nm)
    );
    res
);

// /apexbot kit give <kit> <players>
pbx_kit_give(kit, who) -> (
    if(!has(global_pvp_kits, kit), print('ApexBot: kit ' + kit + ' does not exist'); return());
    found = pbx_who(who);
    if(found != null,
        pb_kit_give(filter(found, query(_, 'type') == 'player'), kit)
    )
);

pbx_difficulty(level, who) -> (
    found = pbx_who(who);
    if(found != null, set_difficulty(level, found))
);

pbx_combat_mode(mode, who) -> (
    found = pbx_who(who);
    if(found != null, set_combat_mode(mode, found))
);

// --- TAB SUGGESTIONS ---
// Carpet matches these against everything typed so far, so whole phrases are listed
pbx_options(names) -> (
    res = ['@a'];
    for(names, res += _);
    res
);

pbx_who_options() -> pbx_options(map(player('all'), query(_, 'name')));

pbx_bot_options() -> pbx_options(_online_bot_names());

pbx_team_options() -> pbx_who_options();

pbx_kit_options() -> pbx_who_options();

pbx_start_targets_suggest(args) -> (
    res = ['@a'];
    bot_name = null;
    if(args != null && type(args) == 'map' && has(args, 'startbot'),
        bot_name = args:'startbot'
    );
    players = map(player('all'), query(_, 'name'));
    if(bot_name != null,
        // Targets: @a and all player names except the chosen bot, no !name
        for(players, if(lower(_) != lower(bot_name), res += _)),
        // No bot chosen yet: show all players
        for(players, res += _)
    );
    res
);

// --- KIT SYSTEM ---
// Kits are saved to the script's data folder, so they survive restarts.
global_pvp_kits = read_file('apexbot_kits', 'json');
if(global_pvp_kits == null, global_pvp_kits = {});

_pvp_kit_save() -> write_file('apexbot_kits', 'json', global_pvp_kits);

// Copies every slot (hotbar, inventory, armor, offhand) into a list.
_pvp_kit_snapshot(p) -> (
    data = [];
    for(range(inventory_size(p)),
        item = inventory_get(p, _);
        data += if(item,
            [item:0, item:1, if(item:2, str(item:2), null)],
            []
        )
    );
    data
);

// Replaces the player's whole inventory with the kit.
_pvp_kit_apply(p, kit) -> (
    data = global_pvp_kits:kit;
    for(range(inventory_size(p)),
        slot = _;
        entry = if(slot < length(data), data:slot, []);
        if(length(entry) == 0,
            inventory_set(p, slot, 0),
            if(entry:2,
                inventory_set(p, slot, entry:1, entry:0, entry:2),
                inventory_set(p, slot, entry:1, entry:0)
            )
        )
    );
);

_pvp_kit_msg(p, msg) -> if(p, print(p, format(msg)), print(format(msg)));

// /apexbot kit create <kit>
pb_kit_create(kit) -> (
    p = pb_caller();
    if(p == null, print('ApexBot: only a player can save a kit'); return());
    existed = has(global_pvp_kits, kit);
    global_pvp_kits:kit = _pvp_kit_snapshot(p);
    _pvp_kit_save();
    _pvp_kit_msg(p, [str('g %s kit ', if(existed, 'Overwrote', 'Created')), str('y %s', kit)])
);

// /apexbot kit delete <kit>
pb_kit_delete(kit) -> (
    p = pb_caller();
    if(!has(global_pvp_kits, kit),
        _pvp_kit_msg(p, str('r Kit "%s" does not exist.', kit));
        return()
    );
    delete(global_pvp_kits, kit);
    _pvp_kit_save();
    _pvp_kit_msg(p, str('g Deleted kit %s', kit))
);

// /apexbot kit list
pb_kit_list() -> (
    p = pb_caller();
    names = keys(global_pvp_kits);
    if(length(names) == 0,
        _pvp_kit_msg(p, 'r No kits saved yet. Use /apexbot kit create <name>.');
        return()
    );
    _pvp_kit_msg(p, [str('g Kits (%d): ', length(names)), str('y %s', join(', ', sort(names)))])
);

// /apexbot kit equip <kit>
pb_kit_equip(kit) -> (
    p = pb_caller();
    if(p == null, print('ApexBot: only a player can equip a kit'); return());
    if(!has(global_pvp_kits, kit),
        _pvp_kit_msg(p, str('r Kit "%s" does not exist.', kit));
        return()
    );
    _pvp_kit_apply(p, kit);
    _pvp_kit_msg(p, str('g Equipped kit %s', kit))
);

// /apexbot kit give <target> <kit>
pb_kit_give(target_arg, kit) -> (
    p = pb_caller();
    if(p && (p ~ 'permission_level') < 2,
        _pvp_kit_msg(p, 'r You need operator permissions to give kits to others.');
        return()
    );
    if(!has(global_pvp_kits, kit),
        _pvp_kit_msg(p, str('r Kit "%s" does not exist.', kit));
        return()
    );

    // Map kit names to combat modes (case-insensitive)
    kit_mode = lower(kit);
    mode_map = {
        'mace' -> 'mace',
        'tnt_minecart' -> 'tnt_minecart',
        'minecart' -> 'tnt_minecart',   // alias for tnt_minecart
        'crystal' -> 'cpvp',
        'cpvp' -> 'cpvp',
        'sword' -> 'sword',
        'diamond_smp' -> 'diamond_smp'
    };
    target_mode = mode_map:kit_mode;

    // normalise: a single player, a name, or a list (@a, @p, selectors...)
    raw = if(type(target_arg) == 'list', target_arg, [target_arg]);
    targets = filter(
        map(raw, if(type(_) == 'string', player(_), _)),
        _ != null
    );
    if(length(targets) == 0,
        _pvp_kit_msg(p, 'r No matching players found.');
        return()
    );

    for(targets,
        _pvp_kit_apply(_, kit);
        _pvp_kit_msg(_, str('g You were given kit %s', kit));
        // If target is a bot and kit maps to a combat mode, set it
        nm = query(_, 'name');
        if(target_mode != null && has(global_bots, nm),
            set_combat_mode(target_mode, [_])
        )
    );

    if(length(targets) == 1,
        _pvp_kit_msg(p, str('g Gave kit %s to %s', kit, (targets:0) ~ 'name')),
        _pvp_kit_msg(p, str('g Gave kit %s to %d players', kit, length(targets)))
    )
);

// --- GAMERULE SYSTEM ---
global_gamerules = {
    'shielding' -> true,   // Bot uses shield to block
    'pearling'  -> true,   // Bot uses ender pearls (chase & retreat)
    'web_bubble' -> true,   // Bot places cobwebs on retreat pearl throw
    'web_break' -> true,    // Bot uses water bucket to break target's web bubble (2 webs: feet and upper body)
    'totem' -> true,   // Bot swaps totem to offhand on low HP
    'eating'    -> true,   // Bot eats golden apples
    'potion_use' -> true,   // Bot throws splash potions
    'axe_swap'   -> true,   // Bot swaps to axe to break shield
    'crit_jump'  -> true,   // Bot attempts jump crits
    'strafing'   -> true,   // Bot strafes left/right
    'revenge'    -> true,   // Bot fights back against players who hit it, until they die
    'mending'    -> true,   // Bot auto-repairs armor with XP bottles
    'cleanup'    -> true,   // tnt_minecart mode: bot throws out items it has no use for
    'restock'    -> true,   // tnt_minecart mode: bot gets away, places a shulker box and resupplies
    'combo'       -> null,    // Combo attacks, sword mode only (null = auto: on for extreme)
    'pathfinding' -> true,   // Bot routes around obstacles and avoids cliffs
    'building'   -> true,   // Bot pillars and bridges to a target it can't reach, using blocks it carries
    'xbow'       -> true,   // Crossbow cart, tnt_minecart mode on hard/extreme only
};
// What '/apexbot gamerule all auto' restores
global_gamerule_defaults = copy(global_gamerules);

// Per-bot gamerule overrides (botname -> {rule -> value})
global_bot_gamerules = {};

// Resolve a gamerule for a specific bot: per-bot override wins, else global
gamerule_for(st, rule) -> (
    if(has(st, 'gamerules') && has(st:'gamerules', rule),
        st:'gamerules':rule,
        global_gamerules:rule
    )
);

// ---------- tunables ----------
// Hotbar layout (1-9) for diamond_smp and sword modes. The other modes have their own, see pb_layout.
// Give a bot a kit in any arrangement: the auto sorter moves everything to where it belongs.
global_sword_slot      = 1;
global_xp_bottle_slot  = 2;
global_axe_slot        = 3;
global_apple_slot      = 4;
global_potion_slot     = 5;
global_pearl_slot      = 6;
global_totem_slot      = 7;
global_cobweb_slot     = 8;
global_water_slot      = 9;

// Item patterns, with or without the 'minecraft:' namespace prefix
global_slot_items = {
    '_sword'             -> '.*_sword$',
    '_axe'               -> '.*_axe$',
    'golden_apple'       -> '.*golden_apple$',       // matches both golden_apple & enchanted_golden_apple
    'totem_of_undying'   -> '.*totem_of_undying$',
    'splash_potion'      -> '.*splash_potion$',      // matches splash potions
    'ender_pearl'        -> '.*ender_pearl$',
    'water_bucket'       -> '.*water_bucket$',
    'cobweb'             -> '.*cobweb$',
    'experience_bottle'  -> '.*experience_bottle$'   // XP bottles for mending
};

global_sword_cd        = 13;    
global_axe_cd          = 20;    
global_reach           = 3.1;   
global_block_dist      = 4.6;   
global_crit_chance     = 0.4;  
global_axe_lockout     = 100;  
global_axe_swap_delay  = 3; 
global_hit_check       = 2;     
global_aim_speed       = 0.55;  

// Shield smoothing parameters
global_shield_hysteresis = 0.3;    // Distance hysteresis to prevent flicker
global_shield_predict_ticks = 3;   // Predict enemy attack this many ticks ahead
global_shield_min_hold = 4;        // Minimum ticks to hold shield once raised
global_hotbar_shield_window = 14;  // Hotbar shield: ticks after a hit during which the bot may block
// Bracing: raise the shield against a target that dives or rushes at the bot ('shielding' gamerule)
global_brace_speed = 0.45;   // blocks per tick that count as fast (sprint-jumping is about 0.36)
global_brace_lead  = 14;     // react when impact is this many ticks away (a shield needs 5 to activate)
global_brace_miss  = 3.5;    // ignore attackers who would pass further than this
global_brace_hold  = 8;      // keep the shield up this long after the last warning

// Stun Slam (mace): while falling, an axe hit disables the enemy shield, then the mace smashes.
// global_stun_slam_chance = probability of attempting when conditions are met (0 = never, 1 = always).
// global_stun_slam_delay  = ticks between the axe hit and the mace slam.
// global_stun_slam_lockout= cooldown ticks between stun slams.
// These are overridden per difficulty in the mace profiles below.
global_stun_slam_chance   = 0.4;
global_stun_slam_delay    = 1;
global_stun_slam_lockout  = 40;

// Auto armor repair (mending with XP bottles) - controlled by 'mending' gamerule
global_mending_threshold       = 0.05;  // Retreat and repair when a piece is at/below this fraction of max durability (0.05 = 5%)
global_mending_reserve         = 0.6;   // How high to repair: fraction of the weakest-capacity piece (1.0 = up to full)
// Higher = keep more hits in reserve on that piece (36 boots, 37 legs, 38 chest, 39 helmet)
global_mending_importance      = {36 -> 1.0, 37 -> 1.1, 38 -> 1.2, 39 -> 1.0};
global_mending_safe_dist       = 20;    // Retreat until the nearest target is at least this far away
global_mending_resume_dist     = 8;     // Retreat again if a target gets this close while repairing
global_mending_retreat_timeout = 100;   // Max ticks to run before repairing anyway (enemy keeping up)
global_mending_throw_window    = 60;    // After a retreat, throw for at least this many ticks before running again
global_mending_pearl_dist      = 25;    // How far to aim the escape pearl
global_mending_throw_delay     = 2;     // Ticks between two thrown bottles
global_mending_collect_delay   = 20;    // Ticks to wait for orbs after a burst
global_mending_avg_repair      = 14;    // Avg durability repaired per bottle
global_mending_max_burst       = 10;    // Max bottles thrown before re-measuring
global_mending_max_xp          = 128;   // Max bottles used per repair session
global_mending_check_interval  = 10;    // Ticks between armor durability checks
global_mending_fail_cooldown   = 200;   // Wait after running out of bottles / hitting the max

// healing (health is in half-hearts: 20 = 10 hearts)
global_eat_hp        = 10;    
global_eat_time      = 34;
global_crit_jump_delay = 6;   // ticks to wait after crit jump before attacking (must be falling)    
global_eat_cd        = 40;    
global_totem_hp      = 4;     
global_rec_exit_hp   = 10;    
global_rec_timeout   = 600;   

// retreat pearl
global_retreat_hp     = 8;     
global_retreat_min_hp = 0;     
global_pearl_damage   = 2;     
global_retreat_enemy_dist = 8; 
global_retreat_dist   = 30;    
global_retreat_up     = 0.21;  
global_retreat_cd     = 200;   

// buff potions
global_buff_min_hp = 6;    
global_buff_cd     = 10;   
global_buffs = [
    ['strength',        'strength',        100],
    ['speed',           'swiftness',       100],
    ['fire_resistance', 'fire.resistance', 100]
];

// ender pearl chase
global_pearl_jump     = 8;      
global_pearl_window   = 60;     
global_pearl_min_dist = 10;     
global_pearl_cd       = 25;     
global_pearl_timeout  = 80;     
global_pearl_min_hp   = 7;      
global_pearl_arc      = 0.0067; 
global_fly_dist       = 14;     
global_pearl_lead     = 1;      

// cobweb escape (water bucket)
global_web_cd      = 10;    
global_web_pickup_delay = 10; 
global_web_flow_wait = 30;     // Ticks the bot leaves the water down when it went to the side of the web (it has to flow in)
global_web_down_wait = 20;     // ...and when it went on top of the web (it has to flow down through the webs)
global_web_max_time = 160;     // Hard limit (ticks) on one whole web escape, so the bot can never stay frozen in it
global_web_stage_time = 40;    // Hard limit (ticks) on any single step of it
global_water_refill_delay = 40;    // Minimum ticks between two water buckets (refill and web escape)
global_water_scan_range     = 15;  // How far the bot looks for water while it still has a water bucket
global_water_scan_range_out = 25;  // ...and when it has none left
global_water_scan_every     = 20;  // Ticks between scans
global_water_scan_every_out = 40;  // Ticks between the bigger scans
global_water_pearl_dist     = 10;  // Out of water: pearl to sources further away than this
// offensive web break (diamond_smp): water into the bottom of the target's web bubble
global_web_water_reach = 4.2;  // Max eye distance to the cell the water goes in
global_web_water_tries = 3;    // Water placements before the bot gives up on this bubble
global_web_feet_time   = 40;   // Ticks the bot aims low (at the feet) after the water is down

// web bubble without pearls
global_web_drop_dist = 2;      // How far toward the enemy the cobwebs are placed
global_web_drop_cd   = 100;    // Ticks before another pearl-less web drop
global_web_run_time  = 40;     // Ticks to run away after the drop (low HP retreat)

// auto sort
global_refill_interval = 10;

// ---------- junk cleanup (all modes) ----------
global_junk_delay = 10;   // ticks between two thrown stacks

// ---------- difficulty profiles ----------
// Use /apexbot difficulty <easy|medium|hard|extreme> <target>. Each bot keeps its own level;
// the matching profile is loaded into the tunables right before that bot's tick.
// 'medium' is the original tuning. Edit the numbers below to tweak each level.
global_default_difficulty = 'medium';
global_default_combat_mode = 'sword';
global_combo_cd = 12;        // fastest swing while comboing: a weaker swing gets no sprint knockback
global_combo_reset = 2;      // ticks the bot lets go of forward after a hit, to re-sprint

// ---------- mace mode globals (must be before pb_layout and difficulty profiles) ----------
// Hotbar: 1 sword, 2 mace, 3 axe, 4 golden apples, 5 wind charges, 6 pearls, 7 shield, 8 rockets. Elytra waits in the inventory.
global_mace_slot = 2;
global_wind_slot = 5;
global_rocket_slot = 8;
global_mace_wind_burst = 1;    // 1-3: higher launches further, but the follow-up smash is harder to land
global_mace_climb = 22;        // how far above the target to fly before diving
global_mace_reach_bonus = 1.0;     // added to the difficulty's reach for dive attacks (0 = vanilla player reach)
global_mace_rekite_rocket_cd = 12;   // ticks between rockets on the way back down
global_mace_rekite_swap = 6;       // same, when flying back down after a launch
global_mace_swap_dist = 9;     // distance at which the elytra is swapped back for the chestplate

// ---------- cpvp mode globals (crystal PvP) ----------
// Hotbar: 1 sword, 2 anchors, 3 axe, 4 golden apples, 5 glowstone, 6 pearls, 7 shield (totem when in danger),
// 8 obsidian, 9 end crystals. Offhand totem. The crossbow is swapped into slot 3 only while shooting.
global_cp_sword = 1;
global_cp_anchor = 2;
global_cp_axe = 3;
global_cp_apple = 4;
global_cp_glow = 5;
global_cp_pearl = 6;
global_cp_guard = 7;
global_cp_obby = 8;
global_cp_crystal = 9;
global_cp_max_drop = 6;       // deepest drop the bot walks down on purpose
global_cp_ledge_depth = 10;   // the bot only crouches next to drops deeper than this (or lava)

// ---------- tnt_minecart mode globals ----------
// Hotbar: 1 sword, 2 rails, 3 axe, 4 golden apples, 5 tnt minecart, 6 pearls, 7 shield (totem when in danger),
// 8 flint and steel, 9 bow. Offhand totem. The crossbow is swapped into slot 9 while it is used.
global_tm_sword = 1;
global_tm_rail = 2;
global_tm_axe = 3;
global_tm_apple = 4;
global_tm_cart = 5;
global_tm_pearl = 6;
global_tm_guard = 7;
global_tm_flint = 8;
global_tm_bow = 9;
global_tm_pearl_min_cd = 20;  // hard floor between any two pearls (20 = vanilla)
global_tm_load_time = 13;   // ticks to load the crossbow (Quick Charge III needs 10)
global_tm_insta_draw = 5;   // insta cart: short draw = slow arrow, so it is still in the air while the rail and cart go down
global_tm_aim_y = 0.65;     // aim near the top of the cart, so the arrow clears the cover log
global_tm_min_cover = 0.65; // share of the bot's body the log must shield, or the spot is skipped

// anchored, so that 'bow' doesn't match 'crossbow' and 'rail' doesn't match 'powered_rail'
global_tm_bow_pat = '(^|:)bow$';
global_tm_rail_pat = '(^|:)rail$';

global_difficulty_profiles = {
    'diamond_smp' -> {
        'easy' -> {
            'sword_cd' -> 18, 'axe_cd' -> 26, 'reach' -> 2.7, 'aim_speed' -> 0.3,
            'crit_chance' -> 0.1, 'axe_lockout' -> 160, 'axe_swap_delay' -> 8,
            'block_dist' -> 3.5, 'shield_predict_ticks' -> 1, 'shield_min_hold' -> 8,
            'eat_hp' -> 7, 'eat_cd' -> 80, 'totem_hp' -> 2, 'rec_exit_hp' -> 8,
            'retreat_hp' -> 5, 'retreat_cd' -> 400,
            'pearl_cd' -> 80, 'pearl_min_dist' -> 14, 'pearl_min_hp' -> 10,
            'buff_min_hp' -> 10, 'buff_cd' -> 60, 'web_cd' -> 40, 'web_drop_cd' -> 200,
            'refill_interval' -> 20,
            'mending_threshold' -> 0.03, 'mending_reserve' -> 0.4, 'mending_throw_delay' -> 4, 'mending_fail_cooldown' -> 300
        },
        'medium' -> {
            'sword_cd' -> 13, 'axe_cd' -> 20, 'reach' -> 3.1, 'aim_speed' -> 0.55,
            'crit_chance' -> 0.4, 'axe_lockout' -> 100, 'axe_swap_delay' -> 3,
            'block_dist' -> 4.6, 'shield_predict_ticks' -> 3, 'shield_min_hold' -> 4,
            'eat_hp' -> 10, 'eat_cd' -> 40, 'totem_hp' -> 4, 'rec_exit_hp' -> 10,
            'retreat_hp' -> 8, 'retreat_cd' -> 200,
            'pearl_cd' -> 25, 'pearl_min_dist' -> 10, 'pearl_min_hp' -> 7,
            'buff_min_hp' -> 6, 'buff_cd' -> 10, 'web_cd' -> 10, 'web_drop_cd' -> 100,
            'refill_interval' -> 10,
            'mending_threshold' -> 0.05, 'mending_reserve' -> 0.6, 'mending_throw_delay' -> 2, 'mending_fail_cooldown' -> 200
        },
        'hard' -> {
            'sword_cd' -> 13, 'axe_cd' -> 20, 'reach' -> 3.1, 'aim_speed' -> 0.8,
            'crit_chance' -> 0.9, 'axe_lockout' -> 60, 'axe_swap_delay' -> 2,
            'block_dist' -> 5.0, 'shield_predict_ticks' -> 4, 'shield_min_hold' -> 3,
            'eat_hp' -> 13, 'eat_cd' -> 25, 'totem_hp' -> 6, 'rec_exit_hp' -> 14,
            'retreat_hp' -> 10, 'retreat_cd' -> 120,
            'pearl_cd' -> 15, 'pearl_min_dist' -> 8, 'pearl_min_hp' -> 5,
            'buff_min_hp' -> 4, 'buff_cd' -> 5, 'web_cd' -> 5, 'web_drop_cd' -> 60,
            'refill_interval' -> 5,
            'mending_threshold' -> 0.12, 'mending_reserve' -> 0.85, 'mending_throw_delay' -> 1, 'mending_fail_cooldown' -> 120
        },
        'extreme' -> {
            // combat: instant aim, guaranteed crits, instant axe swaps, earliest shield
            'sword_cd' -> 8, 'axe_cd' -> 12, 'reach' -> 3.0, 'aim_speed' -> 0.98,
            'crit_chance' -> 1.0, 'axe_lockout' -> 5, 'axe_swap_delay' -> 1,
            'block_dist' -> 5.0, 'shield_predict_ticks' -> 5, 'shield_min_hold' -> 3,
            // survivability: heals very early (8 hearts), totem at 1.5 hearts
            'eat_hp' -> 16, 'eat_cd' -> 8, 'totem_hp' -> 3, 'rec_exit_hp' -> 16,
            // aggressive retreat timing
            'retreat_hp' -> 8, 'retreat_cd' -> 25,
            // frequent pearls
            'pearl_cd' -> 6, 'pearl_min_dist' -> 5, 'pearl_min_hp' -> 6,
            // potions and webs on short cooldowns
            'buff_min_hp' -> 6, 'buff_cd' -> 2, 'web_cd' -> 2, 'web_drop_cd' -> 15,
            'refill_interval' -> 2,
            // armor mending: repairs early and often
            'mending_threshold' -> 0.3, 'mending_reserve' -> 0.95, 'mending_throw_delay' -> 1, 'mending_fail_cooldown' -> 30
        }
    },
    'sword' -> {
        'easy' -> {
            'sword_cd' -> 18, 'reach' -> 2.7, 'aim_speed' -> 0.3,
            'crit_chance' -> 0.1,
            'eat_hp' -> 14, 'eat_cd' -> 100,
            'retreat_hp' -> 4, 'retreat_cd' -> 400,
        },
        'medium' -> {
            'sword_cd' -> 13, 'reach' -> 3.1, 'aim_speed' -> 0.55,
            'crit_chance' -> 0.4,
            'eat_hp' -> 18, 'eat_cd' -> 60,
            'retreat_hp' -> 4, 'retreat_cd' -> 200,
        },
        'hard' -> {
            'sword_cd' -> 13, 'reach' -> 3.1, 'aim_speed' -> 0.8,
            'crit_chance' -> 0.75,
            'eat_hp' -> 18, 'eat_cd' -> 40,
            'retreat_hp' -> 4, 'retreat_cd' -> 120,
        },
        'extreme' -> {
            // combat: instant swings, guaranteed crits
            'sword_cd' -> 8, 'reach' -> 3.2, 'aim_speed' -> 0.98,
            'crit_chance' -> 0.95,
            'eat_hp' -> 18, 'eat_cd' -> 15,
            // spacing: retreats at 3 hearts
            'retreat_hp' -> 6, 'retreat_cd' -> 40,
        }
    },
    'cpvp' -> {
        // cp_delay: ticks between crystal/anchor actions, cp_min_self: closest the bot will detonate to itself
        // eat_chance: odds of eating a golden apple once health is below eat_hp
        'easy' -> {
            'reach' -> 2.8, 'sword_cd' -> 18, 'cp_delay' -> 8, 'cp_totem_delay' -> 15, 'totem_hp' -> 10, 'eat_hp' -> 8, 'eat_chance' -> 0.8, 'eat_cd' -> 80, 'retreat_hp' -> 4, 'retreat_cd' -> 400, 'pearl_cd' -> 80, 'pearl_min_dist' -> 16, 'pearl_min_hp' -> 10, 'axe_lockout' -> 160, 'cp_anchor_cd' -> 100, 'cp_min_self' -> 3.5, 'cp_bow_cd' -> 400,
        },
        'medium' -> {
            'reach' -> 3.0, 'sword_cd' -> 13, 'cp_delay' -> 5, 'cp_totem_delay' -> 5, 'totem_hp' -> 8, 'eat_hp' -> 10, 'eat_chance' -> 0.6, 'eat_cd' -> 60, 'retreat_hp' -> 6, 'retreat_cd' -> 200, 'pearl_cd' -> 40, 'pearl_min_dist' -> 14, 'pearl_min_hp' -> 9, 'axe_lockout' -> 100, 'cp_anchor_cd' -> 60, 'cp_min_self' -> 3, 'cp_bow_cd' -> 240,
        },
        'hard' -> {
            'reach' -> 3.1, 'sword_cd' -> 12, 'cp_delay' -> 3, 'cp_totem_delay' -> 2, 'totem_hp' -> 8, 'eat_hp' -> 11, 'eat_chance' -> 0.4, 'eat_cd' -> 40, 'retreat_hp' -> 6, 'retreat_cd' -> 120, 'pearl_cd' -> 25, 'pearl_min_dist' -> 12, 'pearl_min_hp' -> 8, 'axe_lockout' -> 100, 'cp_anchor_cd' -> 40, 'cp_min_self' -> 2.5, 'cp_bow_cd' -> 160,
        },
        'extreme' -> {
            'reach' -> 3.2, 'sword_cd' -> 11, 'cp_delay' -> 2, 'cp_totem_delay' -> 1, 'totem_hp' -> 10, 'eat_hp' -> 12, 'eat_chance' -> 0.25, 'eat_cd' -> 20, 'retreat_hp' -> 8, 'retreat_cd' -> 60, 'pearl_cd' -> 20, 'pearl_min_dist' -> 10, 'pearl_min_hp' -> 7, 'axe_lockout' -> 80, 'cp_anchor_cd' -> 20, 'cp_min_self' -> 2, 'cp_bow_cd' -> 100,
        },
    },
    'tnt_minecart' -> {
        // tm_cart_cd: ticks between carts, tm_xbow_cd: ticks between crossbow carts, tm_draw: bow draw ticks
        'easy' -> {
            'reach' -> 2.8, 'sword_cd' -> 18, 'cp_totem_delay' -> 15, 'totem_hp' -> 10, 'eat_hp' -> 8, 'eat_chance' -> 0.8, 'eat_cd' -> 80, 'retreat_hp' -> 4, 'retreat_cd' -> 400, 'pearl_cd' -> 80, 'pearl_min_dist' -> 24, 'tm_chase_cd' -> 200, 'pearl_min_hp' -> 10, 'axe_lockout' -> 160, 'cp_min_self' -> 3.5, 'mending_threshold' -> 0.03, 'mending_reserve' -> 0.4, 'mending_throw_delay' -> 4, 'mending_fail_cooldown' -> 300, 'buff_min_hp' -> 10, 'buff_cd' -> 60, 'tm_cart_cd' -> 160, 'tm_xbow_cd' -> 400, 'tm_draw' -> 12
        },
        'medium' -> {
            'reach' -> 3.0, 'sword_cd' -> 13, 'cp_totem_delay' -> 5, 'totem_hp' -> 8, 'eat_hp' -> 10, 'eat_chance' -> 0.6, 'eat_cd' -> 60, 'retreat_hp' -> 6, 'retreat_cd' -> 200, 'pearl_cd' -> 40, 'pearl_min_dist' -> 20, 'tm_chase_cd' -> 120, 'pearl_min_hp' -> 9, 'axe_lockout' -> 100, 'cp_min_self' -> 3.2, 'mending_threshold' -> 0.05, 'mending_reserve' -> 0.6, 'mending_throw_delay' -> 2, 'mending_fail_cooldown' -> 200, 'buff_min_hp' -> 6, 'buff_cd' -> 10, 'tm_cart_cd' -> 80, 'tm_xbow_cd' -> 240, 'tm_draw' -> 10
        },
        'hard' -> {
            'reach' -> 3.1, 'sword_cd' -> 12, 'cp_totem_delay' -> 2, 'totem_hp' -> 8, 'eat_hp' -> 11, 'eat_chance' -> 0.4, 'eat_cd' -> 40, 'retreat_hp' -> 6, 'retreat_cd' -> 120, 'pearl_cd' -> 25, 'pearl_min_dist' -> 18, 'tm_chase_cd' -> 80, 'pearl_min_hp' -> 8, 'axe_lockout' -> 100, 'cp_min_self' -> 3, 'mending_threshold' -> 0.12, 'mending_reserve' -> 0.85, 'mending_throw_delay' -> 1, 'mending_fail_cooldown' -> 120, 'buff_min_hp' -> 4, 'buff_cd' -> 5, 'tm_cart_cd' -> 40, 'tm_xbow_cd' -> 100, 'tm_draw' -> 7
        },
        'extreme' -> {
            'reach' -> 3.2, 'sword_cd' -> 11, 'cp_totem_delay' -> 1, 'totem_hp' -> 10, 'eat_hp' -> 12, 'eat_chance' -> 0.25, 'eat_cd' -> 20, 'retreat_hp' -> 8, 'retreat_cd' -> 60, 'pearl_cd' -> 20, 'pearl_min_dist' -> 16, 'tm_chase_cd' -> 60, 'pearl_min_hp' -> 7, 'axe_lockout' -> 80, 'cp_min_self' -> 2.5, 'mending_threshold' -> 0.2, 'mending_reserve' -> 0.95, 'mending_throw_delay' -> 1, 'mending_fail_cooldown' -> 30, 'buff_min_hp' -> 4, 'buff_cd' -> 2, 'tm_cart_cd' -> 20, 'tm_xbow_cd' -> 40, 'tm_draw' -> 6
        }
    },
    'mace' -> {
        // Mace PvP: elytra diving, wind burst upward launch, mace smash from air
        'easy' -> {
            // combat: slow mace swings, poor aim, rare smash hits
            'reach' -> 2.8, 'aim_speed' -> 0.3,
            'crit_chance' -> 0.1,
            // smash timing: slow to react, waits longer to fall
            'smash_cd' -> 80,
            // mobility: slow wind burst, slow elytra boost
            'wind_charge_cd' -> 200,
            'elytra_boost_cd' -> 200,
            // healing: eats steak late (7 hearts)
            'eat_hp' -> 14, 'eat_cd' -> 100,
            // spacing: retreats late (2 hearts)
            'retreat_hp' -> 4, 'retreat_cd' -> 400,
            // stun slam: rare, slow, long cooldown
            'stun_slam_chance' -> 0.15, 'stun_slam_delay' -> 1, 'stun_slam_lockout' -> 100,
        },
        'medium' -> {
            // combat: moderate mace swings, decent aim
            'reach' -> 3.0, 'aim_speed' -> 0.55,
            'crit_chance' -> 0.4,
            // smash timing: reacts in time
            'smash_cd' -> 60,
            // mobility: moderate wind burst and elytra boost
            'wind_charge_cd' -> 100,
            'elytra_boost_cd' -> 100,
            // healing: eats steak at 9 hearts
            'eat_hp' -> 18, 'eat_cd' -> 60,
            // spacing: retreats at 2 hearts
            'retreat_hp' -> 4, 'retreat_cd' -> 200,
            // stun slam: moderate
            'stun_slam_chance' -> 0.35, 'stun_slam_delay' -> 1, 'stun_slam_lockout' -> 60,
        },
        'hard' -> {
            // combat: fast mace swings, good aim, frequent smash hits
            'reach' -> 3.1, 'aim_speed' -> 0.8,
            'crit_chance' -> 0.75,
            // smash timing: quick to smash from air
            'smash_cd' -> 30,
            // mobility: fast wind burst, frequent elytra runs (the wind charge is only used up close)
            'wind_charge_cd' -> 60,
            'elytra_boost_cd' -> 30,
            'mace_kite_dist' -> 3,
            // healing: eats steak early (9 hearts)
            'eat_hp' -> 18, 'eat_cd' -> 40,
            // spacing: aggressive, retreats at 2 hearts
            'retreat_hp' -> 4, 'retreat_cd' -> 120,
            // stun slam: frequent, quick
            'stun_slam_chance' -> 0.6, 'stun_slam_delay' -> 1, 'stun_slam_lockout' -> 40,
        },
        'extreme' -> {
            // combat: instant mace swings, best aim, near-guaranteed smash hits
            'reach' -> 3.2, 'aim_speed' -> 0.98,
            'crit_chance' -> 0.95,
            // smash timing: instant smash on fall
            'smash_cd' -> 15,
            // mobility: instant wind burst and elytra boost
            'wind_charge_cd' -> 20,
            'elytra_boost_cd' -> 10,
            // elytra whenever there is room to fly; after a wind burst launch, fly back down for another smash
            'mace_kite_dist' -> 1.5, 'mace_rekite' -> true,
            // healing: eats steak very early (9 hearts)
            'eat_hp' -> 18, 'eat_cd' -> 15,
            // spacing: very aggressive, retreats at 3 hearts
            'retreat_hp' -> 6, 'retreat_cd' -> 40,
            // stun slam: always, instant, short cooldown
            'stun_slam_chance' -> 1.0, 'stun_slam_delay' -> 1, 'stun_slam_lockout' -> 20,
        }
    }
};

explosive_mode(mode) -> mode == 'cpvp' || mode == 'tnt_minecart';

global_applied = null;   // difficulty + mode whose settings are loaded right now
global_nav_max_drop = 3;       // deepest drop the bot takes on purpose (3 = no fall damage)

global_explosive = false;      // is the bot whose turn it is in an explosive mode?

pb_tunable(p, key, default) -> if(has(p, key), p:key, default);

// Load a difficulty profile into the tunables (applies per-bot each tick)
apply_difficulty(level, mode) -> (
    key = [level, mode];
    if(key == global_applied, return());
    global_applied = key;
    if(level == null || !has(global_difficulty_profiles, mode) || !has(global_difficulty_profiles:mode, level), level = global_default_difficulty);
    p = global_difficulty_profiles:mode:level;
    global_sword_cd              = pb_tunable(p, 'sword_cd', 13);
    global_axe_cd                = pb_tunable(p, 'axe_cd', 20);
    global_reach                 = pb_tunable(p, 'reach', 3.1);
    global_aim_speed             = pb_tunable(p, 'aim_speed', 0.55);
    global_crit_chance           = pb_tunable(p, 'crit_chance', 0.4);
    global_axe_lockout           = pb_tunable(p, 'axe_lockout', 100);
    global_axe_swap_delay        = pb_tunable(p, 'axe_swap_delay', 3);
    global_block_dist            = pb_tunable(p, 'block_dist', 4.6);
    global_shield_predict_ticks  = pb_tunable(p, 'shield_predict_ticks', 3);
    global_shield_min_hold       = pb_tunable(p, 'shield_min_hold', 4);
    global_eat_hp                = pb_tunable(p, 'eat_hp', 10);
    global_eat_cd                = pb_tunable(p, 'eat_cd', 40);
    global_eat_chance            = pb_tunable(p, 'eat_chance', 1);   // only cpvp uses this
    global_totem_hp              = pb_tunable(p, 'totem_hp', 4);
    global_rec_exit_hp           = pb_tunable(p, 'rec_exit_hp', 10);
    global_retreat_hp            = pb_tunable(p, 'retreat_hp', 8);
    global_retreat_cd            = pb_tunable(p, 'retreat_cd', 200);
    global_pearl_cd              = pb_tunable(p, 'pearl_cd', 25);
    global_pearl_min_dist        = pb_tunable(p, 'pearl_min_dist', 10);
    global_pearl_min_hp          = pb_tunable(p, 'pearl_min_hp', 7);
    global_buff_min_hp           = pb_tunable(p, 'buff_min_hp', 6);
    global_buff_cd               = pb_tunable(p, 'buff_cd', 10);
    global_web_cd                = pb_tunable(p, 'web_cd', 10);
    global_web_drop_cd           = pb_tunable(p, 'web_drop_cd', 100);
    global_refill_interval       = pb_tunable(p, 'refill_interval', 10);
    global_mending_threshold     = pb_tunable(p, 'mending_threshold', 0.05);
    global_mending_reserve       = pb_tunable(p, 'mending_reserve', 0.6);
    global_mending_throw_delay   = pb_tunable(p, 'mending_throw_delay', 2);
    global_mending_fail_cooldown = pb_tunable(p, 'mending_fail_cooldown', 200);
    // mace-specific tunables (only present in mace profiles)
    global_smash_cd              = pb_tunable(p, 'smash_cd', 60);
    global_wind_charge_cd        = pb_tunable(p, 'wind_charge_cd', 100);
    global_elytra_boost_cd       = pb_tunable(p, 'elytra_boost_cd', 100);
    global_mace_kite_dist        = pb_tunable(p, 'mace_kite_dist', 5);   // closer than this, a wind charge beats the elytra
    global_mace_rekite           = pb_tunable(p, 'mace_rekite', false);  // fly back down after a wind burst launch
    // cpvp-specific tunables
    global_cp_delay              = pb_tunable(p, 'cp_delay', 5);
    global_cp_totem_delay        = pb_tunable(p, 'cp_totem_delay', 5);
    global_cp_anchor_cd          = pb_tunable(p, 'cp_anchor_cd', 60);
    global_cp_min_self           = pb_tunable(p, 'cp_min_self', 3);
    global_cp_bow_cd             = pb_tunable(p, 'cp_bow_cd', 240);
    // tnt_minecart-specific tunables
    global_tm_cart_cd            = pb_tunable(p, 'tm_cart_cd', 60);
    global_tm_xbow_cd            = pb_tunable(p, 'tm_xbow_cd', 200);
    global_tm_draw               = pb_tunable(p, 'tm_draw', 10);
    global_tm_chase_cd           = pb_tunable(p, 'tm_chase_cd', 120);
    // no tnt_minecart pearl, on any difficulty, comes sooner than this after the last one
    if(mode == 'tnt_minecart', global_pearl_cd = max(global_pearl_cd, global_tm_pearl_min_cd));
    // stun slam tunables
    global_stun_slam_chance      = pb_tunable(p, 'stun_slam_chance', 0.4);
    global_stun_slam_delay       = pb_tunable(p, 'stun_slam_delay', 1);
    global_stun_slam_lockout     = pb_tunable(p, 'stun_slam_lockout', 40);
    global_explosive = explosive_mode(mode);
    // explosive modes walk through deeper craters (feather falling keeps the damage low)
    global_nav_max_drop = if(global_explosive, global_cp_max_drop, 3);
);

bot_difficulty(st) -> (
    d = st:'difficulty';
    if(d == null, global_default_difficulty, d)
);

bot_combat_mode(st) -> (
    d = st:'combat_mode';
    if(d == null || !has(global_difficulty_profiles, d), global_default_combat_mode, d)
);

// An explicit true/false gamerule wins, otherwise combo follows the bot's difficulty
combo_enabled(st) -> (
    v = gamerule_for(st, 'combo');
    if(v == null, bot_difficulty(st) == 'extreme', v)
);

// /apexbot difficulty <easy|medium|hard|extreme> <target>
// /apexbot difficulty list [<target>]: show each bot's difficulty and combat mode
show_difficulty(targets) -> (
    lst = targets;
    if(type(lst) != 'list', lst = [lst]);
    shown = 0;
    for(lst,
        nm = query(_, 'name');
        if(!has(global_bots, nm) && is_fake(_), adopt_bot(nm));
        if(has(global_bots, nm),
            st = global_bots:nm;
            print('ApexBot: ' + nm + ' is on ' + bot_difficulty(st) + ' (' + bot_combat_mode(st) + ')');
            shown += 1
        )
    );
    if(shown == 0, print('ApexBot: none of the selected entities is a PvP bot'))
);

// Without a target: the bot you are looking at, or every bot if you aren't looking at one
list_difficulty_looked() -> (
    caller = pb_caller();
    looked = if(caller != null, query(caller, 'trace', 64, 'entities'), null);
    if(looked != null && has(global_bots, query(looked, 'name')),
        show_difficulty([looked]),
        names = keys(global_bots);
        if(length(names) == 0, print('ApexBot: there are no bots'); return());
        show_difficulty(filter(map(names, player(_)), _ != null))
    )
);

set_difficulty(level, targets) -> (
    level = lower(level);
    if(level == 'list', show_difficulty(targets); return());
    // Validate difficulty name - check if it exists in any mode profile
    new_levels = [];
    for(keys(global_difficulty_profiles),
        m = _;
        for(keys(global_difficulty_profiles:m),
            lvl = _;
            put(new_levels, length(new_levels), lvl)
        )
    );
    if(length(filter(new_levels, _ == level)) == 0,
        print('ApexBot: unknown difficulty ' + level + ' (use easy, medium, hard, extreme)');
        return()
    );
    lst = targets;
    if(type(lst) != 'list', lst = [lst]);
    changed = [];
    for(lst,
        nm = query(_, 'name');
        if(!has(global_bots, nm) && is_fake(_), adopt_bot(nm));
        if(has(global_bots, nm),
            st = global_bots:nm;
            put(st, 'difficulty', level);
            changed += nm
        )
    );
    if(length(changed) > 0, save_bots());
    if(length(changed) == 0,
        print('ApexBot: none of the selected entities is a PvP bot'),
        print('ApexBot: difficulty set to ' + level + ' for ' + join(', ', changed))
    )
);

// /apexbot combat_mode <mode> <target>
//   diamond_smp / sword / mace / cpvp / tnt_minecart
//   diamond_smp: full PvP bot (web, pearl, shield, axe swap)
//   sword: sword-only PvP (strafing, jump crits, steak eating)
//   mace: mace PvP (elytra diving, wind charge, mace smash from air)
set_combat_mode(mode, targets) -> (
    mode = lower(mode);
    if(!has(global_difficulty_profiles, mode),
        print('ApexBot: unknown combat mode ' + mode + ' (use diamond_smp, sword, mace, cpvp, tnt_minecart)');
        return()
    );
    lst = targets;
    if(type(lst) != 'list', lst = [lst]);
    changed = [];
    for(lst,
        nm = query(_, 'name');
        if(!has(global_bots, nm) && is_fake(_), adopt_bot(nm));
        if(has(global_bots, nm),
            st = global_bots:nm;
            if(st:'cl' != null, pb_climb_end(nm, st, global_t));
            tr_abort(nm, st);
            put(st, 'tm_buff', 0);
            put(st, 'combat_mode', mode);
            put(st, 'mc_phase', 0);
            if(mode == 'mace' && player(nm) != null,
                put(st, 'mstage', 0);
                put(st, 'mparked', {});
                put(st, 'eating', false);
                put(st, 'weapon', 'none');
                put(st, 'ctl', '');
                cmd(nm, 'stop')
            );
            if(mode == 'sword' && player(nm) != null,
                put(st, 'weapon', 'sword');
                cmd(nm, 'stop')
            );
            if(mode == 'diamond_smp' && player(nm) != null,
                put(st, 'weapon', 'sword');
                cmd(nm, 'stop')
            );
            if(mode == 'cpvp' && player(nm) != null,
                put(st, 'mstage', 0);
                put(st, 'mparked', {});
                put(st, 'eating', false);
                put(st, 'cp_bow', 0);
                put(st, 'weapon', 'none');
                put(st, 'ctl', '');
                cmd(nm, 'stop')
            );
            if(mode == 'tnt_minecart' && player(nm) != null,
                put(st, 'mstage', 0);
                put(st, 'mparked', {});
                put(st, 'eating', false);
                put(st, 'cp_bow', 0);
                put(st, 'tm', 0);
                put(st, 'tm_load', 0);
                put(st, 'weapon', 'none');
                put(st, 'ctl', '');
                cmd(nm, 'stop')
            );
            changed += nm
        )
    );
    if(length(changed) > 0, save_bots());
    if(length(changed) == 0,
        print('ApexBot: none of the selected entities is a PvP bot'),
        print('ApexBot: combat mode set to ' + mode + ' for ' + join(', ', changed))
    );
);

// ---------- helpers ----------
cmd(name, rest) -> run('player ' + name + ' ' + rest);

slot_name(i) -> if(i < 9, 'hotbar.' + i, 'inventory.' + (i - 9));
item_copy(name, a, z) -> run('item replace entity ' + name + ' ' + slot_name(z) + ' from entity ' + name + ' ' + slot_name(a));
item_clear(name, i) -> run('item replace entity ' + name + ' ' + slot_name(i) + ' with minecraft:air');

// Commands read a whole-number X or Z as the middle of the block (11 means 11.5),
// so never hand them a whole number
r2(x) -> (
    r = round(x * 100) / 100;
    if(r == floor(r), r + 0.001, r)
);

holds_shield(e) -> (
    m = query(e, 'holds', 'mainhand');
    o = query(e, 'holds', 'offhand');
    (m != null && (m:0) == 'shield') || (o != null && (o:0) == 'shield')
);

uid_of(x) -> (
    e = x;
    if(type(e) == 'string', e = player(e));
    if(e == null || type(e) != 'entity', null, query(e, 'uuid'))
);

// ---------- teams ----------
// Built on vanilla scoreboard teams (prefixed 'pb_'), so they survive deaths and restarts

// Persistent team membership file (so offline players can be removed from teams)
// teamname(with pb_ prefix) -> list of member names
global_pb_team_members = read_file('apexbot_teams', 'json');
if(global_pb_team_members == null, global_pb_team_members = {});

_pvp_team_save() -> write_file('apexbot_teams', 'json', global_pb_team_members);

pb_teams() -> filter(team_list(), (str(_) ~ '^pb_') != null);

pb_team_of(e) -> (
    t = query(e, 'team');
    if(t != null && (str(t) ~ '^pb_') != null, str(t), null)
);

pb_allies(a, c) -> (
    t = pb_team_of(a);
    t != null && t == pb_team_of(c)
);

// Is a teammate of b within r blocks of point? Keeps explosions away from friends
pb_ally_near(b, point, r) -> (
    t = pb_team_of(b);
    if(t == null, return(false));
    me = query(b, 'name');
    for(team_list(t),
        mate = player(_);
        if(_ != me && mate != null && query(mate, 'dimension') == query(b, 'dimension')
                && cp_dist(query(mate, 'pos'), point) < r,
            return(true)
        )
    );
    false
);

pb_team_exists(t) -> length(filter(pb_teams(), _ == t)) > 0;

// Take a name out of every team in the file
pb_team_forget(name) -> for(keys(global_pb_team_members),
    put(global_pb_team_members, _, (mates = global_pb_team_members:_; filter(mates, lower(_) != lower(name))))
);

// Sync one online player's vanilla team membership with our persistent file.
// Called when a player comes back online after being removed while offline,
// since vanilla scoreboard commands can't target offline players.
pb_sync_player_team(name) -> (
    b = player(name);
    if(b == null, return());
    vt = query(b, 'team');
    if(vt != null && (str(vt) ~ '^pb_') == null, vt = null);

    ft = null;
    for(keys(global_pb_team_members),
        t2 = _;
        if(length(filter(global_pb_team_members:t2, lower(_) == lower(name))) > 0, ft = t2)
    );

    // Vanilla says they're on a pb_ team, but our file doesn't list them → remove from vanilla
    if(vt != null && ft == null, team_leave(b));
    // Our file says they're on a pb_ team, but vanilla doesn't → add to vanilla
    if(vt == null && ft != null, team_add(ft, b));
);

pb_team_create(newteamname) -> (
    if((newteamname ~ '^[A-Za-z0-9_]+$') == null, print('ApexBot: use only letters, numbers and _ in team names'); return());
    t = 'pb_' + newteamname;
    if(pb_team_exists(t), print('ApexBot: team ' + newteamname + ' already exists'); return());
    team_add(t);
    team_property(t, 'friendlyFire', false);
    put(global_pb_team_members, t, []);
    _pvp_team_save();
    print('ApexBot: team ' + newteamname + ' created')
);

pb_team_delete(teamname) -> (
    t = 'pb_' + teamname;
    if(!pb_team_exists(t), print('ApexBot: no team named ' + teamname); return());
    team_remove(t);
    delete(global_pb_team_members, t);
    _pvp_team_save();
    print('ApexBot: team ' + teamname + ' deleted')
);

pb_team_join(members, teamname) -> (
    t = 'pb_' + teamname;
    added = [];
    for(filter(members, query(_, 'type') == 'player'),
        team_add(t, _);
        added += query(_, 'name')
    );
    if(length(added) == 0, print('ApexBot: only players and bots can join a team'); return());

    // The same change in the saved file. Nobody is in two teams
    for(added, pb_team_forget(_));
    put(global_pb_team_members, t, list_concat(global_pb_team_members:t || [], added));
    _pvp_team_save();
    print('ApexBot: added ' + join(', ', added) + ' to team ' + teamname)
);

pb_team_show() -> (
    teams = pb_teams();
    if(length(teams) == 0, print('ApexBot: no teams yet'); return());
    for(teams,
        mates = global_pb_team_members:_;
        if(mates == null, mates = team_list(_));
        print('§e' + slice(_, 3) + '§r (' + length(mates) + '): '
            + if(length(mates) == 0, 'empty', join(', ', map(mates, _ + if(player(_) == null, ' §7(offline)§r', '')))))
    )
);

is_valid(b, u) -> (
    e = entity_id(u);
    if(e == null || u == query(b, 'uuid') || pb_allies(b, e), return(false));
    h = query(e, 'health');
    h != null && h > 0 && query(e, 'dimension') == query(b, 'dimension')
);

dist2(b, u) -> (
    e = entity_id(u);
    if(e == null, return(999999));
    p = query(e, 'pos');
    q = query(b, 'pos');
    if(p == null || q == null, return(999999));
    (p:0 - q:0) ^ 2 + (p:1 - q:1) ^ 2 + (p:2 - q:2) ^ 2
);

// ---------- pathfinding ----------
// A* over standable block cells. Controlled by the 'pathfinding' gamerule.
// Note: solid() is false for glass, leaves, slabs and stairs, so blocks_movement() is used here.
// global_nav_max_drop defined earlier (before apply_difficulty)
global_nav_max_nodes = 500;    // search budget: raise for longer detours, lower if the server lags
global_nav_goal_drop = 48;     // how far below a flying target to look for the ground
global_nav_replan = 10;        // minimum ticks between two searches
global_nav_replan_far = 30;    // ...when the last one found no way all the way to the target (those take the longest)

global_nav_names = {};   // block name -> kind, so each name is only pattern-matched once

nav_name_kind(n) -> (
    k = global_nav_names:n;
    if(k == null,
        k = if((n ~ '^(lava|fire|soul_fire|magma_block|cactus|campfire|soul_campfire|sweet_berry_bush|powder_snow|wither_rose|pointed_dripstone)$') != null, 'hazard',
            n == 'cobweb', 'web',
            n == 'ladder', 'ladder',
            (n ~ '(_fence|_wall|fence_gate)$') != null, 'tall',
            'other');
        put(global_nav_names, n, k)
    );
    k
);

nav_type(c) -> (
    if(air(c), 'air',
        cell = block(c);
        n = str(cell);
        kind = nav_name_kind(n);
        // cpvp: fire left by explosions shouldn't stop the bot
        if(global_explosive && (n == 'fire' || n == 'soul_fire'), 'air',
            kind == 'hazard' || kind == 'web' || kind == 'ladder', kind,
            blocks_movement(cell), if(kind == 'tall', 'tall', 'wall'),
            liquid(cell), 'water',
            'air'
        )
    )
);

// cached lookup, one cache per search
nav_at(cache, x, y, z) -> (
    k = [x, y, z];
    v = get(cache, k);
    if(v == null, v = nav_type(k); put(cache, k, v));
    v
);

global_nav_open = {'air', 'water', 'web', 'ladder'};   // kinds of cells a bot can be in
global_nav_slow = {'water' -> 2, 'web' -> 8};          // extra cost of walking through them

nav_open(v) -> has(global_nav_open, v);

// Can the bot be with its feet in this cell?
nav_stand(cache, x, y, z) -> (
    feet = nav_at(cache, x, y, z);
    nav_open(feet) && nav_open(nav_at(cache, x, y + 1, z))
        && (feet == 'water' || feet == 'ladder'
            || (below = nav_at(cache, x, y - 1, z); below == 'wall' || below == 'ladder'))
);

// Height the bot ends up at when walking into column (x, z) from height y, or null if it must not
nav_landing(cache, x, y, z) -> (
    // searches ask for the same column from every side
    key = [x, y, z, 0];
    if(has(cache, key), return(cache:key));
    feet = cache:[x, y, z] || nav_at(cache, x, y, z);
    up = cache:[x, y + 1, z] || nav_at(cache, x, y + 1, z);
    land = null;
    if(has(global_nav_open, up),
        if(has(global_nav_open, feet),
            // stands here, or falls
            ly = y;
            loop(global_nav_max_drop + 1,
                if(feet == 'water' || feet == 'ladder', land = ly; break());
                below = cache:[x, ly - 1, z] || nav_at(cache, x, ly - 1, z);
                if(below == 'wall' || below == 'ladder', land = ly; break());
                if(!has(global_nav_open, below), break());
                ly += -1;
                feet = below
            ),
            // one block up
            if((feet == 'wall' || up == 'water' || up == 'ladder') && nav_open(nav_at(cache, x, y + 2, z)),
                land = y + 1
            )
        )
    );
    put(cache, key, land);
    land
);

// [cell, cost] for every move from a cell
nav_neighbors(cache, c) -> (
    [x, y, z] = c;
    res = [];
    flat = {};
    // straight up and down a ladder
    if((cache:c || nav_at(cache, x, y, z)) == 'ladder' && nav_open(nav_at(cache, x, y + 1, z)) && nav_open(nav_at(cache, x, y + 2, z)),
        put(res, null, [[x, y + 1, z], 1])
    );
    if((cache:[x, y - 1, z] || nav_at(cache, x, y - 1, z)) == 'ladder',
        put(res, null, [[x, y - 1, z], 1])
    );
    // This runs hundreds of times per search, and calling a function costs far more than looking in
    // the cache. So it looks there itself, and only calls nav_landing for columns that are new
    for([[1, 0], [-1, 0], [0, 1], [0, -1]],
        nx = x + _:0; nz = z + _:1;
        key = [nx, y, nz, 0];
        ny = if(has(cache, key), cache:key, nav_landing(cache, nx, y, nz));
        if(ny != null && (ny <= y || nav_open(nav_at(cache, x, y + 2, z))),
            cell = [nx, ny, nz];
            put(res, null, [cell, 1 + if(ny > y, 0.5, (y - ny) * 0.2) + (global_nav_slow:(cache:cell) || 0)]);
            if(ny == y, put(flat, _, true))
        )
    );
    // diagonals only on flat ground with both sides walkable, so no corner is cut over a drop
    if(length(flat) > 1,
        for([[1, 1], [1, -1], [-1, 1], [-1, -1]],
            if(has(flat, [_:0, 0]) && has(flat, [0, _:1]),
                nx = x + _:0; nz = z + _:1;
                key = [nx, y, nz, 0];
                if(if(has(cache, key), cache:key, nav_landing(cache, nx, y, nz)) == y,
                    cell = [nx, y, nz];
                    put(res, null, [cell, 1.414 + (global_nav_slow:(cache:cell) || 0)])
                )
            )
        )
    );
    res
);

// binary min-heap of [priority, cell]
nav_push(q, item) -> (
    put(q, null, item);
    i = length(q) - 1;
    while(i > 0, 32,
        up = floor((i - 1) / 2);
        if(q:up:0 <= q:i:0, break());
        tmp = q:i;
        put(q, i, q:up);
        put(q, up, tmp);
        i = up
    )
);

nav_pop(q) -> (
    top = q:0;
    last = q:(length(q) - 1);
    delete(q, length(q) - 1);
    size = length(q);
    if(size > 0,
        put(q, 0, last);
        i = 0;
        while(2 * i + 1 < size, 32,
            j = 2 * i + 1;
            if(j + 1 < size && q:(j + 1):0 < q:j:0, j += 1);
            if(q:i:0 <= q:j:0, break());
            tmp = q:i;
            put(q, i, q:j);
            put(q, j, tmp);
            i = j
        )
    );
    top
);

// horizontal octile distance (never overestimates, so the route found is the shortest)
nav_h(a, b) -> (
    dx = abs(a:0 - b:0);
    dz = abs(a:2 - b:2);
    max(dx, dz) + 0.414 * min(dx, dz)
);

// Cheapest route from start to goal as a list of cells (start excluded).
// If the goal can't be reached within the budget, leads to the closest cell found.
nav_search(cache, start, goal) -> (
    q = [[nav_h(start, goal), start]];
    cost = {};
    put(cost, start, 0);
    from = {};
    closed = {};
    best = start;
    best_score = nav_h(start, goal) + abs(start:1 - goal:1);
    n = 0;
    while(length(q) > 0 && n < global_nav_max_nodes, global_nav_max_nodes * 8,
        cur = (nav_pop(q)):1;
        if(has(closed, cur), continue());
        put(closed, cur, true);
        n += 1;
        score = nav_h(cur, goal) + abs(cur:1 - goal:1);
        if(score < best_score, best = cur; best_score = score);
        if(score == 0, break());
        so_far = cost:cur;
        for(nav_neighbors(cache, cur),
            [nb, step] = _;
            if(has(closed, nb), continue());
            g = so_far + step;
            known = cost:nb;
            if(known == null || g < known,
                put(cost, nb, g);
                put(from, nb, cur);
                nav_push(q, [g + nav_h(nb, goal), nb])
            )
        )
    );
    rev = [];
    c = best;
    while(has(from, c), global_nav_max_nodes * 8,
        put(rev, null, c);
        c = get(from, c)
    );
    path = [];
    for(range(length(rev) - 1, -1, -1), put(path, null, rev:_));
    path
);

// Cell for a position; the bot may be hanging over an edge while standing on the block beside it
nav_cell(cache, pos) -> (
    y = floor(pos:1 + 0.5);
    for([[0, 0], [0.29, 0], [-0.29, 0], [0, 0.29], [0, -0.29]],
        x = floor(pos:0 + _:0);
        z = floor(pos:2 + _:1);
        if(nav_stand(cache, x, y, z), return([x, y, z]))
    );
    [floor(pos:0), y, floor(pos:2)]
);

// Ground cell below a (possibly jumping or flying) target
nav_goal(cache, pos) -> (
    x = floor(pos:0); z = floor(pos:2); y = floor(pos:1 + 0.5);
    // a target can be high up in the air. Without the ground below it as the goal, the search would look everywhere
    for(range(0, global_nav_goal_drop), if(nav_stand(cache, x, y - _, z), return([x, y - _, z])));
    nav_cell(cache, pos)
);

// Walk a straight line, as wide as the bot. Returns the final height, or null if unsafe or blocked.
nav_trace(pos, ex, ez) -> (
    dx = ex - pos:0; dz = ez - pos:2;
    d = max(sqrt(dx * dx + dz * dz), 0.001);
    px = -dz / d * 0.29; pz = dx / d * 0.29;
    steps = max(1, ceil(d / 0.4));
    cache = {};
    y = floor(pos:1 + 0.5);
    ox = null; oz = null;
    for(range(1, steps + 1),
        sx = pos:0 + dx * _ / steps;
        sz = pos:2 + dz * _ / steps;
        cx = floor(sx); cz = floor(sz);
        // several steps are in the same column
        if(cx != ox || cz != oz,
            y = nav_landing(cache, cx, y, cz);
            if(y == null, return(null));
            ox = cx; oz = cz
        );
        for([-1, 1],
            lx = floor(sx + px * _); lz = floor(sz + pz * _);
            if(lx != cx || lz != cz,
                side = nav_landing(cache, lx, y, lz);
                if(side == null || side > y, return(null))
            )
        )
    );
    y
);

// Is it safe to walk dist blocks in direction (ux, uz)?
nav_safe(pos, ux, uz, dist) -> nav_trace(pos, pos:0 + ux * dist, pos:2 + uz * dist) != null;

// Can the bot simply run straight at the target?
nav_direct(pos, goal_pos) -> (
    dx = goal_pos:0 - pos:0; dz = goal_pos:2 - pos:2;
    if(dx * dx + dz * dz > 24 * 24, return(false));
    y = nav_trace(pos, goal_pos:0, goal_pos:2);
    y != null && abs(y - goal_pos:1) < 1.6
);

// No wall between the two pairs of eyes
nav_sight(a, b) -> (
    for([0.25, 0.5, 0.75],
        if(blocks_movement(a:0 + (b:0 - a:0) * _, a:1 + 1.5 + (b:1 - a:1) * _, a:2 + (b:2 - a:2) * _), return(false))
    );
    true
);

nav_reset(st) -> (
    put(st, 'path', null);
    put(st, 'direct_t', 0)
);

// What the bot should do to reach t:
//   null      = nothing in the way, fight normally
//   'hold'    = no safe way to get any closer
//   [x, y, z] = walk to this point next
nav_update(name, st, b, t, T) -> (
    bpos = query(b, 'pos');
    tpos = query(t, 'pos');
    hx = tpos:0 - bpos:0; hz = tpos:2 - bpos:2;
    if(hx * hx + hz * hz <= global_reach ^ 2 && abs(tpos:1 - bpos:1) < 2 && nav_sight(bpos, tpos),
        nav_reset(st);
        return(null)
    );
    if(T >= st:'direct_t',
        put(st, 'direct', nav_direct(bpos, tpos));
        put(st, 'direct_t', T + 3)
    );
    if(st:'direct', put(st, 'path', null); return(null));

    path = st:'path';
    idx = st:'pidx';
    grounded = query(b, 'on_ground') || liquid(bpos);

    // stuck check
    stuck = false;
    if(T >= st:'stuck_t',
        old = st:'stuck_pos';
        stuck = path != null && old != null && (bpos:0 - old:0) ^ 2 + (bpos:2 - old:2) ^ 2 < 0.25;
        put(st, 'stuck_pos', bpos);
        put(st, 'stuck_t', T + 20)
    );

    // (re)plan, only from the ground
    if(grounded,
        cache = {};
        age = T - st:'plan_t';
        need = path == null || stuck || age >= 40;
        wait = if(length(path || []) > 0 && path:(length(path) - 1) == st:'goal', global_nav_replan, global_nav_replan_far);
        goal = if(need || age >= wait, nav_goal(cache, tpos), null);
        if(!need && age >= wait,
            old = st:'goal';
            need = idx >= length(path) || nav_h(goal, old) > 2 || abs(goal:1 - old:1) > 1
                || (bpos:0 - path:idx:0 - 0.5) ^ 2 + (bpos:2 - path:idx:2 - 0.5) ^ 2 > 9
        );
        if(need,
            path = nav_search(cache, nav_cell(cache, bpos), goal);
            idx = 0;
            put(st, 'path', path);
            put(st, 'goal', goal);
            put(st, 'plan_t', T)
        )
    );
    if(path == null, return('hold'));

    // skip waypoints already reached
    while(idx < length(path) && (bpos:0 - path:idx:0 - 0.5) ^ 2 + (bpos:2 - path:idx:2 - 0.5) ^ 2 < 0.2
            && abs(bpos:1 - path:idx:1) < 1.2, 16,
        idx += 1
    );
    // cut corners where a straight line on the same level is safe
    if(grounded && idx < length(path),
        level = floor(bpos:1 + 0.5);
        far = idx;
        for(range(idx + 1, min(length(path), idx + 5)),
            c = path:_;
            if(c:1 != level || nav_trace(bpos, c:0 + 0.5, c:2 + 0.5) != level, break());
            far = _
        );
        idx = far
    );
    put(st, 'pidx', idx);
    if(idx >= length(path), return('hold'));
    if(stuck, cmd(name, 'jump once'));
    [wx, wy, wz] = path:idx;
    [wx + 0.5, wy, wz + 0.5]
);

// Would stepping into this column mean a harmful fall or a hazard?
nav_deadly(x, y, z) -> (
    cx = floor(x); cz = floor(z);
    v = nav_type([cx, y, cz]);
    if(v == 'hazard', return(true));
    if(v != 'air', return(false));
    for(range(1, global_nav_max_drop + 2),
        u = nav_type([cx, y - _, cz]);
        if(u == 'hazard', return(true));
        if(u != 'air' && u != 'web', return(false))
    );
    true
);

// cpvp: explosion craters are not ledges. Only lava or a very deep drop counts
cp_deadly(x, y, z) -> (
    cx = floor(x); cz = floor(z);
    if(blocks_movement(cx, y, cz), return(false));
    for(range(0, global_cp_ledge_depth + 1),
        if(str(block(cx, y - _, cz)) == 'lava', return(true));
        if(blocks_movement(cx, y - _, cz) || liquid(cx, y - _, cz), return(false))
    );
    true
);

ledge_at(x, y, z) -> if(global_explosive, cp_deadly(x, y, z), nav_deadly(x, y, z));

// Safety net: sneak near deadly edges (a sneaking player can't walk off a block).
// Runs after the AI each tick, because every 'stop' command also cancels sneaking.
ledge_guard(name) -> (
    st = global_bots:name;
    b = player(name);
    if(st == null || b == null || st:'cl' != null, return());
    danger = false;
    if(gamerule_for(st, 'pathfinding') && (st:'fighting' || st:'mstage' > 0) && query(b, 'on_ground'),
        [x, py, z] = query(b, 'pos');
        y = floor(py + 0.5);
        // during a planned safe drop only look where the bot is actually moving
        path = st:'path';
        idx = st:'pidx';
        dropping = path != null && idx < length(path) && path:idx:1 < y;
        if(!dropping,
            seen = {};
            for([[1, 0], [-1, 0], [0, 1], [0, -1], [0.7, 0.7], [0.7, -0.7], [-0.7, 0.7], [-0.7, -0.7]],
                px = x + _:0 * 0.6;
                pz = z + _:1 * 0.6;
                column = [floor(px), floor(pz)];
                if(!has(seen, column),
                    put(seen, column, true);
                    if(ledge_at(px, y, pz), danger = true; break())
                )
            )
        );
        [mx, my, mz] = query(b, 'motion');
        sp = sqrt(mx * mx + mz * mz);
        if(!danger && sp > 0.02,
            danger = ledge_at(x + mx / sp * 1.1, y, z + mz / sp * 1.1)
        )
    );
    if(danger,
        cmd(name, 'sneak');
        put(st, 'guard', true),
        st:'guard',
        cmd(name, 'unsneak');
        put(st, 'guard', false);
        put(st, 'ctl', '')   // re-issue movement so sprinting resumes
    )
);

// ---------- armor mending ----------
// Player inventory slots: 0-8 hotbar, 9-35 main, 36 feet, 37 legs, 38 chest, 39 head, 40 offhand
global_armor_slots = [36, 37, 38, 39];

// Vanilla max durability = piece base * material multiplier.
// (inventory_get only reports components that differ from the item's default, so max_damage is usually absent.)
global_armor_base = {'helmet' -> 11, 'chestplate' -> 16, 'leggings' -> 15, 'boots' -> 13};
global_armor_mult = {'leather' -> 5, 'copper' -> 11, 'chainmail' -> 15, 'iron' -> 15, 'golden' -> 7, 'diamond' -> 33, 'netherite' -> 37};

is_xp(it) -> it != null && ((it:0) ~ (global_slot_items:'experience_bottle')) != null;

has_mending(it) -> it != null && (str(it:2) ~ 'minecraft:mending') != null;

item_damage(it) -> (
    if(it == null, return(0));
    m = str(it:2) ~ 'minecraft:damage[^0-9]{1,4}([0-9]+)';
    if(m == null, 0, number(m))
);

item_default_durability(id) -> (
    if((id ~ 'turtle_helmet$') != null, return(275));
    if((id ~ 'elytra$') != null, return(432));
    for(keys(global_armor_mult),
        mat = _;
        for(keys(global_armor_base),
            if((id ~ (mat + '_' + _ + '$')) != null, return(global_armor_base:_ * global_armor_mult:mat))
        )
    );
    0
);

global_max_durability = {};   // item name -> durability

item_max_durability(it) -> (
    if(it == null, return(0));
    // custom max_damage component wins
    m = str(it:2) ~ 'minecraft:max_damage[^0-9]{1,4}([0-9]+)';
    if(m != null, return(number(m)));
    id = it:0;
    // the rest only depends on the kind of item, so it is worked out once
    if(!has(global_max_durability, id), put(global_max_durability, id, item_default_durability(id)));
    global_max_durability:id
);

// Remaining durability of an armor slot, 0.0 - 1.0. null if empty, no Mending, or unknown item.
armor_pct(b, slot) -> (
    it = inventory_get(b, slot);
    if(!has_mending(it), return(null));
    max_dmg = item_max_durability(it);
    if(max_dmg <= 0, return(null));
    1.0 - item_damage(it) / max_dmg
);

// Most worn armor slot at/below the threshold, or null
armor_needing_mending(b) -> (
    worst = null;
    worst_pct = 2;
    for(global_armor_slots,
        p = armor_pct(b, _);
        if(p != null && p <= global_mending_threshold && p < worst_pct,
            worst = _;
            worst_pct = p
        )
    );
    worst
);

count_xp_bottles(b) -> (
    n = 0;
    for(range(0, 36),
        it = inventory_get(b, _);
        if(is_xp(it), n += it:1)
    );
    n
);

// Hotbar index (0-8) holding XP bottles, preferring the configured slot
mend_hotbar_xp(b) -> (
    x = global_xp_bottle_slot - 1;
    if(is_xp(inventory_get(b, x)), return(x));
    for(range(0, 9), if(is_xp(inventory_get(b, _)), return(_)));
    null
);

// Make sure bottles are in the hotbar. An item occupying the XP slot is parked
// where the bottles came from and put back by mend_restore.
mend_prepare(name, st, b) -> (
    if(mend_hotbar_xp(b) != null, return(true));
    src = null;
    for(range(9, 36), if(is_xp(inventory_get(b, _)), src = _; break()));
    if(src == null, return(false));
    x = global_xp_bottle_slot - 1;
    cur = inventory_get(b, x);
    n = (inventory_get(b, src)):1;
    if(cur == null,
        item_copy(name, src, x);
        item_clear(name, src),
        item_copy(name, x, src);
        inventory_set(b, x, n, 'experience_bottle');
        put(st, 'mswap', true);
        put(st, 'msrc', src);
        put(st, 'mx_id', cur:0)
    );
    true
);

mend_restore(name, st, b) -> (
    if(st:'mswap' == true,
        x = global_xp_bottle_slot - 1;
        src = st:'msrc';
        parked = inventory_get(b, src);
        cur = inventory_get(b, x);
        if(parked != null && (parked:0) == st:'mx_id' && (cur == null || is_xp(cur)),
            rem = if(cur == null, 0, cur:1);
            item_copy(name, src, x);
            if(rem > 0,
                inventory_set(b, src, rem, 'experience_bottle'),
                item_clear(name, src)
            )
        )
    );
    put(st, 'mswap', false)
);

// ---------- optimal XP allocation ----------
// life = remaining durability / (wear per hit * importance). XP is "poured" into the pieces with the
// lowest life until the bottle budget is spent, so no piece breaks much earlier than the others.

// Worn piece, or the same piece while it is parked in the inventory
mend_item(st, b, slot) -> (
    if(has(st:'mparked', slot),
        inventory_get(b, st:'mparked':slot:0),
        inventory_get(b, slot)
    )
);

// Wear per hit (Unbreaking on armor: 60% + 40% / (level + 1)) times importance
mend_rate(it, slot) -> (
    m = str(it:2) ~ 'minecraft:unbreaking[^0-9]{1,4}([0-9]+)';
    lvl = if(m == null, 0, number(m));
    (0.6 + 0.4 / (lvl + 1)) * global_mending_importance:slot
);

// [slot, remaining, max, rate] for every Mending armor piece, worn or parked
mend_pieces(st, b) -> (
    res = [];
    for(global_armor_slots,
        it = mend_item(st, b, _);
        if(has_mending(it),
            mx = item_max_durability(it);
            if(mx > 0, put(res, length(res), [_, mx - item_damage(it), mx, mend_rate(it, _)]))
        )
    );
    res
);

// Water filling: find the highest common life T the budget can pay for. Returns slot -> target durability.
mend_plan(st, b) -> (
    pieces = mend_pieces(st, b);
    if(length(pieces) == 0, return({}));
    budget = min(count_xp_bottles(b), global_mending_max_xp - st:'mused') * global_mending_avg_repair;

    cap = null;
    floor_t = 0;
    for(pieces,
        [slot, left, mx, rate] = _;
        c = mx / rate;
        if(cap == null || c < cap, cap = c);
        floor_t = max(floor_t, 2 * global_mending_threshold * c)   // never aim right at the trigger point
    );
    lo = 0;
    hi = max(global_mending_reserve * cap, floor_t);
    loop(12,
        mid = (lo + hi) / 2;
        cost = 0;
        for(pieces,
            [slot, left, mx, rate] = _;
            cost += max(0, min(mx, mid * rate) - left)
        );
        if(cost > budget, hi = mid, lo = mid)
    );
    plan = {};
    for(pieces,
        [slot, left, mx, rate] = _;
        put(plan, slot, min(mx, floor(lo * rate)))
    );
    plan
);

// Total durability still missing to reach the plan
mend_deficit(st, b) -> (
    total = 0;
    for(mend_pieces(st, b),
        [slot, left, mx, rate] = _;
        if(has(st:'mplan', slot), total += max(0, st:'mplan':slot - left))
    );
    total
);

// ---------- parking pieces so they stop taking XP ----------
// Swaps need no free slot: the piece trades places with an inventory item, using the cursor as temp.
mend_slot_id(slot) -> if(slot == 40, 'weapon.offhand', ['armor.feet', 'armor.legs', 'armor.chest', 'armor.head']:(slot - 36));

mend_copy(name, from, to) -> run('item replace entity ' + name + ' ' + to + ' from entity ' + name + ' ' + from);

// Returns false (and changes nothing) if the game refuses to put the item in the equipment slot
mend_swap(name, b, eq, inv) -> (
    before = inventory_get(b, eq);
    mend_copy(name, mend_slot_id(eq), 'player.cursor');
    mend_copy(name, slot_name(inv), mend_slot_id(eq));
    changed = inventory_get(b, eq) != before;
    if(changed, mend_copy(name, 'player.cursor', slot_name(inv)));
    run('item replace entity ' + name + ' player.cursor with minecraft:air');
    changed
);

// Inventory slot to trade with: an empty one if possible, otherwise any item that can't take XP
mend_partner(st, b) -> (
    used = map(keys(st:'mparked'), st:'mparked':_:0);
    if(st:'mswap' == true, put(used, length(used), st:'msrc'));
    free = filter(range(9, 36), slot = _; length(filter(used, _ == slot)) == 0);
    for(free, if(inventory_get(b, _) == null, return(_)));
    for(free,
        it = inventory_get(b, _);
        if(!is_xp(it) && !has_mending(it) && (it:0 ~ 'water_bucket') == null, return(_))
    );
    null
);

mend_park(name, st, b, slot) -> (
    if(has(st:'mparked', slot), return());
    id = (inventory_get(b, slot)):0;
    inv = mend_partner(st, b);
    if(inv != null && mend_swap(name, b, slot, inv), put(get(st, 'mparked'), slot, [inv, id]))
);

mend_unpark(name, st, b, slot) -> (
    if(!has(st:'mparked', slot), return());
    [inv, id] = st:'mparked':slot;
    it = inventory_get(b, inv);
    if(it == null || (it:0) != id || mend_swap(name, b, slot, inv),
        delete(st:'mparked', slot)
    )
);

mend_equip_all(name, st, b) -> for(keys(st:'mparked'), mend_unpark(name, st, b, _));

// While no enemy is near, only pieces still below target stay on (plus anything that can't take XP).
// A damaged Mending shield in the offhand is parked too. Otherwise everything is worn.
mend_loadout(name, st, b, safe) -> (
    if(!safe, mend_equip_all(name, st, b); return());
    for(mend_pieces(st, b),
        [slot, left, mx, rate] = _;
        if(left < mx && has(st:'mplan', slot) && left >= st:'mplan':slot,
            mend_park(name, st, b, slot),
            mend_unpark(name, st, b, slot)
        )
    );
    off = mend_item(st, b, 40);
    if(has_mending(off) && item_damage(off) > 0, mend_park(name, st, b, 40))
);

// Nearest valid target of a fighting bot, or null
mend_threat(st, b) -> (
    if(st:'fighting' != true, return(null));
    c = filter(st:'targets', is_valid(b, _));
    if(length(c) == 0, return(null));
    entity_id((sort_key(c, dist2(b, _))):0)
);

mend_threat_within(st, b, d) -> (
    t = mend_threat(st, b);
    t != null && dist2(b, query(t, 'uuid')) < d * d
);

// Survival comes first: let the totem / golden apple logic take over
mend_unsafe(st, b) -> (
    hp = query(b, 'health');
    if(hp == null || hp <= global_totem_hp || st:'rec' == true || st:'eating' == true, return(true));
    apple = inventory_get(b, global_apple_slot - 1);
    gamerule_for(st, 'eating') && hp < global_eat_hp && apple != null
        && ((apple:0) ~ (global_slot_items:'golden_apple')) != null
);

// Hand the bot back to the normal AI
mend_finish(name, st, b, T, delay) -> (
    mend_equip_all(name, st, b);
    mend_restore(name, st, b);
    cmd(name, 'stop');
    put(st, 'mstage', 0);
    put(st, 'mend_ok', T + delay);
    put(st, 'weapon', 'none');   // forces weapon re-selection
    put(st, 'ctl', '');
    put(st, 'ctl_t', 0);
    put(st, 'blk', 0);
    put(st, 'chk_t', -1)
);

mend_run_start(name, st, T) -> (
    cmd(name, 'stop');
    cmd(name, 'move forward');
    cmd(name, 'sprint');
    put(st, 'mstart', T);
    put(st, 'mstage', 1)
);

// Escape with a pearl if possible, otherwise sprint away
mend_retreat(name, st, b, T, t) -> (
    mend_equip_all(name, st, b);   // full armor before moving
    pearl = inventory_get(b, global_pearl_slot - 1);
    tm = bot_combat_mode(st) == 'tnt_minecart';
    safe_aim = if(tm, tm_away_aim(b, t, global_mending_pearl_dist), null);
    if((!tm || safe_aim != null)
            && gamerule_for(st, 'pearling') && pearl != null && ((pearl:0) ~ (global_slot_items:'ender_pearl')) != null
            && st:'pfly' < 0 && T >= st:'pearl_ok' && T >= st:'retreat_ok'
            && query(b, 'health') >= global_pearl_min_hp && query(b, 'health') < global_retreat_hp,
        [bx, by, bz] = query(b, 'pos');
        [tx, ty, tz] = query(t, 'pos');
        dx = bx - tx; dz = bz - tz;
        hd = max(sqrt(dx * dx + dz * dz), 0.001);
        aim = [bx + dx / hd * global_mending_pearl_dist,
               by + 1.62 + global_retreat_up * global_mending_pearl_dist,
               bz + dz / hd * global_mending_pearl_dist];
        if(tm, aim = safe_aim);
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_pearl_slot);
        cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
        put(st, 'pa', aim);
        put(st, 'mstage', 2),
        // no pearl to throw: run, and drop webs behind if the enemy is close
        mend_run_start(name, st, T);
        if(dist2(b, query(t, 'uuid')) < global_retreat_enemy_dist ^ 2 && can_web_drop(name, st, b, T),
            web_drop_start(name, st, T)
        )
    )
);

// Run directly away from the threat, turning if the way is blocked or leads off a cliff
mend_steer(name, b, t, T) -> (
    pos = query(b, 'pos');
    [bx, by, bz] = pos;
    [tx, ty, tz] = query(t, 'pos');
    dx = bx - tx; dz = bz - tz;
    hd = max(sqrt(dx * dx + dz * dz), 0.001);
    nx = dx / hd; nz = dz / hd;
    rx = null; rz = null;
    for([0, 45, -45, 90, -90, 135, -135],
        cx = nx * cos(_) - nz * sin(_);
        cz = nx * sin(_) + nz * cos(_);
        if(nav_safe(pos, cx, cz, 2), rx = cx; rz = cz; break())
    );
    if(rx == null, cmd(name, 'stop'); return());   // cornered: stay put
    cmd(name, 'look at ' + r2(bx + rx * 8) + ' ' + r2(by + 1.62) + ' ' + r2(bz + rz * 8));
    cmd(name, 'move forward');
    cmd(name, 'sprint');
    if(query(b, 'on_ground') && blocks_movement(bx + rx * 0.9, by + 0.3, bz + rz * 0.9), cmd(name, 'jump once'))
);

// st:'mstage': 0 idle, 1 running away, 2 throwing pearl, 3 pearl in flight, 4 throwing xp, 5 collecting orbs
// Returns true while mending owns the bot's tick.
auto_mend(name, st, b, T) -> (
    ms = st:'mstage';
    if(ms == null, ms = 0);

    if(ms == 0,
        if(!gamerule_for(st, 'mending') || T < st:'mend_ok', return(false));
        if(st:'pstage' > 0 || st:'ostage' > 0 || st:'rstage' > 0 || st:'wstage' > 0, return(false));
        if(armor_needing_mending(b) == null || count_xp_bottles(b) == 0 || mend_unsafe(st, b) || !mend_prepare(name, st, b),
            put(st, 'mend_ok', T + global_mending_check_interval);
            return(false)
        );
        cmd(name, 'stop');
        put(st, 'mused', 0);
        put(st, 'mparked', {});
        put(st, 'mplan', mend_plan(st, b));
        put(st, 'mburst', 0);
        put(st, 'mhold', 0);
        put(st, 'mtimer', T + 1);
        put(st, 'weapon', 'none');
        put(st, 'ctl', 'mend');
        put(st, 'blk', 0);
        put(st, 'chk_t', -1);
        if(mend_threat_within(st, b, global_mending_safe_dist),
            mend_retreat(name, st, b, T, mend_threat(st, b)),
            put(st, 'mstage', 4)
        );
        return(true)
    );

    if(!gamerule_for(st, 'mending') || mend_unsafe(st, b),
        mend_finish(name, st, b, T, 40);
        return(false)
    );

    if(ms == 1,
        t = mend_threat(st, b);
        if(t == null || !mend_threat_within(st, b, global_mending_safe_dist) || T - st:'mstart' >= global_mending_retreat_timeout,
            cmd(name, 'stop');
            put(st, 'mhold', T + global_mending_throw_window);
            put(st, 'mtimer', T + 2);
            put(st, 'mstage', 4),
            mend_steer(name, b, t, T)
        );
        return(true)
    );

    if(ms == 2,
        aim = st:'pa';
        cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
        cmd(name, 'use once');
        put(st, 'pearl_ok', T + global_pearl_cd);
        put(st, 'retreat_ok', T + global_retreat_cd);
        put(st, 'pfly', T);
        put(st, 'mpos', query(b, 'pos'));
        put(st, 'mtimer', T + 40);
        put(st, 'mstage', 3);
        return(true)
    );

    if(ms == 3,
        p = query(b, 'pos');
        q = st:'mpos';
        landed = (p:0 - q:0) ^ 2 + (p:2 - q:2) ^ 2 > 16;
        if(landed || T >= st:'mtimer',
            if(landed, put(st, 'pfly', -1));
            mend_run_start(name, st, T)   // keeps running if still too close
        );
        return(true)
    );

    // stages 4 and 5
    if(T >= st:'mhold' && mend_threat_within(st, b, global_mending_resume_dist),
        mend_retreat(name, st, b, T, mend_threat(st, b));
        return(true)
    );
    if(mend_deficit(st, b) <= 0,
        mend_finish(name, st, b, T, global_mending_check_interval);
        return(true)
    );
    safe = !mend_threat_within(st, b, global_mending_safe_dist);
    mend_loadout(name, st, b, safe);
    if(T < st:'mtimer', return(true));
    if(ms == 5, put(st, 'mstage', 4));

    if(st:'mused' >= global_mending_max_xp || !mend_prepare(name, st, b),
        mend_finish(name, st, b, T, global_mending_fail_cooldown);
        return(true)
    );
    if(st:'mburst' <= 0,
        // orbs have landed: re-plan with the real durability and the bottles left
        put(st, 'mplan', mend_plan(st, b));
        missing = mend_deficit(st, b);
        if(missing <= 0,
            mend_finish(name, st, b, T, global_mending_check_interval);
            return(true)
        );
        mend_loadout(name, st, b, safe);
        put(st, 'mburst', min(max(1, floor(missing / global_mending_avg_repair)), global_mending_max_burst))
    );

    cmd(name, 'hotbar ' + (mend_hotbar_xp(b) + 1));
    cmd(name, 'look down');
    cmd(name, 'use once');
    put(st, 'mused', st:'mused' + 1);
    put(st, 'mburst', st:'mburst' - 1);
    if(st:'mburst' <= 0,
        put(st, 'mstage', 5);
        put(st, 'mtimer', T + global_mending_collect_delay),
        put(st, 'mtimer', T + global_mending_throw_delay)
    );
    true
);

// Re-equip parked pieces if the app is unloaded or reloaded mid-repair
__on_close() -> (
    save_bots();
    for(keys(global_bots),
        st = global_bots:_;
        b = player(_);
        if(b != null && st:'mstage' > 0, mend_finish(_, st, b, global_t, 0));
        if(b != null, tr_abort(_, st))
    )
);

// The 1, 2 or 4 columns of blocks that somebody at p stands in, as [x, z]. The one under their middle comes first
web_columns(p) -> (
    x = floor(p:0); z = floor(p:2);
    ox = floor(p:0 - 0.29); if(ox == x, ox = floor(p:0 + 0.29));
    oz = floor(p:2 - 0.29); if(oz == z, oz = floor(p:2 + 0.29));
    cols = [[x, z]];
    if(oz != z, put(cols, null, [x, oz]));
    if(ox != x,
        put(cols, null, [ox, z]);
        if(oz != z, put(cols, null, [ox, oz]))
    );
    cols
);

// The cobweb at the target's feet, or null. Webs higher up (waist, head) are ignored on purpose.
web_at_feet(t) -> (
    p = query(t, 'pos');
    if(p == null, return(null));
    y = floor(p:1 + 0.1);
    first(map(web_columns(p), [_:0, y, _:1]), str(block(_)) == 'cobweb')
);

// Find the highest cobweb cell the bot is trapped in (feet, waist, or head level).
web_highest(b) -> (
    p = query(b, 'pos');
    if(p == null, return(null));
    cols = web_columns(p);
    for([1.7, 1.0, 0.1],
        y = floor(p:1 + _);
        c = first(cols, str(block(_:0, y, _:1)) == 'cobweb');
        if(c != null, return([c:0, y, c:1]))
    );
    null
);

// The cobweb the bot's eyes are in, or null
web_eye_cell(b) -> (
    p = query(b, 'pos');
    if(p == null, return(null));
    y = floor(p:1 + query(b, 'eye_height'));
    first(map(web_columns(p), [_:0, y, _:1]), str(block(_)) == 'cobweb')
);

// Water on top of the feet web: where to aim at the top face of the web the bot stands in, or null.
// A bot that stands on the corner of 4 blocks has several webs at its feet: the nearest one that can be reached goes first.
web_top_aim(b) -> (
    p = query(b, 'pos');
    if(p == null, return(null));
    y = floor(p:1 + 0.1);
    webs = filter(map(web_columns(p), [_:0, y, _:1]), str(block(_)) == 'cobweb');
    for(sort_key(webs, cp_dist(p, _ + [0.5, 0.5, 0.5])),
        c = _;
        above = c + [0, 1, 0];
        aim = [c:0 + 0.5, c:1 + 0.98, c:2 + 0.5];
        if(!blocks_movement(above) && str(block(above)) != 'cobweb' && web_aim_ok(b, c, aim),
            return(aim)
        )
    );
    null
);

// Water at the side of the head web: a point to look at along a cardinal direction, or null.
// The bucket goes in the cell behind the web (the way back from where the bot looks), so that cell has to be free.
web_card_aim(b) -> (
    c = web_eye_cell(b);
    if(c == null, return(null));
    p = query(b, 'pos');
    eh = p:1 + query(b, 'eye_height');
    for([[1, 0], [-1, 0], [0, 1], [0, -1]],
        w = [c:0 - _:0, c:1, c:2 - _:1];
        if(air(w:0, w:1, w:2), return([p:0 + _:0 * 5, eh, p:2 + _:1 * 5]))
    );
    null
);

// Look where the water goes: down, or at the stored point
web_look(name, st) -> (
    a = st:'waim';
    if(a == null,
        cmd(name, 'look down'),
        cmd(name, 'look at ' + r2(a:0) + ' ' + r2(a:1) + ' ' + r2(a:2))
    )
);

// True if there are still cobwebs at waist or head level above the target's feet.
// Used to keep the bot aiming at the exposed feet while the head is still covered.
web_above_feet(t) -> (
    p = query(t, 'pos');
    if(p == null, return(false));
    low = floor(p:1 + 1.0);
    high = floor(p:1 + 1.7);
    first(web_columns(p), str(block(_:0, low, _:1)) == 'cobweb' || (high != low && str(block(_:0, high, _:1)) == 'cobweb')) != null
);

// Returns [cell, aim] for the web at the target's feet, or null. aim is where the bot looks:
// the top face of the block under the web, or the cell itself if there is nothing solid under it.
web_bubble_bottom(t) -> (
    c = web_at_feet(t);
    if(c == null, return(null));
    if(blocks_movement(c:0, c:1 - 1, c:2),
        [c, [c:0 + 0.5, c:1 - 0.05, c:2 + 0.5]],
        [c, [c:0 + 0.5, c:1 + 0.5, c:2 + 0.5]]
    )
);

// Water source blocks around a cell, to find the one the bot just poured
web_sources(c) -> (
    found = [];
    for(range(-2, 3), ox = _;
        for(range(-1, 3), oy = _;
            for(range(-2, 3), oz = _;
                n = [c:0 + ox, c:1 + oy, c:2 + oz];
                if(pb_is_source(n), put(found, null, n))
            )
        )
    );
    found
);

// Can the bot reach that point with a bucket from where it stands, without a wall in between?
web_aim_ok(b, cell, aim) -> (
    e = query(b, 'pos');
    if(e == null, return(false));
    e = [e:0, e:1 + 1.62, e:2];
    d = cp_dist(e, aim);
    if(d > global_web_water_reach, return(false));
    for(range(1, 7),
        f = _ / 7;
        if(blocks_movement(e:0 + (aim:0 - e:0) * f, e:1 + (aim:1 - e:1) * f, e:2 + (aim:2 - e:2) * f), return(false))
    );
    // the bucket ray must not hit a higher cobweb first, or the water lands up there
    for(range(1, 31),
        f = _ / 30;
        c = [floor(e:0 + (aim:0 - e:0) * f), floor(e:1 + (aim:1 - e:1) * f), floor(e:2 + (aim:2 - e:2) * f)];
        if(c:1 > cell:1 && str(block(c)) == 'cobweb', return(false))
    );
    true
);

// ---------- picking up water ----------
pb_item_slot(b, id) -> (
    found = null;
    for(range(0, 36),
        it = inventory_get(b, _);
        if(it != null && it:0 == id, found = _; break())
    );
    found
);

pb_is_source(c) -> str(block(c)) == 'water' && str(block_state(block(c), 'level')) == '0';

// Water level: 0 = source, 1-7 = flowing (higher = further along), 8+ = falling; null = not water
pb_water_level(c) -> if(str(block(c)) == 'water', number(str(block_state(block(c), 'level'))), null);

// Follow water upstream from c to the source feeding it; done = cells already followed
pb_trace_source(c, done) -> (
    src = null;
    steps = 0;
    while(c != null && steps < 64, 64,
        steps += 1;
        lv = pb_water_level(c);
        next = null;
        if(!has(done, c) && lv != null,
            put(done, c, true);
            up = c + [0, 1, 0];
            if(lv == 0, src = c,
                // falling, or fed from above
                lv >= 8 || pb_water_level(up) != null, next = up,
                // otherwise step to the neighbour closer to the source
                best = lv;
                for([[1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1]],
                    n = c + _;
                    nl = pb_water_level(n);
                    if(nl != null,
                        if(nl >= 8, nl = 0);
                        if(nl < best, best = nl; next = n)
                    )
                )
            )
        );
        c = next
    );
    src
);

// All water sources in a box around pos
pb_water_sources(pos, r, h) -> (
    water = [];
    scan(map(pos, floor(_)), [r, h, r],
        if(str(_) == 'water', put(water, null, [_x, _y, _z]))
    );
    found = [];
    done = {};
    for(water,
        src = pb_trace_source(_, done);
        if(src != null, put(found, null, src))
    );
    found
);

pb_clear_view(a, c) -> (
    clear = true;
    for([0.2, 0.4, 0.6, 0.8],
        if(blocks_movement(a:0 + (c:0 - a:0) * _, a:1 + (c:1 - a:1) * _, a:2 + (c:2 - a:2) * _), clear = false)
    );
    clear
);

// Is an enemy close enough that wandering off for water is a bad idea?
pb_enemy_near(st, b, pos) -> (
    near = false;
    if(st:'fighting',
        for(st:'targets',
            if(is_valid(b, _) && cp_dist(pos, query(entity_id(_), 'pos')) < 4, near = true)
        )
    );
    near
);

// Nearest water source the bot can go for, skipping ones it recently failed to reach
pb_water_pick(st, b, pos, out, T) -> (
    if(!out && pb_enemy_near(st, b, pos), return(null));
    seen = st:'wf_seen';
    r = if(out, global_water_scan_range_out, global_water_scan_range);
    pick = null;
    for(sort_key(pb_water_sources(pos, r, 2), cp_dist(pos, _)),
        cell = _;
        if(!has(seen, cell) || T >= seen:cell, pick = cell; break())
    );
    pick
);

// Throw a pearl at the water, if the bot has one and the arc is clear
pb_water_pearl(name, st, b, pos, centre, T) -> (
    hd = sqrt((centre:0 - pos:0) ^ 2 + (centre:2 - pos:2) ^ 2);
    if(!gamerule_for(st, 'pearling') || hd <= global_water_pearl_dist || T < st:'pearl_ok'
            || query(b, 'health') < global_eat_hp + 5, return(false));
    it = inventory_get(b, global_pearl_slot - 1);
    if(it == null || it:0 != 'ender_pearl', return(false));
    eye = [pos:0, pos:1 + 1.62, pos:2];
    aim = [centre:0, centre:1 + global_pearl_arc * hd * hd, centre:2];
    // check the path, allowing for the drop, up to just short of the water
    clear = true;
    for(range(1, 20),
        f = _ / 20;
        sag = global_pearl_arc * hd * hd * f * f;
        if(blocks_movement(eye:0 + (aim:0 - eye:0) * f, eye:1 + (aim:1 - eye:1) * f - sag, eye:2 + (aim:2 - eye:2) * f),
            clear = false)
    );
    if(!clear, return(false));
    cmd(name, 'stop');
    cmd(name, 'hotbar ' + global_pearl_slot);
    cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
    put(st, 'wf_p', T);
    put(st, 'wf_from', pos);
    put(st, 'wf_t', T + 200);
    put(st, 'pearl_ok', T + global_pearl_cd);
    true
);

pb_water_end(name, st, T) -> (
    put(st, 'wf', null);
    put(st, 'wf_path', null);
    put(st, 'wf_p', 0);
    put(st, 'wf_scan', T + global_water_scan_every);
    put(st, 'weapon', 'none');   // re-selects the weapon
    put(st, 'sh_up', false);
    put(st, 'ctl', '');
    cmd(name, 'stop')
);

pb_water_fail(name, st, T) -> (
    seen = st:'wf_seen';
    put(seen, st:'wf', T + 600);
    put(st, 'wf_seen', seen);
    pb_water_end(name, st, T)
);

// True while fetching water owns this tick
water_scoop(name, st, b, T) -> (
    if(st:'wf' == null && (T < st:'wf_scan' || !query(b, 'on_ground')), return(false));
    pos = query(b, 'pos');
    out = pb_item_slot(b, 'water_bucket') == null;
    if(st:'wf' == null,
        // the random extra ticks keep several bots from scanning on the same tick
        put(st, 'wf_scan', T + if(out, global_water_scan_every_out, global_water_scan_every) + floor(rand(5)));
        if(pb_item_slot(b, 'bucket') == null || st:'eating' || query(b, 'health') < global_eat_hp, return(false));
        cell = pb_water_pick(st, b, pos, out, T);
        if(cell == null, return(false));
        put(st, 'wf', cell);
        put(st, 'wf_t', T + 100 + floor(cp_dist(pos, cell) * 10));
        put(st, 'wf_path', null);
        put(st, 'wf_p', 0);
        cmd(name, 'stop')
    );
    cell = st:'wf';
    bucket = pb_item_slot(b, 'bucket');
    // picked up, or gone
    if(!pb_is_source(cell) || bucket == null, pb_water_end(name, st, T); return(false));
    if(T > st:'wf_t' || query(b, 'health') < global_eat_hp, pb_water_fail(name, st, T); return(false));

    centre = [cell:0 + 0.5, cell:1 + 0.5, cell:2 + 0.5];
    eye = [pos:0, pos:1 + 1.62, pos:2];

    // wf_p: 0 = no pearl, > 0 = tick it was aimed, -1 = used up
    if(st:'wf_p' > 0,
        if(T == st:'wf_p' + 1, cmd(name, 'use once'));
        if(cp_dist(pos, st:'wf_from') >= 3 || T - st:'wf_p' > 60,
            put(st, 'wf_p', -1);
            put(st, 'wf_path', null)
        );
        return(true)
    );
    if(out && st:'wf_p' == 0 && query(b, 'on_ground') && pb_water_pearl(name, st, b, pos, centre, T), return(true));

    if(cp_dist(eye, centre) <= 3.5 && pb_clear_view(eye, centre),
        // close enough: hold an empty bucket and scoop
        dst = global_water_slot - 1;
        held = inventory_get(b, dst);
        if(held == null || held:0 != 'bucket', hotbar_swap(name, b, dst, bucket); return(true));
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_water_slot);
        cmd(name, 'look at ' + r2(centre:0) + ' ' + r2(centre:1) + ' ' + r2(centre:2));
        if(T % 4 == 0, cmd(name, 'use once')),

        // walk there
        way = centre;
        if(!nav_direct(pos, [centre:0, cell:1, centre:2]),
            path = st:'wf_path';
            if(path == null,
                if(!query(b, 'on_ground'), return(true));
                cache = {};
                path = nav_search(cache, nav_cell(cache, pos), nav_goal(cache, centre));
                put(st, 'wf_path', path);
                put(st, 'wf_i', 0)
            );
            i = st:'wf_i';
            while(i < length(path) && (pos:0 - path:i:0 - 0.5) ^ 2 + (pos:2 - path:i:2 - 0.5) ^ 2 < 0.2, 16, i += 1);
            put(st, 'wf_i', i);
            if(i >= length(path), pb_water_fail(name, st, T); return(false));
            way = [path:i:0 + 0.5, path:i:1, path:i:2 + 0.5]
        );
        cmd(name, 'look at ' + r2(way:0) + ' ' + r2(pos:1 + 1.62) + ' ' + r2(way:2));
        cmd(name, 'move forward');
        cmd(name, 'sprint');
        if(query(b, 'on_ground') && way:1 > pos:1 + 0.6, cmd(name, 'jump once'))
    );
    true
);

// ---------- water refill ----------
water_refill(name, st, b, T) -> (
    if(T < st:'wref_t', return());
    put(st, 'wref_t', T + max(global_refill_interval, global_water_refill_delay));
    dst = global_water_slot - 1;
    cur = inventory_get(b, dst);

    // Stricter regex match for namespaced ID
    water_pat = global_slot_items:'water_bucket';
    if(cur != null && ((cur:0) ~ water_pat) != null, return());
    // Never touch a filled hotbar slot (wrong-item handling is ensure_water_bucket's job).
    if(cur != null, return());

    src = null;
    for(range(9, 36),
        it = inventory_get(b, _);
        if(src == null && it != null && ((it:0) ~ water_pat) != null, src = _)
    );
    if(src == null, return());

    // Move exactly one bucket into the empty hotbar slot and clear the source.
    item_copy(name, src, dst);
    item_clear(name, src)
);

ensure_water_bucket(name, st, b) -> (
    dst = global_water_slot - 1;
    cur = inventory_get(b, dst);
    water_pat = global_slot_items:'water_bucket';

    // Already has a water bucket in the hotbar slot: nothing to do.
    if(cur != null && ((cur:0) ~ water_pat) != null, return(true));

    // Find a water bucket anywhere in inventory (not the hotbar slot).
    src = null;
    for(range(0, 36),
        it = inventory_get(b, _);
        if(it != null && _ != dst && ((it:0) ~ water_pat) != null, src = _; break())
    );
    if(src == null, return(false));

    // If the hotbar slot holds a wrong item, park it in an empty inventory slot.
    if(cur != null,
        buf = null;
        for(range(9, 36),
            if(inventory_get(b, _) == null,
                buf = _;
                break()
            )
        );
        if(buf == null, return(false));
        item_copy(name, dst, buf);
        item_clear(name, dst);
    );

    // Move exactly one water bucket stack into the hotbar slot. Never clear
    // any other bucket — the rest of the inventory is left untouched.
    item_copy(name, src, dst);
    item_clear(name, src);
    true
);

ensure_cobweb(name, st, b) -> (
    dst = global_cobweb_slot - 1;
    cur = inventory_get(b, dst);
    cobweb_pat = global_slot_items:'cobweb';
    
    // If dst already has cobweb, clear ALL OTHER cobwebs everywhere
    if(cur != null && ((cur:0) ~ cobweb_pat) != null,
        for(range(0, 36),
            it = inventory_get(b, _);
            if(it != null && _ != dst && ((it:0) ~ cobweb_pat) != null,
                item_clear(name, _)
            )
        );
        return(true)
    );
    
    // Find cobweb source in ALL slots (0-35)
    src = null;
    for(range(0, 36),
        it = inventory_get(b, _);
        if(it != null && _ != dst && ((it:0) ~ cobweb_pat) != null, src = _; break())
    );
    if(src == null, return(false));
    
    // If dst has wrong item, move it to empty inventory slot first
    if(cur != null,
        buf = null;
        for(range(9, 36),
            if(inventory_get(b, _) == null,
                buf = _;
                break()
            )
        );
        if(buf == null, return(false));
        item_copy(name, dst, buf);
        item_clear(name, dst);
        item_copy(name, src, dst);
        item_clear(name, src);
        item_copy(name, buf, src);
        item_clear(name, buf);
        return(true)
    );
    
    // dst is empty - move cobweb there, clear any other cobwebs
    item_copy(name, src, dst);
    item_clear(name, src);
    for(range(0, 36),
        it = inventory_get(b, _);
        if(it != null && _ != dst && ((it:0) ~ cobweb_pat) != null,
            item_clear(name, _)
        )
    );
    true
);

// ---------- cobweb escape (Water Bucket first, Pearl for tall webs and as the fallback, diamond_smp only) ----------
// st:'wmode': 'down' (look down: the water lands on top of the web the bot's head is in), 'cardinal' (look along a cardinal
// direction: the water lands at the side of the head web), 'top' (the top face of the web at the feet), all stages 1-5,
// or 'pearl' (stages 6-7). Every stage has a time limit and every way out goes
// through web_finish, so the bot can never be left standing frozen in the middle of an escape.

web_go(st, stage, T) -> (
    put(st, 'wstage', stage);
    put(st, 'wst', T)
);

web_has_water(b) -> (
    pat = global_slot_items:'water_bucket';
    for(range(0, 36),
        it = inventory_get(b, _);
        if(it != null && ((it:0) ~ pat) != null, return(true))
    );
    false
);

// Where to throw an escape pearl from inside the web: away from the enemy, never at the bot's own feet. null = cornered
web_pearl_aim(b, st) -> (
    cands = filter(st:'targets', is_valid(b, _));
    if(length(cands) > 0,
        t = entity_id((sort_key(cands, dist2(b, _))):0);
        aim = tm_away_aim(b, t, 10);
        if(aim != null, return(aim))
    );
    [bx, by, bz] = query(b, 'pos');
    for([0, 45, 90, 135, 180, 225, 270, 315],
        aim = [bx + cos(_) * 10, by + 1.62 + global_retreat_up * 10, bz + sin(_) * 10];
        if(tm_pearl_clear(b, aim, 12), return(aim))
    );
    null
);

// The one way out of a web escape: give the hotbar back, set the cooldown, remember if it worked
web_finish(name, st, b, T, ok) -> (
    mode = st:'wmode';
    cmd(name, 'stop');
    restore_slot = if(st:'wsave_weapon' == 'axe', global_axe_slot,
                   st:'wsave_weapon' == 'shield', global_totem_slot,
                   global_sword_slot);
    cmd(name, 'hotbar ' + restore_slot);
    put(st, 'weapon', st:'wsave_weapon');
    put(st, 'sh_up', false);
    put(st, 'ctl', st:'wsave_ctl');
    put(st, 'ctl_t', 0);
    put(st, 'wstage', 0);
    put(st, 'wmode', null);
    // water still lying there (the pickup missed)? go and get it
    put(st, 'waim', null);
    if(mode != 'pearl' && mode != null && st:'wtarget' != null && b != null,
        left = pb_water_sources(st:'wtarget', 2, 3);
        if(length(left) > 0 && pb_item_slot(b, 'bucket') != null,
            put(st, 'wf', left:0);
            put(st, 'wf_t', T + 100);
            put(st, 'wf_path', null)
        )
    );
    put(st, 'wtarget', null);
    // a failure makes the next try use the next way out (water -> pearl, pearl -> water)
    put(st, 'wfails', if(ok, 0, if(st:'wfails' == null, 0, st:'wfails') + 1));
    put(st, 'web_ok', T + if(ok && mode != 'pearl', max(global_web_cd, global_water_refill_delay), max(global_web_cd, 20)));
    if(mode != 'pearl' && mode != null, put(st, 'wref_t', T + global_water_refill_delay))
);

web_escape(name, st, b, T) -> (
    // diamond_smp only
    if(bot_combat_mode(st) != 'diamond_smp', return(false));

    ws = st:'wstage';
    if(ws > 0,
        // watchdog: no escape and no single step may last for ever
        if(T - st:'wt0' > global_web_max_time || T - st:'wst' > global_web_stage_time,
            web_finish(name, st, b, T, false);
            return(true)
        );
        put(st, 'ctl', ''); put(st, 'ctl_t', 0);

        if(ws == 1,
            cmd(name, 'hotbar ' + global_water_slot);
            web_look(name, st);
            web_go(st, 2, T);
            return(true)
        );

        if(ws == 2,
            // the bucket must really be a full water bucket, or it would only scoop or do nothing
            held = inventory_get(b, global_water_slot - 1);
            if(held == null || ((held:0) ~ (global_slot_items:'water_bucket')) == null,
                web_finish(name, st, b, T, false);
                return(true)
            );
            web_look(name, st);
            cmd(name, 'use once');
            // water at the side needs time to flow into the web, so it stays down longer
            put(st, 'wwait', if(st:'wmode' == 'cardinal', global_web_flow_wait,
                                st:'wmode' == 'down', global_web_down_wait,
                                global_web_pickup_delay));
            web_go(st, 3, T);
            return(true)
        );

        if(ws == 3,
            // give the water time to flow into the web and break it
            web_look(name, st);
            w = st:'wwait' - 1;
            put(st, 'wwait', w);
            if(web_highest(b) == null,
                put(st, 'wres', true);
                web_go(st, 4, T),
                w <= 0,
                // water is down but the web is still there: scoop the water back up and let the next try use another way
                put(st, 'wres', false);
                web_go(st, 4, T)
            );
            return(true)
        );

        if(ws == 4,
            // aim back at the source: straight down if it is in the bot's own column
            pos = query(b, 'pos');
            near = pb_water_sources(pos, 2, 3);
            src = null;
            for(sort_key(near, cp_dist(pos, _ + [0.5, 0, 0.5])), src = _; break());
            if(src == null,
                cmd(name, 'look down'),
                cmd(name, 'look at ' + r2(src:0 + 0.5) + ' ' + r2(src:1 + 0.5) + ' ' + r2(src:2 + 0.5))
            );
            cmd(name, 'use once');
            web_go(st, 5, T);
            return(true)
        );

        if(ws == 5,
            web_finish(name, st, b, T, st:'wres');
            return(true)
        );

        // ws == 6: pearl escape, thrown away from the bot (a pearl at its own feet would go nowhere)
        if(ws == 6,
            pearl_item = inventory_get(b, global_pearl_slot - 1);
            aim = web_pearl_aim(b, st);
            if(pearl_item == null || ((pearl_item:0) ~ (global_slot_items:'ender_pearl')) == null || aim == null,
                web_finish(name, st, b, T, false);
                return(true)
            );
            cmd(name, 'stop');
            cmd(name, 'hotbar ' + global_pearl_slot);
            cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
            cmd(name, 'use once');
            put(st, 'pearl_ok', T + global_pearl_cd);
            put(st, 'wpt', T);
            web_go(st, 7, T);
            return(true)
        );

        // ws == 7: wait for the pearl to land. Out of the web = it worked, still in it after a while = it didn't
        if(ws == 7,
            if(web_highest(b) == null,
                web_finish(name, st, b, T, true),
                T - st:'wpt' >= 16,
                web_finish(name, st, b, T, false)
            );
            return(true)
        );

        // a stage number nobody knows: never stay stuck on it
        web_finish(name, st, b, T, false);
        return(true)
    );

    // DETECTION
    if(T < st:'web_ok', return(false));
    if(st:'eating' || st:'pstage' > 0 || st:'ostage' > 0 || st:'rstage' > 0, return(false));

    c = web_highest(b);
    if(c == null, put(st, 'wfails', 0); return(false));

    // Head (or upper body) in a web: water on top of it, then at its side. Only the feet in a web: water on top
    // of that web, then straight down. A pearl is the last way out. A failed try moves on to the next one.
    order = if(web_above_feet(b), ['down', 'cardinal', 'pearl'], ['top', 'down', 'pearl']);
    options = filter(order,
        if(_ == 'pearl', has_pearls(b) && web_pearl_aim(b, st) != null,
            web_has_water(b) && (_ == 'down' || (_ == 'top' && web_top_aim(b) != null) || (_ == 'cardinal' && web_card_aim(b) != null)))
    );
    if(length(options) == 0,
        put(st, 'web_ok', T + 20);
        return(false)
    );
    fails = st:'wfails';
    if(fails == null, fails = 0);
    idx = min(fails, length(options) - 1);
    mode = options:idx;
    if(mode != 'pearl' && !ensure_water_bucket(name, st, b),
        put(st, 'web_ok', T + 20);
        return(false)
    );
    put(st, 'waim', if(mode == 'top', web_top_aim(b), mode == 'cardinal', web_card_aim(b), null));

    put(st, 'wsave_weapon', st:'weapon');
    put(st, 'wsave_ctl', st:'ctl');
    put(st, 'wtarget', c);
    put(st, 'wmode', mode);
    put(st, 'wt0', T);
    web_go(st, if(mode == 'pearl', 6, 1), T);
    cmd(name, 'stop');
    return(true)
);

// ---------- web bubble without pearls ----------
// Webs go between the bot and the enemy (never on the bot itself), then the bot runs.
// st:'wb': 0 idle, 1-3 placing webs, 4 placed, 5 running away

has_pearls(b) -> (
    it = inventory_get(b, global_pearl_slot - 1);
    it != null && ((it:0) ~ (global_slot_items:'ender_pearl')) != null
);

can_web_drop(name, st, b, T) -> (
    gamerule_for(st, 'web_bubble') && T >= st:'wb_ok'
        && !(gamerule_for(st, 'pearling') && has_pearls(b))
        && ensure_cobweb(name, st, b)
);

web_drop_start(name, st, T) -> (
    cmd(name, 'stop');
    put(st, 'wb', 1);
    put(st, 'wbt', T + 1);
    put(st, 'wb_ok', T + global_web_drop_cd)
);

web_drop_end(name, st) -> (
    cmd(name, 'stop');
    put(st, 'wb', 0);
    put(st, 'weapon', 'none');
    put(st, 'ctl', '');
    put(st, 'ctl_t', 0);
    put(st, 'blk', 0);
    put(st, 'chk_t', -1)
);

// Returns true while it owns the bot's tick
web_drop(name, st, b, T) -> (
    stage = st:'wb';
    if(!(stage > 0), return(false));
    t = mend_threat(st, b);
    if(t == null || query(b, 'health') <= global_totem_hp,
        web_drop_end(name, st);
        return(false)
    );

    if(stage == 5,
        if(T >= st:'wbt', web_drop_end(name, st); return(false));
        mend_steer(name, b, t, T);
        return(true)
    );

    if(T < st:'wbt', return(true));

    if(stage <= 3,
        if(!ensure_cobweb(name, st, b),
            put(st, 'wb', 4);
            return(true)
        );
        [bx, by, bz] = query(b, 'pos');
        [tx, ty, tz] = query(t, 'pos');
        dx = tx - bx; dz = tz - bz;
        hd = max(sqrt(dx * dx + dz * dz), 0.001);
        nx = dx / hd; nz = dz / hd;
        ang = [0, 45, -45]:(stage - 1);
        cx = floor(bx + (nx * cos(ang) - nz * sin(ang)) * global_web_drop_dist) + 0.5;
        cz = floor(bz + (nx * sin(ang) + nz * cos(ang)) * global_web_drop_dist) + 0.5;
        y = floor(by + 0.01);
        loop(2, if(!solid(cx, y - 1, cz), y += -1));
        cmd(name, 'hotbar ' + global_cobweb_slot);
        cmd(name, 'look at ' + r2(cx) + ' ' + y + ' ' + r2(cz));
        cmd(name, 'use once');
        put(st, 'wb', stage + 1);
        put(st, 'wbt', T + 2);
        return(true)
    );

    // all placed
    if(st:'mstage' == 1,
        // mending retreat: carry on running there
        web_drop_end(name, st);
        mend_run_start(name, st, T),
        web_run_start(name, st, T)
    );
    true
);

web_run_start(name, st, T) -> (
    cmd(name, 'stop');
    cmd(name, 'move forward');
    cmd(name, 'sprint');
    put(st, 'wb', 5);
    put(st, 'wbt', T + global_web_run_time)
);

// ---------- buff potions ----------
global_buff_kinds = {};   // data of a potion -> its entry in global_buffs, or null

// Which buff this potion is, or null
buff_entry(it) -> (
    if(it == null || (it:0) != 'splash_potion', return(null));
    data = str(it:2);
    // every kind of potion is only looked at once
    if(!has(global_buff_kinds, data),
        if(length(global_buff_kinds) > 200, global_buff_kinds = {});
        text = data + ' | ' + try(item_display_name(it), '');
        put(global_buff_kinds, data, first(global_buffs, (text ~ ('(?i)' + _:1)) != null))
    );
    global_buff_kinds:data
);

buff_missing(b, entry) -> (
    e = query(b, 'effect', entry:0);
    e == null || ((e:1) >= 0 && (e:1) < entry:2)
);

potion_needed(b, st, T, it) -> (
    entry = buff_entry(it);
    if(entry == null || !buff_missing(b, entry), return(false));
    last = (st:'buff_used'):(entry:0);
    last == null || T - last > 100
);

// True while a buff is still waiting to be thrown, or the last one hasn't landed yet
buff_pending(b, st, T) -> (
    for(values(st:'buff_used'), if(T - _ < 10, return(true)));
    if(potion_needed(b, st, T, inventory_get(b, global_potion_slot - 1)), return(true));
    for(range(9, 36), if(potion_needed(b, st, T, inventory_get(b, _)), return(true)));
    false
);

buff_fetch(name, st, b, T) -> (
    if(T < st:'buff_t', return());
    put(st, 'buff_t', T + global_refill_interval);
    dst = global_potion_slot - 1;
    cur = inventory_get(b, dst);
    if(potion_needed(b, st, T, cur), return());
    src = null; tmp = null;
    for(range(9, 36),
        it = inventory_get(b, _);
        if(it == null,
            if(tmp == null, tmp = _),
            if(src == null && potion_needed(b, st, T, it), src = _)
        )
    );
    if(src == null, return());
    if(cur == null,
        item_copy(name, src, dst);
        item_clear(name, src),
        if(tmp == null, return());
        item_copy(name, dst, tmp);
        item_copy(name, src, dst);
        item_copy(name, tmp, src);
        item_clear(name, tmp)
    )
);

show_stats(bot) -> (
    b = player(bot);
    if(b == null, print('ApexBot: no online player named ' + bot); return());
    if(!has(global_bots, bot), print('ApexBot: no bot state for ' + bot); return());

    st = global_bots:bot;
    diff = bot_difficulty(st);
    mode = bot_combat_mode(st);

    // Sync vanilla team membership with our persistent file (fixes players
    // removed while offline who are now back online)
    pb_sync_player_team(bot);

    print('§e=== ApexBot Stats: ' + bot + ' ===');
    print('§bDifficulty: §r' + diff);
    print('§bCombat Mode: §r' + mode);
    print('§bState: §r' + if(st:'fighting' == true, 'fighting', 'idle'));
    team = pb_team_of(b);
    print('§bTeam: §r' + if(team == null, 'none', slice(team, 3)));
    print('§bHP: §r' + floor(query(b, 'health') * 10) / 10);
    pos = query(b, 'pos');
    print('§bPosition: §r' + floor(pos:0) + ', ' + floor(pos:1) + ', ' + floor(pos:2));
    if(st:'targets' != null,
        allp = player('all');
        tnames = map(st:'targets',
            uuid = _;
            ent = first(allp, query(_, 'uuid') == uuid);
            if(ent != null, query(ent, 'name'), uuid)
        );
        print('§bTargets: §r' + length(st:'targets') + ' tracked (' + join(', ', tnames) + ')')
    );
    print('§bGamerules:');
    for(keys(global_gamerules),
        rule = _;
        resolved = gamerule_for(st, rule);
        overridden = has(st, 'gamerules') && has(st:'gamerules', rule);
        print('  §b' + rule + '§r = ' + gamerule_text(resolved) + ' §7' + if(overridden, '(per-bot)', '(global)'))
    );
    if(mode == 'tnt_minecart',
        print('§bTNT Cart Stage: §r' + st:'tm')
    );
    if(mode == 'mace',
        print('§bMace Stage: §r' + st:'mc_phase')
    );
    if(mode == 'cpvp',
        print('§bCrossbow Stage: §r' + st:'cp_bow')
    )
);

// ---------- auto sort ----------
// Whatever kit a bot is given, and however it is arranged, gets moved into the layout its
// combat mode expects: best armor on, offhand filled, hotbar in order. Anything that has
// no hotbar slot waits in the main inventory.

pb_slot_id(i) -> if(i < 36, slot_name(i), mend_slot_id(i));

// Swap the contents of two inventory slots. src must hold an item. Nothing is lost if the
// game refuses the move.
pb_trade(name, b, dst, src) -> (
    before = inventory_get(b, dst);
    from = pb_slot_id(src);
    to = pb_slot_id(dst);
    if(before != null, mend_copy(name, to, 'player.cursor'));
    mend_copy(name, from, to);
    if(inventory_get(b, dst) != before,
        if(before == null,
            run('item replace entity ' + name + ' ' + from + ' with minecraft:air'),
            mend_copy(name, 'player.cursor', from)
        )
    );
    if(before != null, run('item replace entity ' + name + ' player.cursor with minecraft:air'))
);

// Which of two matching items is better: gear by material and enchantments, potions by
// whether they are a buff the bot knows how to use
pb_item_score(it) -> (
    id = it:0;
    if((id ~ '(_sword|_axe|_helmet|_chestplate|_leggings|_boots)$') != null,
        tier = if((id ~ '(^|:)netherite_') != null, 6,
            (id ~ '(^|:)diamond_') != null, 5,
            (id ~ '(^|:)iron_') != null, 4,
            (id ~ '(^|:)(chainmail|stone|turtle)_') != null, 3,
            (id ~ '(^|:)copper_') != null, 2.5,
            (id ~ '(^|:)golden_') != null, 2,
            1);
        tier + if((str(it:2) ~ 'enchantments') != null, 0.5, 0),
        (id ~ 'splash_potion$') != null,
        if(buff_entry(it) == null, 0, 1),
        0
    )
);

global_sort_slots = map(range(0, 37), if(_ == 36, 40, _));   // everything but the armor

// Fill slot dst with the best item matching the first pattern that matches anything.
// The item already there wins a tie. used = slots that are already spoken for.
pb_claim(name, b, inv, used, dst, patterns) -> (
    if(has(used, dst), return());
    best = null;
    best_score = -1;
    for(patterns,
        pat = _;
        // the item already there goes first, so it wins a tie
        if((inv:dst:0 ~ pat) != null, best = dst; best_score = pb_item_score(inv:dst));
        for(global_sort_slots,
            if(inv:_ != null && _ != dst && !has(used, _) && (inv:_:0 ~ pat) != null,
                score = pb_item_score(inv:_);
                if(score > best_score, best = _; best_score = score)
            )
        );
        if(best != null, break())
    );
    if(best == null, return());
    if(best != dst,
        pb_trade(name, b, dst, best);
        put(inv, dst, inventory_get(b, dst));
        put(inv, best, inventory_get(b, best))
    );
    put(used, dst, true)
);

// Hotbar layout of the bot's combat mode: [slot 1-9, patterns in order of preference]
pb_layout(st, b, inv, T) -> (
    mode = bot_combat_mode(st);
    danger = gamerule_for(st, 'totem') && (query(b, 'health') <= global_totem_hp || inv:40 == null);
    guard = if(danger, ['totem_of_undying$', 'shield$'], ['shield$', 'totem_of_undying$']);
    if(mode == 'cpvp',
        [
            [global_cp_sword, ['_sword$']], [global_cp_anchor, ['respawn_anchor$']], [global_cp_axe, ['_axe$']],
            [global_cp_apple, ['golden_apple$']], [global_cp_glow, ['glowstone$']], [global_cp_pearl, ['ender_pearl$']],
            [global_cp_guard, guard], [global_cp_obby, ['(^|:)obsidian$']], [global_cp_crystal, ['end_crystal$']]
        ],
        mode == 'tnt_minecart',
        [
            [global_tm_sword, ['_sword$']], [global_tm_rail, [global_tm_rail_pat]], [global_tm_axe, ['_axe$']],
            [global_tm_apple, ['golden_apple$']], [global_tm_cart, ['tnt_minecart$']], [global_tm_pearl, ['ender_pearl$']],
            [global_tm_guard, guard], [global_tm_flint, ['flint_and_steel$']], [global_tm_bow, [global_tm_bow_pat]]
        ],
        mode == 'mace',
        // leave a buff potion that is about to be thrown in the wind charge slot
        wind = if(st:'fighting' && potion_needed(b, st, T, inv:(global_wind_slot - 1)),
            ['splash_potion$'], ['wind_charge$', 'splash_potion$']);
        [
            [global_sword_slot, ['_sword$']], [global_mace_slot, ['(^|:)mace$']], [global_axe_slot, ['_axe$']],
            [global_apple_slot, ['golden_apple$']], [global_wind_slot, wind], [global_pearl_slot, ['ender_pearl$']],
            [global_totem_slot, ['shield$']], [global_rocket_slot, ['firework_rocket$']],
            [global_water_slot, ['water_bucket$', '(^|:)bucket$']]
        ],
        // diamond_smp and sword
        [
            [global_sword_slot, ['_sword$']], [global_xp_bottle_slot, ['experience_bottle$']], [global_axe_slot, ['_axe$']],
            [global_apple_slot, ['golden_apple$']], [global_potion_slot, ['splash_potion$']], [global_pearl_slot, ['ender_pearl$']],
            [global_totem_slot, ['totem_of_undying$', 'shield$']], [global_cobweb_slot, ['cobweb$']],
            [global_water_slot, ['water_bucket$', '(^|:)bucket$']]
        ]
    )
);

// True while some action is borrowing or holding a slot, so items must stay where they are
pb_sort_blocked(st) -> (
    mode = bot_combat_mode(st);
    st:'eating' || st:'mstage' > 0 || st:'ostage' > 0 || st:'pstage' > 0 || st:'rstage' > 0 || st:'wstage' > 0
        || st:'wb' > 0 || st:'wf' != null || st:'cl' != null || st:'mc_phase' > 0 || st:'cp_bow' > 0
        || st:'tm' > 0 || st:'tr' > 0 || st:'tm_buff' > 0 || st:'tm_load' > 0
        // after a totem swap the offhand and slot 7 are traded on purpose
        || (st:'rec' && mode != 'cpvp' && mode != 'tnt_minecart')
);

pb_autosort(name, st, b, T) -> (
    if(T < st:'refill_t' || pb_sort_blocked(st), return());
    put(st, 'refill_t', T + global_refill_interval);
    inv = map(range(0, 41), inventory_get(b, _));
    // nothing has changed since it was last in order
    if(inv == st:'sorted' && pb_layout(st, b, inv, T) == st:'sorted_as', return());
    found = copy(inv);
    used = {};
    mode = bot_combat_mode(st);
    smp = mode == 'diamond_smp' || mode == 'sword';

    // armor
    for([[39, '_helmet$'], [38, '_chestplate$'], [37, '_leggings$'], [36, '_boots$']],
        [slot, pat] = _;
        pb_claim(name, b, inv, used, slot, [pat])
    );

    // offhand: diamond_smp blocks with it, the other modes keep a totem there
    pb_claim(name, b, inv, used, 40, [if(smp, 'shield$', 'totem_of_undying$')]);

    // hotbar
    for(pb_layout(st, b, inv, T),
        [slot, patterns] = _;
        pb_claim(name, b, inv, used, slot - 1, patterns)
    );

    // no shield for the offhand: a spare totem will do
    if(smp, pb_claim(name, b, inv, used, 40, ['totem_of_undying$']));

    // move whatever doesn't belong on the hotbar out of the way
    for(range(0, 9),
        if(!has(used, _) && inv:_ != null,
            slot = _;
            free = first(range(9, 36), inv:_ == null);
            if(free != null,
                pb_trade(name, b, free, slot);
                put(inv, free, inventory_get(b, free));
                put(inv, slot, inventory_get(b, slot))
            )
        )
    );

    done = inv == found;
    put(st, 'sorted', if(done, inv, null));
    put(st, 'sorted_as', if(done, pb_layout(st, b, inv, T), null))
);

// ---------- commands ----------
// Fresh per-bot state map
new_bot_state(difficulty) -> (
    {
        'spawned' -> false, 'fighting' -> false, 'targets' -> [],
        'weapon' -> 'sword', 'difficulty' -> difficulty, 'combat_mode' -> global_default_combat_mode,
        'strafe' -> 1, 'strafe_t' -> 0, 'last_atk' -> 0, 'noblock' -> 0,
        'noaxe' -> 0, 'axe_pending' -> false, 'ctl' -> '', 'ctl_t' -> 0,
        'blk' -> 0, 'crit_try' -> false, 'crit_until' -> 0, 'crit_jumped_t' -> -100,
        'chk_t' -> -1, 'chk_hp' -> 0, 'chk_w' -> 'sword',
        // Web Escape State
        'web_ok' -> 0, 'wba' -> 0, 'wba_src' -> null, 'wba_before' -> [], 'wba_feet' -> 0, 'wba_tries' -> 0, 'wstage' -> 0, 'wwait' -> 0, 'wmode' -> null, 'waim' -> null, 'wt0' -> 0, 'wst' -> 0, 'wfails' -> 0, 'wres' -> false, 'wpt' -> 0, 'wsave_weapon' -> 'none', 'wsave_ctl' -> '', 'wtarget' -> null, 'wref_t' -> 0,
        'wf' -> null, 'wf_t' -> 0, 'wf_scan' -> 0, 'wf_path' -> null, 'wf_i' -> 0, 'wf_seen' -> {}, 'wf_p' -> 0, 'wf_from' -> null,
        // Pearl State (includes webbing)
        'pstage' -> 0, 'pearl_until' -> 0, 'pearl_ok' -> 0, 'pfly' -> -1, 'pmode' -> 'chase', 'pa' -> null, 'retreat_ok' -> 0,
        // Buff State
        'buff_t' -> 0, 'ostage' -> 0, 'buff_ok' -> 0, 'buff_used' -> {}, 'refill_t' -> 0, 'sorted' -> null, 'sorted_as' -> null,
        // Recovery State
        'rec' -> false, 'rstage' -> 0, 'rdir' -> 'in', 'rec_t' -> 0,
        // Target tracking
        'bp' -> null, 'bpt' -> -10, 'pp' -> null, 'ptid' -> null, 'ppt' -> -10,
        // Eating State
        'eating' -> false, 'eat_end' -> 0, 'eat_ok' -> 0, 'last_hp' -> 20, 'hurt_t' -> -1000,
        // Mending State
        'wb' -> 0, 'wbt' -> 0, 'wb_ok' -> 0,
        'combo_hit' -> -1000, 'mend_ok' -> 0, 'mstage' -> 0, 'mparked' -> {}, 'mplan' -> {}, 'mtimer' -> 0, 'mstart' -> 0, 'mhold' -> 0, 'mpos' -> null,
        'mburst' -> 0, 'mused' -> 0, 'mswap' -> false, 'msrc' -> 0, 'mx_id' -> null,
        // Stun Slam State (mace): ssl 0 idle, 1 axe hit done; ssl_t = next step / lockout end
        'ssl' -> 0, 'ssl_t' -> 0,
        // Hotbar shield and offhand totem
        'sh_up' -> false, 'hit_t' -> -1000, 'totem_t' -> 0,
        'seen' -> {}, 'brace' -> 0, 'threat' -> null,
        // Mace State
        'mc_phase' -> 0, 'mc_t' -> 0, 'mc_peak' -> 0, 'mc_next' -> 0, 'mc_wind_ok' -> 0, 'mc_fly_ok' -> 0,
        'mc_hit' -> -100, 'mc_mlg' -> false, 'mc_rocket' -> 0, 'mc_again' -> false, 'mc_rekite' -> false,
        'buff_wait' -> null,
        // CPVP State
        'cp_next' -> 0, 'cp_anchor_t' -> 0, 'cp_empty' -> null, 'cp_bow' -> 0, 'cp_bow_t' -> 0, 'cp_shot_t' -> 0,
        // TNT minecart State: tm 0 idle, 1 rail, 2 cart, 3 fire, 4 log cover, 5 shoot / draw, 6 bow drawing (bow: 4 -> 5 -> 6 -> 1 -> 2, the insta cart)
        'tm' -> 0, 'tm_load' -> 0, 'tm_t' -> 0, 'tm_dead' -> 0, 'tm_next' -> 0, 'tm_xbow_t' -> 0, 'tm_rest' -> 0,
        'tm_cell' -> null, 'tm_fire' -> null, 'tm_log' -> null, 'tm_xbow' -> false,
        // TNT minecart buffing (hotbar slot being thrown) and shulker restocking
        // chase pearls and the melee fallback
        // cart stall timer, and healing after a retreat
        'tm_seen' -> 0, 'tm_seen_t' -> 0, 'heal_t' -> 0, 'skip_t' -> 0,
        // climbing / building
        'cl' -> null, 'cl_next' -> 0, 'cl_slot' -> null,
        'chase_t' -> 0, 'chased_at' -> -1000, 'chase_from' -> null, 'nospot' -> 0, 'melee_until' -> 0,
        'tm_buff' -> 0, 'tr' -> 0, 'tr_t' -> 0, 'tr_ok' -> 0, 'tr_start' -> 0, 'tr_cell' -> null,
        'tr_aim' -> null, 'tr_pos' -> null, 'tr_mining' -> false, 'tr_got' -> 0, 'junk_t' -> 0,
        // Pathfinding State
        'path' -> null, 'pidx' -> 0, 'goal' -> null, 'plan_t' -> 0, 'direct' -> false, 'direct_t' -> 0,
        'stuck_pos' -> null, 'stuck_t' -> 0, 'guard' -> false,
        // Spawn TP
        'ax' -> null, 'ay' -> 0, 'az' -> 0,
        'tp' -> false, 'dim' -> 'overworld', 'sx' -> 0, 'sy' -> 0, 'sz' -> 0, 'syaw' -> 0
    }
);

is_fake(p) -> p != null && query(p, 'player_type') == 'fake';

// Room for a bot to stand with its feet in this block?
pb_fits(x, y, z) -> !blocks_movement(x, y, z) && !blocks_movement(x, y + 1, z);

// The spot on the block the player is looking at, or null if there is none
pb_look_spot(caller) -> (
    hit = query(caller, 'trace', 64, 'blocks');
    if(hit == null, return(null));
    [x, y, z] = pos(hit);
    top = if(blocks_movement(x, y, z), y + 1, y);   // grass, flowers etc. are stood in
    if(pb_fits(x, top, z), return([x + 0.5, top, z + 0.5]));

    // no room on top (looking at the side of a wall): use the ground in front of that face
    exact = query(caller, 'trace', 64, 'blocks', 'exact');
    way = query(caller, 'pos') + [0, query(caller, 'eye_height'), 0] - exact;
    p = exact + way / max(sqrt(way:0 ^ 2 + way:1 ^ 2 + way:2 ^ 2), 0.001) * 0.4;
    [x, y, z] = map(p, floor(_));
    for(range(10),
        if(blocks_movement(x, y - 1, z), break());
        y += -1
    );
    if(pb_fits(x, y, z), [x + 0.5, y, z + 0.5], null)
);

spawn_bot(name) -> (
    if(length(name) > 16, print('ApexBot: names can be at most 16 characters'); return());
    b = player(name);
    if(b != null && !has(global_bots, name) && !is_fake(b),
        print('ApexBot: a player named ' + name + ' is already online');
        return()
    );
    delete(global_bots, name);
    if(b != null,
        run('effect clear ' + name);
        run('clear ' + name);
        cmd(name, 'kill')
    );

    diff = _saved_setting(global_saved_difficulty, name);
    st = new_bot_state(if(diff == null, global_default_difficulty, diff));
    cm = _saved_setting(global_saved_combat_mode, name);
    if(cm != null,
        put(st, 'combat_mode', cm);
        if(cm != 'sword' && cm != 'diamond_smp', put(st, 'weapon', 'none'))
    );
    rules = _saved_setting(global_bot_gamerules, name);
    if(rules != null, put(st, 'gamerules', copy(rules)));
    caller = player();
    if(caller != null,
        pos = query(caller, 'pos');
        yaw = query(caller, 'yaw');
        spot = pb_look_spot(caller);
        // looking at the sky or too far away: 4 blocks in front, as before
        if(spot == null, spot = [pos:0 - sin(yaw) * 4, pos:1, pos:2 + cos(yaw) * 4]);
        put(st, 'tp', true);
        put(st, 'dim', query(caller, 'dimension'));
        put(st, 'sx', spot:0);
        put(st, 'sy', spot:1);
        put(st, 'sz', spot:2);
        put(st, 'syaw', yaw + 180)
    );
    put(global_bots, name, st);
    print('Spawning ' + name + ' (idle). Give it a kit, then use /apexbot start ' + name + ' <targets>');
    schedule(4, 'do_spawn', name)
);

// --- GAMERULE HANDLERS ---

gamerule_text(val) -> if(val == null, '§eauto (on for extreme, sword mode only)', val, '§atrue', '§cfalse');

gamerule_list() -> (
    print('§eApexBot Gamerules (global):');
    for(keys(global_gamerules),
        val = global_gamerules:_;
        print('  §b' + _ + '§r: ' + gamerule_text(val))
    );
    if(length(keys(global_bot_gamerules)) > 0,
        print('§ePer-bot overrides:');
        for(keys(global_bot_gamerules),
            bot = _;
            rules = global_bot_gamerules:bot;
            if(length(keys(rules)) > 0,
                print('  §7' + bot + ':');
                for(keys(rules),
                    print('    §b' + _ + '§r: ' + gamerule_text(rules:_))
                )
            )
        )
    );
);

gamerule_get(rule) -> (
    if(!has(global_gamerules, rule),
        print('§cUnknown gamerule: ' + rule);
        gamerule_list();
        return()
    );
    print('§b' + rule + '§r = ' + gamerule_text(global_gamerules:rule))
);

gamerule_set(rule, value, scope) -> (
    everyone = scope == 'global';
    if(!everyone,
        bot = first(keys(global_bots), lower(_) == lower(scope));
        if(bot == null, print('§cNo bot named ' + scope); return());
        scope = bot
    );
    if(rule != 'all' && !has(global_gamerules, rule),
        print('§cUnknown gamerule: ' + rule);
        gamerule_list();
        return()
    );
    suffix = if(everyone, '', ' §7for §b' + scope);

    // back to the defaults: for a bot, that means whatever the global gamerules say
    if(rule == 'all' && value == 'auto',
        if(everyone,
            for(keys(global_gamerule_defaults), put(global_gamerules, _, global_gamerule_defaults:_)),
            st = global_bots:scope;
            delete(st, 'gamerules')
        );
        save_bots();
        print('§aReset §bALL§a gamerules to their defaults' + suffix);
        return()
    );

    values = {'true' -> true, '1' -> true, 'on' -> true, 'yes' -> true, 'false' -> false, '0' -> false, 'off' -> false, 'no' -> false};
    if(rule == 'combo', put(values, 'auto', null));
    if(!has(values, value),
        print('§cValue must be true or false' + if(rule == 'all' || rule == 'combo', ' or auto', '') + '. Got: ' + value);
        return()
    );
    val = values:value;

    if(everyone,
        rules = global_gamerules,
        st = global_bots:scope;
        if(!has(st, 'gamerules'), put(st, 'gamerules', {}));
        rules = st:'gamerules'
    );
    for(if(rule == 'all', keys(global_gamerules), [rule]), put(rules, _, val));
    save_bots();
    print('§aSet §b' + if(rule == 'all', 'ALL§a gamerules to ', rule + '§a = ') + gamerule_text(val) + suffix)
);

do_spawn(name) -> (
    cmd(name, 'spawn');
    schedule(8, 'finish_spawn', name, 0)
);

finish_spawn(name, tries) -> (
    st = global_bots:name;
    if(st == null, return());
    b = player(name); // Resolves to actual entity (case-insensitive)
    if(b == null,
        if(tries < 20, schedule(5, 'finish_spawn', name, tries + 1));
        return()
    );

    // --- NORMALIZE MAP KEY TO REAL NAME ---
    // 'query(b, 'name')' returns the true server-side name (e.g. "Theo")
    real_name = query(b, 'name');
    if(real_name != name,
        // Move state from typed-key ("THeo") to real-key ("Theo")
        put(global_bots, real_name, st);
        delete(global_bots, name);
        name = real_name; // Update local var for the TP command below
    );
    // --------------------------------------
    save_bots();

    if(st:'tp',
        run('execute in ' + st:'dim' + ' run tp ' + name + ' ' + r2(st:'sx') + ' ' + r2(st:'sy')
            + ' ' + r2(st:'sz') + ' ' + r2(st:'syaw') + ' 0')
    );
    run('gamemode survival ' + name);
    run('clear ' + name);
    run('effect clear ' + name);
    put(st, 'spawned', true)
);

target_ids(targets) -> (
    lst = targets;
    if(type(lst) != 'list', lst = [lst]);
    filter(map(lst, uid_of(_)), _ != null)
);

begin_fight(name, ids) -> (
    st = global_bots:name;
    put(st, 'targets', ids);
    put(st, 'fighting', true);
    put(st, 'ctl', '');
    put(st, 'ax', null);
    put(st, 'pp', null);
    put(st, 'last_atk', global_t);
    nav_reset(st);
);

halt_bot(name) -> (
    st = global_bots:name;
    if(st:'cl' != null, pb_climb_end(name, st, global_t));
    if(st:'mstage' > 0 && player(name) != null, mend_finish(name, st, player(name), global_t, 0));
    tr_abort(name, st);
    put(st, 'tm_buff', 0);
    tm_cancel(name, st);
    put(st, 'fighting', false);
    put(st, 'wb', 0);
    put(st, 'targets', []);
    put(st, 'eating', false);
    put(st, 'pstage', 0);
    put(st, 'pfly', -1);
    put(st, 'weapon', 'none');
    put(st, 'guard', false);
    nav_reset(st);
    cmd(name, 'stop')
);

start_bot(bot, targets) -> (
    if(!has(global_bots, bot), adopt_bot(bot));
    if(!has(global_bots, bot), print('ApexBot: no bot named ' + bot); return());
    ids = target_ids(targets);
    if(length(ids) == 0, print('ApexBot: no valid targets found'); return());
    begin_fight(bot, ids);
    print('ApexBot: ' + bot + ' fighting ' + length(ids) + ' target(s)')
);

stop_fight() -> (
    for(keys(global_bots), halt_bot(_));
    print('ApexBot: all bots stopped')
);

stop_bot(bot) -> (
    if(!has(global_bots, bot), print('ApexBot: no bot named ' + bot); return());
    halt_bot(bot);
    print('ApexBot: ' + bot + ' stopped')
);

kill_all() -> (
    for(keys(global_bots), tr_abort(_, global_bots:_); cmd(_, 'kill'));
    global_bots = {};
    global_saved_difficulty = {};
    global_saved_combat_mode = {};
    global_bot_gamerules = {};
    save_bots();
    print('All PvP bots removed.')
);

// ---------- events ----------
__on_tick() -> (
    global_t += 1;
    for(keys(global_bots),
        bn = _;
        d = bot_difficulty(global_bots:bn);
        m = bot_combat_mode(global_bots:bn);
        apply_difficulty(d, m);
        tick_bot(bn);
        ledge_guard(bn)
    )
);

__on_player_dies(p) -> (
    name = query(p, 'name');
    delete(global_bots, name);

    // A bot drops nothing. Real players keep the normal rules
    if(is_fake(p),
        run('effect clear ' + name);
        run('clear ' + name)
    );

    // Whoever just died is no longer a target (the same UUID comes back on respawn,
    // so without this a bot with several targets would keep chasing them after respawn).
    dead = query(p, 'uuid');
    for(keys(global_bots),
        s = global_bots:_;
        put(s, 'targets', filter(s:'targets', _ != dead))
    )
);

// Revenge: a player who damages a bot, or anyone on a team, is hunted until they are killed.
pb_hunt(name, au) -> (
    st = global_bots:name;
    if(st == null || st:'spawned' != true || !gamerule_for(st, 'revenge'), return());
    if(st:'fighting' != true,
        begin_fight(name, [au]),
        // already fighting: add the attacker unless already targeted
        if(length(filter(st:'targets', _ == au)) == 0,
            put(st, 'targets', list_concat(st:'targets', [au]))
        )
    )
);

__on_player_takes_damage(p, amount, source, attacker) -> (
    if(attacker == null || type(attacker) != 'entity' || query(attacker, 'type') != 'player', return());
    au = query(attacker, 'uuid');
    if(au == query(p, 'uuid'), return());
    if(pb_allies(p, attacker), return('cancel'));   // friendly fire
    nm = query(p, 'name');
    st = global_bots:nm;
    if(st != null && !gamerule_for(st, 'revenge'), return());

    team = pb_team_of(p);
    hunters = if(team == null,
        [query(p, 'name')],
        filter(keys(global_bots), bot = player(_); bot != null && pb_team_of(bot) == team)
    );
    for(hunters, pb_hunt(_, au))
);

// ---------- mace mode ----------
// Hotbar: 1 sword, 2 mace, 3 axe, 4 golden apples, 5 wind charges, 6 pearls, 7 shield, 8 rockets. Elytra waits in the inventory.
// Cooldowns come from the mace difficulty profiles (smash_cd, wind_charge_cd, elytra_boost_cd).
// Globals moved to top of file (before pb_layout and difficulty profiles)

mace_give(name, dest, item, enchants) -> (
    run('item replace entity ' + name + ' weapon.mainhand with minecraft:' + item);
    for(enchants, run('enchant ' + name + ' minecraft:' + _:0 + ' ' + _:1));
    run('item replace entity ' + name + ' ' + dest + ' from entity ' + name + ' weapon.mainhand')
);

// Replaces the bot's whole inventory
give_mace_kit(name) -> (
    run('clear ' + name);
    cmd(name, 'hotbar 9');   // used as the enchanting slot
    keep = [['unbreaking', 3], ['mending', 1]];
    armor = list_concat([['protection', 4]], keep);
    strength = 'minecraft:splash_potion[potion_contents={potion:"minecraft:strong_strength"}]';
    fire_resistance = 'minecraft:splash_potion[potion_contents={potion:"minecraft:long_fire_resistance"}]';
    swiftness = 'minecraft:splash_potion[potion_contents={potion:"minecraft:long_swiftness"}]';
    mace_give(name, 'armor.head', 'netherite_helmet', armor);
    mace_give(name, 'armor.chest', 'netherite_chestplate', armor);
    mace_give(name, 'armor.legs', 'netherite_leggings', armor);
    mace_give(name, 'armor.feet', 'netherite_boots', list_concat([['feather_falling', 4]], armor));
    mace_give(name, 'hotbar.0', 'netherite_sword', list_concat([['sharpness', 5], ['fire_aspect', 2]], keep));
    mace_give(name, 'hotbar.' + (global_mace_slot - 1), 'mace',
        list_concat([['density', 5], ['wind_burst', global_mace_wind_burst], ['fire_aspect', 2]], keep));
    mace_give(name, 'hotbar.2', 'netherite_axe', list_concat([['sharpness', 5]], keep));
    mace_give(name, 'hotbar.' + (global_totem_slot - 1), 'shield', keep);
    mace_give(name, 'inventory.0', 'elytra', keep);
    run('item replace entity ' + name + ' hotbar.8 with minecraft:water_bucket');
    run('item replace entity ' + name + ' weapon.offhand with minecraft:totem_of_undying');
    run('item replace entity ' + name + ' hotbar.3 with minecraft:golden_apple 64');
    run('item replace entity ' + name + ' hotbar.' + (global_potion_slot - 1)  + ' with ' + strength);
    // totems don't stack, so one per slot
    for([9, 10], run('item replace entity ' + name + ' inventory.' + _ + ' with minecraft:totem_of_undying'));
    run('item replace entity ' + name + ' hotbar.' + (global_pearl_slot - 1) + ' with minecraft:ender_pearl 16');
    for([11, 12], run('item replace entity ' + name + ' inventory.' + _ + ' with minecraft:ender_pearl 16'));
    // XP bottles in inventory slot 13 (hotbar slot 2 is occupied by the mace)
    run('item replace entity ' + name + ' inventory.13 with minecraft:experience_bottle 64');
    // Water bucket in inventory for escape
    run('item replace entity ' + name + ' inventory.14 with minecraft:water_bucket');
    // Strong strength splash potions (Strength II) - inventory slots 15-20
    for(range(15, 21), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + strength));
    // Long swiftness splash potions - inventory slots 21-22
    for(range(21, 23), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + swiftness));
    // Long fire resistance splash potions - inventory slots 23-24
    for(range(23, 25), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + fire_resistance));
    wind = 'minecraft:wind_charge 64';
    rocket = 'minecraft:firework_rocket[fireworks={flight_duration:1}] 64';
    run('item replace entity ' + name + ' hotbar.' + (global_wind_slot - 1) + ' with ' + wind);
    run('item replace entity ' + name + ' hotbar.' + (global_rocket_slot - 1) + ' with ' + rocket);
    for(range(1, 5), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + wind));
    for(range(5, 9), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + rocket));
    cmd(name, 'hotbar 1');
    b = player(name);
    if(b != null && !mace_has(b, global_mace_slot - 1, 'mace$'),
        print('ApexBot: the mace kit could not be given to ' + name + ' (needs Minecraft 1.21+)')
    )
);

// ---------- sword mode kit ----------
// Hotbar: 1 diamond sword, 9 water bucket. Diamond armor with Protection IV sits in the armor slots.
give_sword_kit(name) -> (
    run('clear ' + name);
    cmd(name, 'hotbar 9');
    armor = [['protection', 4]];
    mace_give(name, 'armor.head', 'diamond_helmet', armor);
    mace_give(name, 'armor.chest', 'diamond_chestplate', armor);
    mace_give(name, 'armor.legs', 'diamond_leggings', armor);
    mace_give(name, 'armor.feet', 'diamond_boots', armor);
    mace_give(name, 'hotbar.' + (global_sword_slot - 1), 'diamond_sword', [['sharpness', 5]]);
    run('item replace entity ' + name + ' hotbar.' + (global_water_slot - 1) + ' with minecraft:water_bucket');
    cmd(name, 'hotbar 1');
    b = player(name);
    if(b != null && !mace_has(b, global_sword_slot - 1, 'diamond_sword$'),
        print('ApexBot: the sword kit could not be given to ' + name)
    )
);

// ---------- diamond_smp mode kit ----------
// Full PvP kit matching global_slots:
//   1 sword, 2 XP bottles, 3 axe, 4 apple, 5 strength potion, 6 pearls,
//   7 totem, 8 cobweb, 9 water; enchanted shield in the offhand.
//   Main inventory: 9 strength, 3 fire resistance and 3 swiftness potions,
//   3 stacks of pearls, another stack of cobwebs and 2 water buckets.
//   Diamond armor with Protection IV + Unbreaking III + Mending I.
give_diamond_smp_kit(name) -> (
    run('clear ' + name);
    cmd(name, 'hotbar 9');
    armor = list_concat([['protection', 4]], [['unbreaking', 3], ['mending', 1]]);
    keep  = [['unbreaking', 3], ['mending', 1]];
    strength = 'minecraft:splash_potion[potion_contents={potion:"minecraft:strong_strength"}]';
    fire_resistance = 'minecraft:splash_potion[potion_contents={potion:"minecraft:long_fire_resistance"}]';
    swiftness = 'minecraft:splash_potion[potion_contents={potion:"minecraft:long_swiftness"}]';
    mace_give(name, 'armor.head',    'diamond_helmet',    armor);
    mace_give(name, 'armor.chest',   'diamond_chestplate', armor);
    mace_give(name, 'armor.legs',    'diamond_leggings',   armor);
    mace_give(name, 'armor.feet',    'diamond_boots',      armor);
    mace_give(name, 'hotbar.' + (global_sword_slot - 1),  'diamond_sword',   list_concat([['sharpness', 5]], keep));
    mace_give(name, 'hotbar.' + (global_axe_slot - 1),    'diamond_axe',     keep);
    mace_give(name, 'weapon.offhand', 'shield', keep);
    run('item replace entity ' + name + ' hotbar.' + (global_xp_bottle_slot - 1) + ' with minecraft:experience_bottle 64');
    run('item replace entity ' + name + ' hotbar.' + (global_apple_slot - 1)  + ' with minecraft:golden_apple 64');
    run('item replace entity ' + name + ' hotbar.' + (global_potion_slot - 1)  + ' with ' + strength);
    run('item replace entity ' + name + ' hotbar.' + (global_pearl_slot - 1)   + ' with minecraft:ender_pearl 16');
    run('item replace entity ' + name + ' hotbar.' + (global_totem_slot - 1)   + ' with minecraft:totem_of_undying');
    run('item replace entity ' + name + ' hotbar.' + (global_cobweb_slot - 1)  + ' with minecraft:cobweb 64');
    run('item replace entity ' + name + ' hotbar.' + (global_water_slot - 1)   + ' with minecraft:water_bucket');
    for(range(0, 9), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + strength));
    for(range(9, 12), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + fire_resistance));
    for(range(12, 15), run('item replace entity ' + name + ' inventory.' + _ + ' with ' + swiftness));
    for(range(15, 18), run('item replace entity ' + name + ' inventory.' + _ + ' with minecraft:ender_pearl 16'));
    run('item replace entity ' + name + ' inventory.18 with minecraft:cobweb 64');
    for(range(19, 21), run('item replace entity ' + name + ' inventory.' + _ + ' with minecraft:water_bucket'));
    cmd(name, 'hotbar 1');
    b = player(name);
    if(b != null && !mace_has(b, global_sword_slot - 1, 'diamond_sword$'),
        print('ApexBot: the diamond_smp kit could not be given to ' + name)
    )
);

mace_has(b, slot, pat) -> (
    it = inventory_get(b, slot);
    it != null && ((it:0) ~ pat) != null
);

mace_find(b, pat) -> (
    for(range(0, 36), if(mace_has(b, _, pat), return(_)));
    null
);

// Move a spare totem into an empty offhand (after one pops)
mace_totem(name, st, b, T) -> (
    if(!gamerule_for(st, 'totem') || T < st:'totem_t' || inventory_get(b, 40) != null, return());
    put(st, 'totem_t', T + global_refill_interval);
    src = mace_find(b, 'totem_of_undying$');
    if(src != null,
        run('item replace entity ' + name + ' weapon.offhand from entity ' + name + ' ' + slot_name(src));
        item_clear(name, src)
    )
);

// Put the elytra or chestplate on
mace_wear(name, b, pat) -> (
    if(mace_has(b, 38, pat), return(true));
    slot = mace_find(b, pat);
    slot != null && mend_swap(name, b, 38, slot)
);

mace_restock(name, b) -> (
    for([[global_wind_slot - 1, 'wind_charge$'], [global_rocket_slot - 1, 'firework_rocket$']],
        [dst, pat] = _;
        if(!mace_has(b, dst, pat),
            src = mace_find(b, pat);
            if(src != null,
                // whatever is in the slot (e.g. a potion) trades places with the item
                mend_copy(name, slot_name(dst), 'player.cursor');
                item_copy(name, src, dst);
                mend_copy(name, 'player.cursor', slot_name(src));
                run('item replace entity ' + name + ' player.cursor with minecraft:air')
            )
        )
    )
);

mace_clear_above(x, y, z, height) -> (
    for(range(2, height), if(blocks_movement(x, y + _, z), return(false)));
    true
);

// st:'mc_phase': 0 on the ground, 1 taking off, 2 climbing, 3 diving, 4 falling onto the target
mace_set(st, phase, T) -> (
    put(st, 'mc_phase', phase);
    put(st, 'mc_t', T)
);

mace_end(name, st, b, T) -> (
    cmd(name, 'stop');
    mace_wear(name, b, '_chestplate$');
    mace_set(st, 0, T);
    put(st, 'ssl', 0);
    put(st, 'mc_next', T + global_smash_cd);
    put(st, 'mc_again', false);
    put(st, 'mc_rekite', false);
    put(st, 'weapon', 'none');
    put(st, 'ctl', '');
    put(st, 'blk', 0);
    put(st, 'chk_t', -1);
    put(st, 'ax', null)
);

mace_rocket(name, st, T) -> (
    cmd(name, 'hotbar ' + global_rocket_slot);
    cmd(name, 'use once');
    put(st, 'mc_rocket', T)
);

// Start an aerial attack if one is ready. Returns true if it did.
mace_start(name, st, b, t, T) -> (
    if(!query(b, 'on_ground'), return(false));
    if(mace_has(b, 38, 'elytra$'), mace_wear(name, b, '_chestplate$'));   // e.g. after a reload mid-flight
    mace_restock(name, b);
    if(T < st:'mc_next' || st:'rec' || !mace_has(b, global_mace_slot - 1, 'mace$'), return(false));

    [bx, by, bz] = query(b, 'pos');
    [tx, ty, tz] = query(t, 'pos');
    hd = sqrt((tx - bx) ^ 2 + (tz - bz) ^ 2);
    // never drop onto a target standing over a cliff or hazard
    if(nav_deadly(tx, floor(ty + 0.5), tz), return(false));

    wind = T >= st:'mc_wind_ok' && hd <= 7 && ty - by < 3
        && mace_has(b, global_wind_slot - 1, 'wind_charge$') && mace_clear_above(bx, by, bz, 10);
    fly = T >= st:'mc_fly_ok' && hd < 60 && mace_has(b, global_rocket_slot - 1, 'firework_rocket$')
        && mace_clear_above(bx, by, bz, global_mace_climb + 3);
    if(wind && hd <= global_mace_kite_dist, fly = false);

    if(fly && mace_wear(name, b, 'elytra$'),
        cmd(name, 'stop');
        cmd(name, 'jump once');
        put(st, 'mc_fly_ok', T + global_elytra_boost_cd);
        mace_set(st, 1, T),
        wind,
        cmd(name, 'stop');
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(by + 1.62) + ' ' + r2(tz));   // face the target first
        cmd(name, 'look down');
        cmd(name, 'hotbar ' + global_wind_slot);
        cmd(name, 'move forward');
        cmd(name, 'sprint');
        cmd(name, 'jump once');
        cmd(name, 'use once');
        put(st, 'mc_wind_ok', T + global_wind_charge_cd);
        mace_set(st, 4, T),
        return(false)
    );
    put(st, 'mc_peak', by);
    put(st, 'mc_mlg', false);
    put(st, 'eating', false);
    true
);

// Mace hit while falling. Wind Burst throws the bot back up, so it stays in phase 4 for another smash
mace_smash(name, st, by, T) -> (
    cmd(name, 'hotbar ' + global_mace_slot);
    cmd(name, 'attack once');
    put(st, 'mc_hit', T);
    put(st, 'mc_peak', by);
    put(st, 'mc_t', T);
    put(st, 'mc_mlg', false);
    // the wind burst throws the bot up: remember to fly back down (extreme)
    put(st, 'mc_again', global_mace_rekite);
    put(st, 'mc_rekite', false)
);

// Drives an aerial attack that is under way
mace_air(name, st, b, T) -> (
    phase = st:'mc_phase';
    [bx, by, bz] = query(b, 'pos');
    grounded = query(b, 'on_ground') || liquid(bx, by + 0.1, bz);
    gliding = query(b, 'pose') == 'fall_flying';
    vy = (query(b, 'motion')):1;
    t = mend_threat(st, b);
    age = T - st:'mc_t';
    put(st, 'mc_peak', max(st:'mc_peak', by));

    if(phase == 1,
        if(gliding,
            cmd(name, 'look at ' + r2(bx) + ' ' + r2(by + 30) + ' ' + r2(bz + 0.5));
            mace_rocket(name, st, T);
            mace_set(st, 2, T),
            age > 20 || (age > 8 && grounded),
            mace_end(name, st, b, T),
            !grounded && age >= 3 && age % 2 == 1,
            cmd(name, 'jump once')   // a second jump in mid-air opens the elytra
        );
        return(true)
    );

    if(phase == 2,
        if(!gliding && age > 2, mace_set(st, 4, T); return(true));
        if(t == null || age > 60 || blocks_movement(bx, by + 3, bz), mace_set(st, 3, T); return(true));
        [tx, ty, tz] = query(t, 'pos');
        if(by - ty >= global_mace_climb, mace_set(st, 3, T); return(true));
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(by + 30) + ' ' + r2(tz));
        if(T - st:'mc_rocket' >= 20, mace_rocket(name, st, T));
        return(true)
    );

    if(phase == 3,
        if(grounded, mace_end(name, st, b, T); return(true));
        if(!gliding,
            if(st:'mc_rekite', put(st, 'mc_peak', by));
            mace_set(st, 4, T);
            return(true)
        );
        if(t == null,
            // fight is over: keep the elytra on and glide down gently
            cmd(name, 'look 25 ' + r2(query(b, 'yaw')));   // carpet takes pitch first
            return(true)
        );
        [tx, ty, tz] = query(t, 'pos');
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty + 1) + ' ' + r2(tz));
        d = sqrt((tx - bx) ^ 2 + (ty - by) ^ 2 + (tz - bz) ^ 2);
        rekite = st:'mc_rekite';
        swap_now = if(rekite, d <= global_mace_rekite_swap || by - ty < 2.5, d <= global_mace_swap_dist || by - ty < 5);
        // flying back down after a launch: rockets pull the bot towards the target faster
        // (not on the tick it swaps back to the chestplate, which would change the held item)
        if(rekite && !swap_now && T - st:'mc_rocket' >= global_mace_rekite_rocket_cd
                && mace_has(b, global_rocket_slot - 1, 'firework_rocket$'),
            cmd(name, 'hotbar ' + global_rocket_slot);
            mace_rocket(name, st, T)
        );
        if(swap_now,
            mace_wear(name, b, '_chestplate$');
            cmd(name, 'hotbar ' + global_mace_slot);
            // the next smash needs a fresh fall from here
            if(rekite, put(st, 'mc_peak', by));
            mace_set(st, 4, T)
        );
        return(true)
    );

    // phase 5: just launched by a wind burst, opening the elytra to fly back at the target
    if(phase == 5,
        if(grounded, mace_end(name, st, b, T); return(true));
        if(gliding, mace_set(st, 3, T); return(true));
        if(t == null || age > 14,
            // it won't open: fall back onto the target as usual
            mace_wear(name, b, '_chestplate$');
            cmd(name, 'hotbar ' + global_mace_slot);
            put(st, 'mc_rekite', false);
            mace_set(st, 4, T);
            return(true)
        );
        [tx, ty, tz] = query(t, 'pos');
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty + 1) + ' ' + r2(tz));
        if(age >= 2 && age % 2 == 0, cmd(name, 'jump once'));
        return(true)
    );

    // phase 4: falling
    if((grounded && age > 4) || age > 120, mace_end(name, st, b, T); return(true));
    fall = st:'mc_peak' - by;
    if(t != null,
        [tx, ty, tz] = query(t, 'pos');
        // launched by a wind burst and now dropping, with the target out of reach below: fly back down
        if(st:'mc_again' && !gliding && vy < -0.1 && T - st:'mc_hit' >= 6 && by - ty >= 5
                && (tx - bx) ^ 2 + (tz - bz) ^ 2 > 2.5 ^ 2 && mace_find(b, 'elytra$') != null,
            put(st, 'mc_again', false);
            put(st, 'mc_rekite', true);
            if(mace_wear(name, b, 'elytra$'),
                cmd(name, 'jump once');
                mace_set(st, 5, T);
                return(true)
            )
        );
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty + 0.9) + ' ' + r2(tz));
        if((tx - bx) ^ 2 + (tz - bz) ^ 2 > 1,
            cmd(name, 'move forward'); cmd(name, 'sprint'),
            cmd(name, 'move')   // stop steering, keep other actions
        );
        // distance from the bot's eyes to the nearest point of the target's hitbox
        ex = bx - max(tx - 0.3, min(tx + 0.3, bx));
        ey = by + 1.62 - max(ty, min(ty + 1.8, by + 1.62));
        ez = bz - max(tz - 0.3, min(tz + 0.3, bz));
        // Stun slam, 2nd hit: the axe has disabled the shield, now smash with the mace
        if(st:'ssl' == 1,
            if(T >= st:'ssl_t',
                put(st, 'ssl', 0);
                put(st, 'ssl_t', T + global_stun_slam_lockout);
                mace_smash(name, st, by, T)
            );
            return(true)
        );
        cmd(name, 'hotbar ' + global_mace_slot);
        // Carpet bots hit from about 4.5 blocks (more than a player), so the axe and mace swings can start earlier
        reach = min(global_reach + global_mace_reach_bonus, 4.4);
        if(!gliding && vy < 0 && fall > 1.5 && T - st:'mc_hit' >= 8 && ex ^ 2 + ey ^ 2 + ez ^ 2 <= reach ^ 2,
            if(T >= st:'ssl_t' && holds_shield(t) && mace_has(b, global_axe_slot - 1, '_axe$')
                    && rand(1) < global_stun_slam_chance,
                // Stun slam, 1st hit: axe while still falling
                cmd(name, 'hotbar ' + global_axe_slot);
                cmd(name, 'attack once');
                put(st, 'ssl', 1);
                put(st, 'ssl_t', T + max(1, global_stun_slam_delay)),
                mace_smash(name, st, by, T)
            );
            return(true)
        )
    );
    // missed: throw a wind charge at the ground to break the fall
    if(!st:'mc_mlg' && !gliding && vy < -0.6 && fall > 5 && T - st:'mc_hit' > 5
            && mace_has(b, global_wind_slot - 1, 'wind_charge$'),
        near = false;
        for(range(1, max(4, ceil(-vy * 2.5)) + 1), if(blocks_movement(bx, by - _, bz), near = true; break()));
        if(near,
            cmd(name, 'look down');
            cmd(name, 'hotbar ' + global_wind_slot);
            cmd(name, 'use once');
            put(st, 'mc_mlg', true)
        )
    );
    true
);

// ---------- bracing against dives and rushes ----------
// Velocity comes from position changes, because 'motion' is unreliable for real players
incoming(st, b, u, T) -> (
    e = entity_id(u);
    pos = query(e, 'pos');
    last = get(st:'seen', u);
    put(get(st, 'seen'), u, [pos, T]);
    if(last == null || T - last:1 < 1 || T - last:1 > 3, return(false));
    [vx, vy, vz] = (pos - last:0) / (T - last:1);
    speed = sqrt(vx * vx + vy * vy + vz * vz);
    if(speed > 5, return(false));   // teleport, e.g. a pearl landing
    [rx, ry, rz] = query(b, 'pos') - pos;
    d = max(sqrt(rx * rx + ry * ry + rz * rz), 0.001);
    // falling onto the bot from above
    if(vy <= -0.4 && -ry > 1.5 && sqrt(rx * rx + rz * rz) <= global_brace_miss && ry / vy <= global_brace_lead,
        return(true)
    );
    // flying or lunging straight at it
    closing = (vx * rx + vy * ry + vz * rz) / d;
    if(closing < global_brace_speed || d / closing > global_brace_lead, return(false));
    along = d * closing / speed;
    sqrt(max(0, d * d - along * along)) <= global_brace_miss
);

// Returns true while the bot is holding its shield against an incoming attacker
brace(name, st, b, T) -> (
    if(!gamerule_for(st, 'shielding') || !st:'fighting', return(false));
    if(st:'eating', return(false));
    in_hotbar = mace_has(b, global_totem_slot - 1, 'shield$') && !mace_has(b, 40, 'shield$');
    if(!in_hotbar && !holds_shield(b), return(false));
    for(filter(st:'targets', is_valid(b, _)),
        if(incoming(st, b, _, T),
            put(st, 'threat', _);
            put(st, 'brace', T + global_brace_hold)
        )
    );
    if(T >= st:'brace' || !is_valid(b, st:'threat'), return(false));
    // a shield only covers the front, so keep facing the attacker
    [x, y, z] = query(entity_id(st:'threat'), 'pos');
    cmd(name, 'look at ' + r2(x) + ' ' + r2(y + 1.2) + ' ' + r2(z));
    if(st:'ctl' != 'brace',
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + if(in_hotbar, global_totem_slot, global_sword_slot));
        cmd(name, 'use continuous');
        put(st, 'ctl', 'brace');
        put(st, 'ctl_t', 0);
        put(st, 'eating', false);
        put(st, 'weapon', 'none');   // re-selects the sword afterwards
        put(st, 'sh_up', false);
        put(st, 'blk', 0);
        put(st, 'ax', null);
        put(st, 'chk_t', -1)
    );
    true
);

// ---------- cpvp mode (crystal PvP) ----------
// Hotbar: 1 sword, 2 anchors, 3 axe, 4 golden apples, 5 glowstone, 6 pearls, 7 shield (totem when in danger),
// 8 obsidian, 9 end crystals. Offhand totem. The crossbow is swapped into slot 3 only while shooting.
// Globals moved to top of file (before pb_layout and difficulty profiles)

cp_put(name, slot, item) -> run('item replace entity ' + name + ' ' + slot + ' with minecraft:' + item);

give_cpvp_kit(name) -> (
    run('clear ' + name);
    cmd(name, 'hotbar 9');   // used as the enchanting slot, so it is filled last
    keep = [['unbreaking', 3], ['mending', 1]];
    mace_give(name, 'armor.head', 'netherite_helmet', list_concat([['protection', 4], ['respiration', 3], ['aqua_affinity', 1]], keep));
    mace_give(name, 'armor.chest', 'netherite_chestplate', list_concat([['protection', 4]], keep));
    mace_give(name, 'armor.legs', 'netherite_leggings', list_concat([['blast_protection', 4], ['swift_sneak', 3]], keep));
    mace_give(name, 'armor.feet', 'netherite_boots',
        list_concat([['blast_protection', 4], ['feather_falling', 4], ['depth_strider', 3], ['soul_speed', 3]], keep));
    mace_give(name, 'hotbar.0', 'netherite_sword', list_concat([['sharpness', 5], ['fire_aspect', 2], ['sweeping_edge', 3], ['knockback', 2]], keep));
    mace_give(name, 'hotbar.2', 'netherite_axe', list_concat([['sharpness', 5], ['efficiency', 5]], keep));
    mace_give(name, 'hotbar.6', 'shield', keep);
    mace_give(name, 'inventory.4', 'crossbow', list_concat([['quick_charge', 3], ['piercing', 4]], keep));

    cp_put(name, 'weapon.offhand', 'totem_of_undying');
    cp_put(name, 'hotbar.1', 'respawn_anchor 64');
    cp_put(name, 'hotbar.3', 'golden_apple 64');
    cp_put(name, 'hotbar.4', 'glowstone 64');
    cp_put(name, 'hotbar.5', 'ender_pearl 16');
    cp_put(name, 'hotbar.7', 'obsidian 64');
    cp_put(name, 'inventory.0', 'respawn_anchor 64');
    cp_put(name, 'inventory.1', 'glowstone 64');
    cp_put(name, 'inventory.2', 'obsidian 64');
    cp_put(name, 'inventory.3', 'end_crystal 64');
    cp_put(name, 'inventory.5', 'tipped_arrow[potion_contents={potion:"minecraft:long_slow_falling"}] 64');
    for(range(6, 27), cp_put(name, 'inventory.' + _, 'totem_of_undying'));
    cp_put(name, 'hotbar.8', 'end_crystal 64');
    cp_put(name, 'inventory.4', 'water_bucket');
    cmd(name, 'hotbar 1');
    b = player(name);
    if(b != null && !mace_has(b, global_cp_crystal - 1, 'end_crystal$'),
        print('ApexBot: the cpvp kit could not be given to ' + name + ' (needs Minecraft 1.21+)')
    )
);

// Trade a hotbar slot with another slot
hotbar_swap(name, b, dst, src) -> (
    if(inventory_get(b, dst) == null,
        item_copy(name, src, dst);
        item_clear(name, src),
        mend_copy(name, slot_name(dst), 'player.cursor');
        item_copy(name, src, dst);
        mend_copy(name, 'player.cursor', slot_name(src));
        run('item replace entity ' + name + ' player.cursor with minecraft:air')
    )
);

cp_has(b, slot, pat) -> mace_has(b, slot - 1, pat);

// Keep the hotbar stocked. danger = slot 7 should hold a totem instead of the shield
cp_restock(name, b, danger) -> (
    for([
        [global_cp_sword, '_sword$'], [global_cp_anchor, 'respawn_anchor$'], [global_cp_axe, '_axe$'],
        [global_cp_apple, 'golden_apple$'], [global_cp_glow, 'glowstone$'], [global_cp_pearl, 'ender_pearl$'],
        [global_cp_guard, if(danger, 'totem_of_undying$', 'shield$')],
        [global_cp_obby, 'obsidian$'], [global_cp_crystal, 'end_crystal$']
    ],
        [slot, pat] = _;
        if(!cp_has(b, slot, pat),
            src = mace_find(b, pat);
            if(src != null, hotbar_swap(name, b, slot - 1, src))
        )
    )
);

// Refill the offhand totem after a short reaction delay
cp_totem(name, st, b, T) -> (
    if(!gamerule_for(st, 'totem') || inventory_get(b, 40) != null, put(st, 'cp_empty', null); return());
    if(st:'cp_empty' == null, put(st, 'cp_empty', T));
    if(T - st:'cp_empty' < global_cp_totem_delay, return());
    src = null;
    for(range(9, 36), if(mace_has(b, _, 'totem_of_undying$'), src = _; break()));
    if(src == null, src = mace_find(b, 'totem_of_undying$'));
    if(src != null,
        run('item replace entity ' + name + ' weapon.offhand from entity ' + name + ' ' + slot_name(src));
        item_clear(name, src)
    )
);

cp_dist(a, c) -> sqrt((a:0 - c:0) ^ 2 + (a:1 - c:1) ^ 2 + (a:2 - c:2) ^ 2);

// Worth detonating at e: hurts the target and is not too close to the bot
cp_safe(b, tfeet, e) -> (
    theirs = cp_dist(tfeet, e);
    if(theirs > 4.5, return(false));
    mine = cp_dist(query(b, 'pos'), e);
    mine >= global_cp_min_self && mine >= theirs - 0.5
        && (inventory_get(b, 40) != null || query(b, 'health') >= 14)
        && !pb_ally_near(b, e, 5)
);

cp_score(b, tfeet, e) -> cp_dist(tfeet, e) - 0.4 * cp_dist(query(b, 'pos'), e);

cp_empty_box(centre, half) -> length(entity_area('*', centre, half)) == 0;

// Aim at a point and confirm the bot is really looking at that block
cp_aim_block(name, b, cell, point) -> (
    eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];
    if(cp_dist(eye, point) > 4.5, return(false));
    cmd(name, 'look at ' + r2(point:0) + ' ' + r2(point:1) + ' ' + r2(point:2));
    hit = query(b, 'trace', 4.5, 'blocks');
    hit != null && pos(hit) == cell
);

cp_use(name, slot) -> (
    cmd(name, 'hotbar ' + slot);
    cmd(name, 'use once')
);

global_air = {'air', 'cave_air', 'void_air'};

// Where an explosion would hurt the target and not the bot: [charged anchors, empty anchors, bases for crystals, free spots],
// each a list of [score, block]
cp_combo_scan(b, tfeet, anchors_ok) -> (
    charged = []; empty = []; bases = []; spots = [];
    // the same for every block, see cp_safe
    if(inventory_get(b, 40) == null && query(b, 'health') < 14, return([charged, empty, bases, spots]));
    [fx, fy, fz] = map(tfeet, floor(_));
    for(range(-3, 4), x = fx + _;
        for(range(-3, 4), z = fz + _;
            // every block of the column once, from 3 below to 3 above the target's feet
            ids = map(range(-3, 4), str(block(x, fy + _, z)));
            for(range(1, 6),
                id = ids:_;
                y = fy + _ - 3;
                if(id == 'respawn_anchor',
                    e = [x + 0.5, y + 0.5, z + 0.5];
                    if(anchors_ok && cp_safe(b, tfeet, e),
                        entry = [cp_score(b, tfeet, e), [x, y, z]];
                        if(number(block_state(block(x, y, z), 'charges')) > 0, charged += entry, empty += entry)
                    ),
                    has(global_air, ids:(_ + 1)),
                    e = [x + 0.5, y + 1, z + 0.5];
                    if(id == 'obsidian' || id == 'bedrock',
                        if(cp_safe(b, tfeet, e), bases += [cp_score(b, tfeet, e), [x, y, z]]),
                        has(global_air, id) && !has(global_air, ids:(_ - 1)) && blocks_movement(x, y - 1, z),
                        if(cp_safe(b, tfeet, e), spots += [cp_score(b, tfeet, e), [x, y, z]])
                    )
                )
            )
        )
    );
    [charged, empty, bases, spots]
);

// Does the next crystal / anchor action. Returns true if it did something.
cp_combo(name, st, b, t, T) -> (
    tfeet = query(t, 'pos');
    eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];

    // 1. hit a crystal that is already there
    for(sort_key(entity_area('end_crystal', tfeet, [5, 4, 5]), cp_score(b, tfeet, query(_, 'pos'))),
        c = query(_, 'pos');
        near = [min(max(eye:0, c:0 - 1), c:0 + 1), min(max(eye:1, c:1), c:1 + 2), min(max(eye:2, c:2 - 1), c:2 + 1)];
        if(cp_dist(eye, near) <= 3 && cp_safe(b, tfeet, c),
            cmd(name, 'look at ' + r2(c:0) + ' ' + r2(c:1 + 0.8) + ' ' + r2(c:2));
            cmd(name, 'attack once');
            return(true)
        )
    );

    // Look around the target. Anchors explode everywhere except the Nether
    anchors_ok = (str(query(b, 'dimension')) ~ 'nether') == null && !st:'guard';
    [charged, empty, bases, spots] = cp_combo_scan(b, tfeet, anchors_ok);

    // 2. detonate a charged anchor (with the sword), 3. charge an empty one
    for(sort_key(charged, _:0),
        [x, y, z] = _:1;
        if(cp_aim_block(name, b, [x, y, z], [x + 0.5, y + 0.6, z + 0.5]),
            cp_use(name, global_cp_sword);
            return(true)
        )
    );
    if(cp_has(b, global_cp_glow, 'glowstone$'),
        for(sort_key(empty, _:0),
            [x, y, z] = _:1;
            if(cp_aim_block(name, b, [x, y, z], [x + 0.5, y + 0.6, z + 0.5]),
                cp_use(name, global_cp_glow);
                return(true)
            )
        )
    );

    // 4. start a new anchor now and then
    if(anchors_ok && T >= st:'cp_anchor_t' && cp_has(b, global_cp_anchor, 'respawn_anchor$') && cp_has(b, global_cp_glow, 'glowstone$'),
        for(sort_key(spots, _:0),
            [x, y, z] = _:1;
            if(cp_empty_box([x + 0.5, y + 0.5, z + 0.5], [0.49, 0.49, 0.49])
                    && cp_aim_block(name, b, [x, y - 1, z], [x + 0.5, y - 0.02, z + 0.5]),
                cp_use(name, global_cp_anchor);
                put(st, 'cp_anchor_t', T + global_cp_anchor_cd);
                return(true)
            )
        )
    );

    if(!cp_has(b, global_cp_crystal, 'end_crystal$'), return(false));

    // 5. put a crystal on a base
    usable = false;
    for(sort_key(bases, _:0),
        [x, y, z] = _:1;
        if(cp_empty_box([x + 0.5, y + 2, z + 0.5], [0.49, 0.99, 0.49]),
            usable = true;
            if(cp_aim_block(name, b, [x, y, z], [x + 0.5, y + 0.95, z + 0.5]),
                cp_use(name, global_cp_crystal);
                return(true)
            )
        )
    );

    // 6. no base to work with: place obsidian
    if(!usable && cp_has(b, global_cp_obby, 'obsidian$'),
        for(sort_key(spots, _:0),
            [x, y, z] = _:1;
            if(cp_empty_box([x + 0.5, y + 0.5, z + 0.5], [0.49, 0.49, 0.49])
                    && cp_aim_block(name, b, [x, y - 1, z], [x + 0.5, y - 0.02, z + 0.5]),
                cp_use(name, global_cp_obby);
                return(true)
            )
        )
    );
    false
);

// f: 1 forward, -1 back. s: 1 left, -1 right. Does not use 'stop', which would cancel item use
cp_move(name, st, f, s) -> (
    ctl = 'cp' + f + ',' + s;
    if(ctl == st:'ctl' && global_t < st:'ctl_t', return());
    if(st:'ctl' == 'brace', cmd(name, 'stop'));
    cmd(name, 'move');
    if(f == 1, cmd(name, 'move forward'); cmd(name, 'sprint'), f == -1, cmd(name, 'move backward'));
    if(s == 1, cmd(name, 'move left'), s == -1, cmd(name, 'move right'));
    put(st, 'ctl', ctl);
    put(st, 'ctl_t', global_t + 20)
);

// Stop eating or loading the crossbow
cp_cancel(name, st) -> (
    if(st:'eating' || st:'cp_bow' > 0, cmd(name, 'stop'); put(st, 'ctl', ''));
    put(st, 'eating', false);
    put(st, 'cp_bow', 0)
);

cp_pearl(name, st, point, T) -> (
    cp_cancel(name, st);
    cmd(name, 'look at ' + r2(point:0) + ' ' + r2(point:1) + ' ' + r2(point:2));
    cp_use(name, global_cp_pearl);
    put(st, 'pearl_ok', T + global_pearl_cd)
);

cpvp_tick(name, st, b, T) -> (
    hp = query(b, 'health');
    cp_totem(name, st, b, T);
    danger = gamerule_for(st, 'totem') && (hp <= global_totem_hp || inventory_get(b, 40) == null);
    if(!st:'eating' && st:'cp_bow' == 0, cp_restock(name, b, danger));

    // Junk cleanup
    if(throw_junk(name, st, b, T), return());

    if(!st:'fighting',
        cp_cancel(name, st);
        return()
    );
    cands = filter(st:'targets', is_valid(b, _));
    if(length(cands) == 0, halt_bot(name); return());
    t = entity_id((sort_key(cands, dist2(b, _))):0);
    bpos = query(b, 'pos');
    tpos = query(t, 'pos');
    if(bpos == null || tpos == null, return());

    if(brace(name, st, b, T), put(st, 'eating', false); put(st, 'cp_bow', 0); return());
    if(st:'ctl' == 'brace', cmd(name, 'stop'); put(st, 'ctl', ''));   // lower the shield

    [bx, by, bz] = bpos;
    [tx, ty, tz] = tpos;
    ty = ty + 0.9;
    dx = tx - bx; dz = tz - bz;
    hd = max(sqrt(dx * dx + dz * dz), 0.001);
    de = sqrt(hd * hd + (ty - by - 1.62) ^ 2);
    nx = dx / hd; nz = dz / hd;
    safety = gamerule_for(st, 'pathfinding');

    // escape pearl when low
    if(gamerule_for(st, 'pearling') && hp < global_retreat_hp && de < 8 && T >= st:'pearl_ok' && T >= st:'retreat_ok'
            && cp_has(b, global_cp_pearl, 'ender_pearl$'),
        cp_pearl(name, st, [bx - nx * 30, by + 8, bz - nz * 30], T);
        put(st, 'retreat_ok', T + global_retreat_cd);
        return()
    );

    // golden apples, backing off while eating
    if(st:'eating',
        if(T >= st:'eat_end',
            cp_cancel(name, st);
            put(st, 'eat_ok', T + global_eat_cd),
            cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty) + ' ' + r2(tz));
            cp_move(name, st, if(!safety || nav_safe(bpos, -nx, -nz, 1.5), -1, 0), 0)
        );
        return()
    );
    want_apple = gamerule_for(st, 'eating') && hp < global_eat_hp && T >= st:'eat_ok' && cp_has(b, global_cp_apple, 'golden_apple$');
    // roll once, then wait 3 seconds before reconsidering (rolling every tick would nearly always succeed)
    if(want_apple && rand(1) >= global_eat_chance,
        put(st, 'eat_ok', T + 60);
        want_apple = false
    );
    if(want_apple,
        cp_cancel(name, st);
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_cp_apple);
        cmd(name, 'use continuous');
        put(st, 'eating', true);
        put(st, 'eat_end', T + global_eat_time);
        put(st, 'ctl', '');
        return()
    );

    // chase pearl
    if(gamerule_for(st, 'pearling') && de >= global_pearl_min_dist && hp >= global_pearl_min_hp && T >= st:'pearl_ok'
            && cp_has(b, global_cp_pearl, 'ender_pearl$'),
        pd = min(de, 45);
        cp_pearl(name, st, [tx, ty + global_pearl_arc * pd * pd, tz], T);
        return()
    );

    // slow falling crossbow shot at a target that is out of melee range
    bow = st:'cp_bow';
    if(bow > 0,
        if(de < 5, cp_cancel(name, st); return());
        cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty + 0.0025 * de * de) + ' ' + r2(tz));
        if(bow == 1 && T >= st:'cp_bow_t',
            cmd(name, 'stop');   // releasing leaves the crossbow loaded
            put(st, 'ctl', '');
            put(st, 'cp_bow', 2),
            bow == 2,
            cmd(name, 'use once');
            put(st, 'cp_bow', 0);
            put(st, 'cp_shot_t', T + global_cp_bow_cd)
        );
        return()
    );
    if(de >= 7 && de <= 35 && T >= st:'cp_shot_t' && query(t, 'effect', 'slow_falling') == null
            && mace_find(b, 'tipped_arrow$') != null && nav_sight(bpos, tpos),
        src = mace_find(b, 'crossbow$');
        if(src != null,
            if(src != global_cp_axe - 1, hotbar_swap(name, b, global_cp_axe - 1, src));
            cmd(name, 'stop');
            cmd(name, 'hotbar ' + global_cp_axe);
            cmd(name, 'use continuous');
            put(st, 'cp_bow', 1);
            put(st, 'cp_bow_t', T + 16);
            put(st, 'ctl', '');
            return()
        )
    );

    // movement
    route = if(safety, nav_update(name, st, b, t, T), null);
    if(type(route) == 'list',
        cmd(name, 'look at ' + r2(route:0) + ' ' + r2(by + 1.62) + ' ' + r2(route:2));
        cp_move(name, st, 1, 0);
        if((query(b, 'on_ground') && route:1 > by + 0.6) || liquid(bpos), cmd(name, 'jump once'));
        return()
    );
    f = if(route == 'hold', 0, de > 3.5, 1, de < 2.5, -1, 0);
    s = 0;
    if(gamerule_for(st, 'strafing') && route != 'hold' && de <= 5,
        if(T >= st:'strafe_t',
            if(rand(1) < 0.6, put(st, 'strafe', -st:'strafe'));
            put(st, 'strafe_t', T + 8 + floor(rand(20)))
        );
        s = st:'strafe'
    );
    if(safety,
        if(f != 0 && !nav_safe(bpos, nx * f, nz * f, 1.2), f = 0);
        if(s != 0 && !nav_safe(bpos, nz * s, -nx * s, 1.2), s = 0)
    );
    cp_move(name, st, f, s);
    if(f == 1 && query(b, 'on_ground') && blocks_movement(bx + nx * 0.9, by + 0.3, bz + nz * 0.9), cmd(name, 'jump once'));

    // crystals and anchors come first
    if(T >= st:'cp_next' && cp_combo(name, st, b, t, T),
        put(st, 'cp_next', T + global_cp_delay);
        return()
    );

    // melee between explosions, axe against a shield
    cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty) + ' ' + r2(tz));
    if(danger,
        cmd(name, 'hotbar ' + global_cp_guard),
        de <= global_reach && T - st:'last_atk' >= global_sword_cd,
        axe = gamerule_for(st, 'axe_swap') && T >= st:'noaxe' && holds_shield(t) && cp_has(b, global_cp_axe, '_axe$');
        cmd(name, 'hotbar ' + if(axe, global_cp_axe, global_cp_sword));
        cmd(name, 'attack once');
        put(st, 'last_atk', T);
        if(axe, put(st, 'noaxe', T + global_axe_lockout))
    )
);

// ---------- tnt_minecart mode ----------
// Hotbar: 1 sword, 2 rails, 3 axe, 4 golden apples, 5 tnt minecart, 6 pearls, 7 shield (totem when in danger),
// 8 flint and steel, 9 bow. Offhand totem. The crossbow is swapped into slot 9 while it is used.
// Globals moved to top of file (before pb_layout and difficulty profiles)

// The two supply shulker boxes in the tnt_minecart kit (both hold the same 27 stacks)
tm_shulker() -> (
    carts = map(range(5), 'id:"minecraft:tnt_minecart"');
    potions = map(['strong_strength', 'long_swiftness', 'long_fire_resistance'],
        str('id:"minecraft:splash_potion",components:{"minecraft:potion_contents":{potion:"minecraft:%s"}}', _)
    );
    group = list_concat(carts, potions);   // 5 carts + 3 potions, three times over
    items = ['id:"minecraft:rail",count:64'];
    items = list_concat(list_concat(items, group), ['id:"minecraft:arrow",count:64']);
    items = list_concat(list_concat(items, group), ['id:"minecraft:ender_pearl",count:16']);
    items = list_concat(items, group);
    'shulker_box[container=[' + join(',', map(items, str('{slot:%d,item:{%s}}', _i, _))) + ']]'
);

give_tm_kit(name) -> (
    run('clear ' + name);
    cmd(name, 'hotbar 9');   // used as the enchanting slot, so it is filled last
    keep = [['unbreaking', 3], ['mending', 1]];
    mace_give(name, 'armor.head', 'netherite_helmet', list_concat([['protection', 4], ['respiration', 3], ['aqua_affinity', 1]], keep));
    mace_give(name, 'armor.chest', 'netherite_chestplate', list_concat([['protection', 4]], keep));
    mace_give(name, 'armor.legs', 'netherite_leggings', list_concat([['blast_protection', 4], ['swift_sneak', 3]], keep));
    mace_give(name, 'armor.feet', 'netherite_boots',
        list_concat([['blast_protection', 4], ['feather_falling', 4], ['depth_strider', 3], ['soul_speed', 3]], keep));
    mace_give(name, 'hotbar.0', 'netherite_sword', list_concat([['sharpness', 5], ['fire_aspect', 2], ['sweeping_edge', 3], ['knockback', 2]], keep));
    mace_give(name, 'hotbar.2', 'netherite_axe', list_concat([['sharpness', 5], ['efficiency', 5]], keep));
    mace_give(name, 'hotbar.6', 'shield', keep);
    mace_give(name, 'hotbar.7', 'flint_and_steel', keep);
    mace_give(name, 'inventory.0', 'crossbow', list_concat([['quick_charge', 3], ['piercing', 4]], keep));
    mace_give(name, 'inventory.2', 'netherite_pickaxe', list_concat([['efficiency', 5], ['silk_touch', 1]], keep));
    mace_give(name, 'hotbar.8', 'bow', list_concat([['power', 5], ['punch', 2], ['flame', 1]], keep));

    cp_put(name, 'weapon.offhand', 'totem_of_undying');
    cp_put(name, 'hotbar.1', 'rail 64');
    cp_put(name, 'hotbar.3', 'golden_apple 64');
    cp_put(name, 'hotbar.4', 'tnt_minecart');
    cp_put(name, 'hotbar.5', 'ender_pearl 16');

    strength = 'splash_potion[potion_contents={potion:"minecraft:strong_strength"}]';
    swiftness = 'splash_potion[potion_contents={potion:"minecraft:long_swiftness"}]';
    fire_resistance = 'splash_potion[potion_contents={potion:"minecraft:long_fire_resistance"}]';
    box = tm_shulker();

    cp_put(name, 'inventory.1', 'arrow 64');
    // minecarts don't stack: one per slot
    for([3, 4, 5, 12, 13, 14, 20, 21, 22, 23], cp_put(name, 'inventory.' + _, 'tnt_minecart'));
    for([6, 15, 24], cp_put(name, 'inventory.' + _, strength));
    cp_put(name, 'inventory.7', fire_resistance);
    cp_put(name, 'inventory.16', swiftness);
    for([8, 17, 26], cp_put(name, 'inventory.' + _, 'ender_pearl 16'));
    for([9, 18], cp_put(name, 'inventory.' + _, 'totem_of_undying'));
    for([10, 19], cp_put(name, 'inventory.' + _, box));
    cp_put(name, 'inventory.11', 'oak_log 64');   // cover against its own carts
    cp_put(name, 'inventory.25', 'experience_bottle 64');
    cp_put(name, 'inventory.26', 'water_bucket');
    cmd(name, 'hotbar 1');
    b = player(name);
    if(b != null && !cp_has(b, global_tm_cart, 'tnt_minecart$'),
        print('ApexBot: the tnt_minecart kit could not be given to ' + name)
    )
);

tm_restock(name, b, danger) -> (
    for([
        [global_tm_sword, '_sword$'], [global_tm_rail, global_tm_rail_pat], [global_tm_axe, '_axe$'],
        [global_tm_apple, 'golden_apple$'], [global_tm_cart, 'tnt_minecart$'], [global_tm_pearl, 'ender_pearl$'],
        [global_tm_guard, if(danger, 'totem_of_undying$', 'shield$')],
        [global_tm_flint, 'flint_and_steel$'], [global_tm_bow, global_tm_bow_pat]
    ],
        [slot, pat] = _;
        if(!cp_has(b, slot, pat),
            src = mace_find(b, pat);
            if(src != null, hotbar_swap(name, b, slot - 1, src))
        )
    )
);

tm_xbow_allowed(st) -> (
    d = bot_difficulty(st);
    gamerule_for(st, 'xbow') && bot_combat_mode(st) == 'tnt_minecart' && (d == 'hard' || d == 'extreme')
);

tm_loaded(it) -> it != null && (str(it:2) ~ 'charged_projectiles[^a-z]*[{]') != null;

// Drop whatever the bot is doing. Switching items first stops a half-drawn bow from firing.
tm_cancel(name, st) -> (
    if(st:'tm_load' > 0 || st:'tm' == 6,
        cmd(name, 'hotbar ' + global_tm_sword);
        cmd(name, 'stop');
        put(st, 'ctl', '')
    );
    put(st, 'tm', 0);
    put(st, 'tm_load', 0)
);

// The block the arrow crosses just before it reaches the cart, or null if a fire there wouldn't work
tm_fire_cell(b, eye, cell) -> (
    [x, y, z] = cell;
    cx = x + 0.5; cy = y + global_tm_aim_y; cz = z + 0.5;
    vx = eye:0 - cx; vz = eye:2 - cz;
    hd = max(sqrt(vx * vx + vz * vz), 0.001);
    feet = map(query(b, 'pos'), floor(_));
    for(range(1, 16),
        d = _ * 0.1;
        c = [floor(cx + vx / hd * d), y, floor(cz + vz / hd * d)];
        if(c != cell,
            [fx, fy, fz] = c;
            ok = cy + (eye:1 - cy) * d / hd < y + 1 && !(fx == feet:0 && fz == feet:2)
                && (str(block(fx, fy, fz)) == 'fire' || (air(fx, fy, fz) && blocks_movement(fx, fy - 1, fz)));
            return(if(ok, c, null))
        )
    );
    null
);

// True if the target stands in front of the cart, so it would catch the arrow itself
tm_blocked(eye, tfeet, c) -> (
    vx = c:0 - eye:0; vz = c:2 - eye:2;
    hd = max(sqrt(vx * vx + vz * vz), 0.001);
    wx = tfeet:0 - eye:0; wz = tfeet:2 - eye:2;
    along = (wx * vx + wz * vz) / hd;
    along > 0 && along < hd - 0.6 && abs(wx * vz - wz * vx) / hd < 0.45
);

// Does the line from a to c pass through the box lo..hi?
tm_ray_box(a, c, lo, hi) -> (
    t0 = 0; t1 = 1;
    for(range(3),
        d = c:_ - a:_;
        if(abs(d) < 0.0001,
            if(a:_ < lo:_ || a:_ > hi:_, return(false)),
            u = (lo:_ - a:_) / d;
            v = (hi:_ - a:_) / d;
            t0 = max(t0, min(u, v));
            t1 = min(t1, max(u, v))
        )
    );
    t0 <= t1
);

// Is the bot's own hitbox (plus a little drift) in the way of placing a block here?
tm_in_cell(b, cell) -> (
    [x, y, z] = cell;
    [px, py, pz] = query(b, 'pos');
    abs(px - x - 0.5) < 0.82 && abs(pz - z - 0.5) < 0.82 && py < y + 1 && py + 1.8 > y
);

// Where a log shields the bot from the blast without stopping the arrow, or null.
// insta (bow): the log must also leave the bot a clear view to place the rail and the cart.
tm_cover_cell(b, eye, cell, fire, insta) -> (
    [x, y, z] = cell;
    cx = x + 0.5; cz = z + 0.5;
    pos = query(b, 'pos');
    feet = map(pos, floor(_));
    boom = [cx, y + 0.1, cz];   // carts explode from their base
    aim = [cx, y + global_tm_aim_y, cz];
    vx = pos:0 - cx; vz = pos:2 - cz;
    hd = max(sqrt(vx * vx + vz * vz), 0.001);
    px = -vz / hd; pz = vx / hd;
    best = null; best_n = 0;
    seen = {};
    for([0.35, 0.45, 0.55, 0.65],
        f = _;
        for([y, feet:1],
            lx = floor(cx + vx * f); ly = _; lz = floor(cz + vz * f);
            c = [lx, ly, lz];
            usable = !has(seen, c) && c != cell && c != fire && !tm_in_cell(b, c)
                && !tm_ray_box(eye, aim, [lx - 0.05, ly - 0.05, lz - 0.05], [lx + 1.05, ly + 1.05, lz + 1.05])
                && (!insta
                    || (!tm_ray_box(eye, [cx, y - 0.02, cz], [lx - 0.05, ly - 0.05, lz - 0.05], [lx + 1.05, ly + 1.05, lz + 1.05])
                        && !tm_ray_box(eye, [cx, y + 0.06, cz], [lx - 0.05, ly - 0.05, lz - 0.05], [lx + 1.05, ly + 1.05, lz + 1.05])))
                && (blocks_movement(lx, ly, lz)
                    || (air(lx, ly, lz) && blocks_movement(lx, ly - 1, lz)
                        && length(entity_area('*', [lx + 0.5, ly + 0.5, lz + 0.5], [0.49, 0.49, 0.49])) == 0));
            put(seen, c, true);
            if(usable,
                // count how many lines from the blast to the bot's body the log stops
                n = 0;
                for([-0.28, 0, 0.28],
                    o = _;
                    for([0.1, 0.6, 1.1, 1.6],
                        body = [pos:0 + px * o, pos:1 + _, pos:2 + pz * o];
                        if(tm_ray_box(boom, body, [lx, ly, lz], [lx + 1, ly + 1, lz + 1]), n += 1)
                    )
                );
                if(n > best_n, best_n = n; best = c)
            )
        )
    );
    if(best_n / 12 >= global_tm_min_cover, best, null)
);

// Best place for a cart next to the target: [rail cell, fire cell, log cell] or null.
// wide (bow / insta cart): cells on other levels count too. The cart may sit above the bot (as high as it can still
// click the top of the floor block) and the target's own level scores best, because that is where the blast hurts most.
tm_candidates(b, t, wide) -> (
    tfeet = query(t, 'pos');
    eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];
    [fx, fy, fz] = map(tfeet, floor(_));
    bpos = query(b, 'pos');
    bfy = floor(bpos:1);
    found = [];
    for(range(-2, 3), dx = _;
        for(range(-2, 3), dz = _;
            for(if(wide, range(-1, 3), range(-1, 2)), dy = _;
                x = fx + dx; y = fy + dy; z = fz + dz;
                c = [x + 0.5, y + 0.4, z + 0.5];
                // distances are plain maths, so rule cells out before looking at any blocks
                if(cp_dist(tfeet, c) <= 3.5 && cp_dist(eye, [x + 0.5, y, z + 0.5]) <= 4.4,
                    rail = str(block(x, y, z)) == 'rail';
                    // a rail can only go on top of a floor block the bot can see the top of
                    if((!wide || rail || eye:1 > y + 0.05)
                            && (rail || (air(x, y, z) && blocks_movement(x, y - 1, z)))
                            && !tm_blocked(eye, tfeet, c) && cp_safe(b, tfeet, c)
                            && nav_sight(query(b, 'pos'), [x + 0.5, y - 0.5, z + 0.5]),
                        // an existing rail saves a step
                        found += [cp_dist(tfeet, c) - if(rail, 0.5, 0)
                            + if(wide, 1.2 * abs(y - fy) - if(y > bfy, 0.6, 0), 0), [x, y, z]]
                    )
                )
            )
        )
    );
    [eye, sort_key(found, _:0)]
);

tm_spot(b, candidates, xbow) -> (
    [eye, found] = candidates;
    // insta cart (bow): the log is a bonus, never a requirement. A cell with a log that leaves the rail and
    // the cart placeable wins, and without one (or without a log in the inventory) the best cell is used with no log.
    if(!xbow,
        logs = mace_find(b, 'oak_log$') != null;
        best_cell = null;
        tried = 0;
        for(found,
            cell = _:1;
            if(best_cell == null, best_cell = cell);
            if(!logs, break());
            cover = tm_cover_cell(b, eye, cell, null, true);
            if(cover != null, return([cell, null, cover]));
            tried += 1;
            if(tried >= 8, break())
        );
        return(if(best_cell == null, null, [best_cell, null, null]))
    );
    tried = 0;
    for(found,
        cell = _:1;
        fire = if(xbow, tm_fire_cell(b, eye, cell), null);
        if(!xbow || fire != null,
            cover = tm_cover_cell(b, eye, cell, fire, false);
            if(cover != null, return([cell, fire, cover]));
            tried += 1;
            if(tried >= 8, break())   // keeps the search cheap
        )
    );
    null
);

// Can the bot really place a rail (or the cart, if the rail is there) in this cell right now?
tm_placeable(name, b, cell) -> (
    [x, y, z] = cell;
    cx = x + 0.5; cz = z + 0.5;
    if(length(entity_area('living', [cx, y + 0.5, cz], [0.4, 0.5, 0.4])) > 0, return(false));
    if(str(block(x, y, z)) == 'rail',
        cp_aim_block(name, b, cell, [cx, y + 0.06, cz]),
        air(x, y, z) && cp_aim_block(name, b, [x, y - 1, z], [cx, y - 0.02, cz])
    )
);

// Runs the cart sequence.
// Crossbow (xbow): rail -> cart -> fire -> log cover -> shot.
// Bow (the insta cart): (log cover, only if there is one) -> flame arrow -> rail -> cart. The arrow is already flying when the cart goes down.
// Each step is checked in the world before the next one starts.
tm_step(name, st, b, T) -> (
    [x, y, z] = st:'tm_cell';
    cx = x + 0.5; cz = z + 0.5;
    xbow = st:'tm_xbow';
    if(T >= st:'tm_dead' || cp_dist(query(b, 'pos'), [cx, y, cz]) < 2,
        tm_cancel(name, st);
        put(st, 'tm_next', T + 10);
        return()
    );
    // a step that makes no progress for half a second won't work: give up and move on
    if(st:'tm' != st:'tm_seen', put(st, 'tm_seen', st:'tm'); put(st, 'tm_seen_t', T));
    if(st:'tm' != 6 && T - st:'tm_seen_t' >= 10,
        tm_cancel(name, st);
        put(st, 'tm_next', T + 10);
        put(st, 'melee_until', T + 40);
        return()
    );
    cart = length(entity_area('tnt_minecart', [cx, y + 0.5, cz], [0.2, 0.5, 0.2])) > 0;

    // insta cart: after the arrow is loosed, wait a tick before switching items, or the draw is cancelled
    if(!xbow && (st:'tm' == 1 || st:'tm' == 2) && T < st:'tm_t', return());

    if(st:'tm' == 1,
        if(str(block(x, y, z)) == 'rail',
            put(st, 'tm', 2),
            if(cp_aim_block(name, b, [x, y - 1, z], [cx, y - 0.02, cz]), cp_use(name, global_tm_rail));
            return()
        )
    );

    if(st:'tm' == 2,
        if(cart,
            // insta cart: the arrow is on its way and the cart is down, nothing else to do
            if(!xbow,
                put(st, 'tm', 0);
                put(st, 'tm_rest', T + 3);
                put(st, 'tm_next', T + global_tm_cart_cd);
                return()
            );
            put(st, 'tm', 3),
            if(cp_aim_block(name, b, [x, y, z], [cx, y + 0.06, cz]), cp_use(name, global_tm_cart));
            return()
        )
    );

    if(st:'tm' == 3,
        if(xbow,
            [fx, fy, fz] = st:'tm_fire';
            if(str(block(fx, fy, fz)) == 'fire',
                put(st, 'tm', 4),
                if(cp_aim_block(name, b, [fx, fy - 1, fz], [fx + 0.5, fy - 0.02, fz + 0.5]), cp_use(name, global_tm_flint));
                return()
            ),
            put(st, 'tm', 4)
        )
    );

    // the log goes in last, so it isn't in the way of placing the rest
    if(st:'tm' == 4,
        if(st:'tm_log' == null,
            put(st, 'tm', 5),   // insta cart without a log
            [lx, ly, lz] = st:'tm_log';
            if(blocks_movement(lx, ly, lz),
                put(st, 'tm', 5),
                // too close to fit the log in: step back first
                if(tm_in_cell(b, [lx, ly, lz]),
                    cp_move(name, st, -1, 0),
                    cp_aim_block(name, b, [lx, ly - 1, lz], [lx + 0.5, ly - 0.02, lz + 0.5]),
                    cp_use(name, global_tm_axe)
                );
                return()
            )
        )
    );

    // insta cart: the bow goes first. Start drawing the flame bow at the empty cell
    if(st:'tm' == 5 && !xbow,
        // make sure the rail and the cart can really go down (a block may be in the way) before the arrow is spent
        if(!tm_placeable(name, b, [x, y, z]),
            tm_cancel(name, st);
            put(st, 'tm_next', T + 10);
            put(st, 'melee_until', T + 40);
            return()
        );
        cmd(name, 'hotbar ' + global_tm_bow);
        cmd(name, 'look at ' + r2(cx) + ' ' + r2(y + global_tm_aim_y) + ' ' + r2(cz));
        cmd(name, 'use continuous');
        put(st, 'tm_t', T + global_tm_insta_draw);
        put(st, 'tm', 6);
        return()
    );

    // shoot
    eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];
    // lift the aim to make up for arrow drop (the crossbow is fast enough to need very little)
    p = min(if(xbow, global_tm_draw, global_tm_insta_draw), 20) / 20;
    speed = if(xbow, 3.15, p * p + 2 * p);
    flight = cp_dist(eye, [cx, y + global_tm_aim_y, cz]) / speed;
    cmd(name, 'look at ' + r2(cx) + ' ' + r2(y + global_tm_aim_y + 0.025 * flight * flight) + ' ' + r2(cz));
    if(!xbow && T < st:'tm_t', return());
    if(xbow,
        cmd(name, 'hotbar ' + global_tm_bow);
        cmd(name, 'use once');
        put(st, 'tm_xbow_t', T + global_tm_xbow_cd),
        cmd(name, 'stop');   // releases the bow
        put(st, 'ctl', '')
    );
    if(xbow,
        put(st, 'tm', 0);
        put(st, 'tm_rest', T + 3);
        put(st, 'tm_next', T + global_tm_cart_cd);
        return()
    );
    // insta cart: the arrow has been loosed. Now the rail and the cart go down under it
    put(st, 'tm', 1);
    put(st, 'tm_t', T + 1);
    put(st, 'tm_dead', max(st:'tm_dead', T + 25))
);

// Does the bot still have everything a cart needs?
tm_can_cart(b) -> (
    cp_has(b, global_tm_rail, global_tm_rail_pat) && mace_find(b, 'tnt_minecart$') != null
        && (mace_find(b, 'arrow$') != null   // the bow's insta cart works without a log
            || (mace_find(b, 'oak_log$') != null && (xb = mace_find(b, 'crossbow$'); xb != null && tm_loaded(inventory_get(b, xb)))))
);

// Start a cart if there is a good spot. Returns true if it did.
tm_plan(name, st, b, t, T) -> (
    if(!query(b, 'on_ground') || !cp_has(b, global_tm_rail, global_tm_rail_pat) || !cp_has(b, global_tm_cart, 'tnt_minecart$'),
        return(false)
    );
    // the crossbow cart needs a log for its cover, the bow's insta cart does not
    has_log = mace_find(b, 'oak_log$') != null;
    src = mace_find(b, 'crossbow$');
    xbow = has_log && tm_xbow_allowed(st) && T >= st:'tm_xbow_t' && src != null && tm_loaded(inventory_get(b, src))
        && cp_has(b, global_tm_flint, 'flint_and_steel$');
    spot = if(xbow, tm_spot(b, tm_candidates(b, t, false), true), null);
    if(spot == null,
        xbow = false;
        if(!cp_has(b, global_tm_bow, global_tm_bow_pat) || mace_find(b, 'arrow$') == null, return(false));
        spot = tm_spot(b, tm_candidates(b, t, true), false)
    );
    if(spot == null, return(false));
    if(xbow && src != global_tm_bow - 1, hotbar_swap(name, b, global_tm_bow - 1, src));
    // the logs borrow the axe slot; restocking puts the axe back afterwards
    logs = mace_find(b, 'oak_log$');
    if(spot:2 != null && logs != global_tm_axe - 1, hotbar_swap(name, b, global_tm_axe - 1, logs));
    put(st, 'tm_cell', spot:0);
    put(st, 'tm_log', spot:2);
    put(st, 'tm_fire', spot:1);
    put(st, 'tm_xbow', xbow);
    // crossbow: rail first. Bow (insta cart): log cover first if there is one, then the arrow, then rail and cart
    put(st, 'tm', if(xbow, 1, if(spot:2 == null, 5, 4)));
    put(st, 'tm_seen', 0);
    put(st, 'tm_dead', T + if(xbow, 40, if(spot:2 == null, 45, 60)));
    cp_move(name, st, 0, 0);
    tm_step(name, st, b, T);
    true
);

// ---------- tnt_minecart: pearl checks ----------
// False if a wall or ceiling is within reach blocks of the throw, so the pearl would go nowhere
tm_pearl_clear(b, point, reach) -> (
    eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];
    way = point - eye;
    dist = max(sqrt(way:0 ^ 2 + way:1 ^ 2 + way:2 ^ 2), 0.001);
    way = way / dist;
    for(range(1, floor(min(dist, reach) * 2) + 1),
        p = eye + way * (_ * 0.5);
        if(blocks_movement(p:0, p:1, p:2), return(false))
    );
    true
);

// Aim for an escape pearl: straight away from t if possible, else to a side. null = cornered
tm_away_aim(b, t, far) -> (
    [bx, by, bz] = query(b, 'pos');
    [tx, ty, tz] = query(t, 'pos');
    dx = bx - tx; dz = bz - tz;
    hd = max(sqrt(dx * dx + dz * dz), 0.001);
    nx = dx / hd; nz = dz / hd;
    for([0, 45, -45, 90, -90],
        aim = [bx + (nx * cos(_) - nz * sin(_)) * far,
               by + 1.62 + global_retreat_up * far,
               bz + (nx * sin(_) + nz * cos(_)) * far];
        if(tm_pearl_clear(b, aim, 12), return(aim))
    );
    null
);

tm_may_chase(st, b, t, T) -> (
    // if the target bot has just pearled at us, let it arrive instead of swapping places
    other = global_bots:(query(t, 'name'));
    if(other != null && T - other:'chased_at' < 60, return(false));
    // the last chase pearl got us nowhere (stuck somewhere): don't keep repeating it
    last = st:'chase_from';
    last == null || T - st:'chased_at' > 400 || cp_dist(query(b, 'pos'), last) > 5
);

// ---------- tnt_minecart: splash potions ----------
// All nine hotbar slots are taken, so a potion borrows the flint and steel slot. tm_restock puts it back.
tm_buff_start(name, st, b, T) -> (
    if(!gamerule_for(st, 'potion_use') || T < st:'buff_ok' || query(b, 'health') < global_buff_min_hp || !query(b, 'on_ground'),
        return(false)
    );
    src = first(range(0, 36), potion_needed(b, st, T, inventory_get(b, _)));
    if(src == null, return(false));
    slot = if(src < 9, src + 1, hotbar_swap(name, b, global_tm_flint - 1, src); global_tm_flint);
    cmd(name, 'stop');
    cmd(name, 'hotbar ' + slot);
    cmd(name, 'look down');
    put(st, 'tm_buff', slot);
    put(st, 'ctl', '');
    true
);

tm_buff_step(name, st, b, T) -> (
    entry = buff_entry(inventory_get(b, st:'tm_buff' - 1));
    if(entry != null,
        cmd(name, 'look down');
        cmd(name, 'use once');
        bu = st:'buff_used';
        put(bu, entry:0, T)
    );
    put(st, 'tm_buff', 0);
    put(st, 'buff_ok', T + global_buff_cd);
    put(st, 'tm_rest', T + 3)
);

// ---------- tnt_minecart: shulker restocking ----------
// st:'tr': 0 idle, 1 decide how to get away, 2 throw pearl, 3 pearl in flight, 4 running,
//          5 pick a spot, 6 place the box, 7 open it, 8 take items, 9 mine it, 10 pick it up
global_tm_restock_safe = 20;     // place the box only when the nearest target is this far away
global_tm_restock_abort = 8;     // a target this close: stop taking, pack up
global_tm_restock_flee = 60;     // max ticks spent getting away

// [item pattern, potion pattern, text found in a box that holds it, restock at or below, fill up to, buff index]
global_tm_wants = [
    ['(^|:)ender_pearl$', null, 'minecraft:ender_pearl', 3, 32, null],
    ['tnt_minecart$', null, 'minecraft:tnt_minecart', 2, 11, null],
    ['splash_potion$', 'strength', 'strong_strength', 0, 3, 0],
    ['splash_potion$', 'swiftness', 'long_swiftness', 0, 1, 1],
    ['splash_potion$', 'fire_resistance', 'long_fire_resistance', 0, 1, 2],
    ['(^|:)arrow$', null, 'minecraft:arrow[^a-z_]', 8, 64, null],
    ['(^|:)rail$', null, 'minecraft:rail[^a-z_]', 8, 64, null]
];

tm_matches(it, w) -> it != null && ((it:0) ~ (w:0)) != null && (w:1 == null || (str(it:2) ~ (w:1)) != null);

tm_count(b, w) -> (
    n = 0;
    for(range(0, 36),
        it = inventory_get(b, _);
        if(tm_matches(it, w), n += it:1)
    );
    n
);

tm_empty_slots(b) -> length(filter(range(0, 36), inventory_get(b, _) == null));

// Supplies that have run low. A potion only counts if its effect is missing too.
// A potion thrown a moment ago may not have landed yet, so it doesn't count as missing
tm_buff_landed(st, T, effect) -> (
    last = (st:'buff_used'):effect;
    last == null || T - last > 100
);

tm_needed(b, st, T) -> (
    inv = filter(map(range(0, 36), inventory_get(b, _)), _ != null);
    filter(global_tm_wants,
        w = _;
        n = 0;
        for(inv, if(tm_matches(_, w), n += _:1));
        n <= w:3
            && (w:5 == null || (gamerule_for(st, 'potion_use') && buff_missing(b, global_buffs:(w:5))
                && tm_buff_landed(st, T, global_buffs:(w:5):0)))
    )
);

// Inventory slot of a shulker box that holds something on the list. A box with carts comes first.
tm_find_box(b, needed) -> (
    for(sort_key(needed, if(_:0 == 'tnt_minecart$', 0, 1)),
        w = _;
        slot = first(range(0, 36),
            it = inventory_get(b, _);
            it != null && ((it:0) ~ 'shulker_box$') != null && (str(it:2) ~ (w:2)) != null
        );
        if(slot != null, return(slot))
    );
    null
);

tr_next(st, stage, T, wait) -> (
    put(st, 'tr', stage);
    put(st, 'tr_t', T + wait)
);

tr_finish(name, st, T, delay) -> (
    cmd(name, 'stop');
    put(st, 'tr', 0);
    put(st, 'tr_ok', T + delay);
    put(st, 'tr_cell', null);
    put(st, 'tr_mining', false);
    put(st, 'tm_rest', T);
    put(st, 'weapon', 'none');
    put(st, 'ctl', '')
);

tr_box_placed(cell) -> cell != null && (str(block(cell)) ~ 'shulker_box$') != null;

tr_dropped_boxes(cell) -> (
    [x, y, z] = cell;
    filter(entity_area('item', [x + 0.5, y + 0.5, z + 0.5], [5, 4, 5]),
        (query(_, 'item'):0 ~ 'shulker_box$') != null
    )
);

// Get the box back without mining it: used when the fight is stopped or the bot gets stuck
tr_recover(name, st, b) -> (
    cell = st:'tr_cell';
    if(cell == null || st:'tr' < 6, return());
    if(tr_box_placed(cell),
        [x, y, z] = cell;
        run(str('execute at %s run loot give %s mine %d %d %d minecraft:netherite_pickaxe', name, name, x, y, z));
        set(cell, 'air'),
        for(tr_dropped_boxes(cell), modify(_, 'pos', query(b, 'pos')))
    )
);

tr_abort(name, st) -> (
    if(st:'tr' > 0,
        b = player(name);
        if(b != null, tr_recover(name, st, b));
        tr_finish(name, st, global_t, 0)
    )
);

// Start a restock if something ran out and a box can supply it. Returns true if it did.
tr_start(name, st, b, T) -> (
    if(!gamerule_for(st, 'restock') || T < st:'tr_ok' || mend_unsafe(st, b) || tm_empty_slots(b) == 0,
        return(false)
    );
    needed = tm_needed(b, st, T);
    if(length(needed) == 0 || tm_find_box(b, needed) == null, return(false));
    cmd(name, 'stop');
    put(st, 'tr', 1);
    put(st, 'tr_start', T);
    put(st, 'tr_got', 0);
    put(st, 'tr_cell', null);
    put(st, 'ctl', '');
    true
);

// A free floor cell near the bot with room above it for the lid
tr_spot(b) -> (
    pos = query(b, 'pos');
    eye = pos + [0, query(b, 'eye_height'), 0];
    fy = floor(pos:1 + 0.5);
    for([[2, 0], [-2, 0], [0, 2], [0, -2], [1, 1], [1, -1], [-1, 1], [-1, -1], [1, 0], [-1, 0], [0, 1], [0, -1]],
        x = floor(pos:0) + _:0;
        z = floor(pos:2) + _:1;
        if(air(x, fy, z) && air(x, fy + 1, z) && blocks_movement(x, fy - 1, z)
                && cp_empty_box([x + 0.5, fy + 0.5, z + 0.5], [0.49, 0.49, 0.49])
                && cp_dist(eye, [x + 0.5, fy, z + 0.5]) <= 4,
            return([x, fy, z])
        )
    );
    null
);

// Move one stack from the placed box into the bot's inventory. Returns false when done.
tr_take(name, st, b) -> (
    // one slot stays free so the box can be picked up again
    if(tm_empty_slots(b) < 2, return(false));
    dst = first(range(9, 36), inventory_get(b, _) == null);
    if(dst == null, return(false));
    [x, y, z] = st:'tr_cell';
    for(global_tm_wants,
        w = _;
        if(tm_count(b, w) < w:4,
            for(range(0, 27),
                if(tm_matches(inventory_get(block(x, y, z), _), w),
                    run(str('execute at %s run item replace entity %s %s from block %d %d %d container.%d',
                        name, name, slot_name(dst), x, y, z, _));
                    // only empty the box slot once the bot really has the stack
                    if(inventory_get(b, dst) == null, return(false));
                    run(str('execute at %s run item replace block %d %d %d container.%d with minecraft:air', name, x, y, z, _));
                    put(st, 'tr_got', st:'tr_got' + 1);
                    return(true)
                )
            )
        )
    );
    false
);

tr_tick(name, st, b, T) -> (
    stage = st:'tr';
    t = mend_threat(st, b);
    near = mend_threat_within(st, b, global_tm_restock_abort);
    // before the box is out, survival comes first
    if(stage <= 5 && mend_unsafe(st, b), put(st, 'heal_t', T + 100); tr_finish(name, st, T, 100); return());

    if(stage == 1,
        if(!mend_threat_within(st, b, global_tm_restock_safe), tr_next(st, 5, T, 40); return());
        pearl = inventory_get(b, global_tm_pearl - 1);
        aim = null;
        if(gamerule_for(st, 'pearling') && pearl != null && ((pearl:0) ~ 'ender_pearl$') != null
                && T >= st:'pearl_ok' && query(b, 'health') >= global_pearl_min_hp,
            aim = tm_away_aim(b, t, global_mending_pearl_dist)
        );
        if(aim != null,
            put(st, 'tr_aim', aim);
            cmd(name, 'hotbar ' + global_tm_pearl);
            tr_next(st, 2, T, 5),
            tr_next(st, 4, T, global_tm_restock_flee)
        );
        return()
    );

    if(stage == 2,
        aim = st:'tr_aim';
        cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
        cmd(name, 'use once');
        put(st, 'pearl_ok', T + global_pearl_cd);
        put(st, 'tr_pos', query(b, 'pos'));
        tr_next(st, 3, T, 40);
        return()
    );

    if(stage == 3,
        p = query(b, 'pos');
        q = st:'tr_pos';
        if((p:0 - q:0) ^ 2 + (p:2 - q:2) ^ 2 > 16 || T >= st:'tr_t', tr_next(st, 4, T, global_tm_restock_flee));
        return()
    );

    if(stage == 4,
        if(!mend_threat_within(st, b, global_tm_restock_safe),
            cmd(name, 'stop');
            tr_next(st, 5, T, 40),
            T - st:'tr_start' >= global_tm_restock_flee,
            // can't shake them off: place anyway unless they are right on top of the bot
            if(near, tr_finish(name, st, T, 100), cmd(name, 'stop'); tr_next(st, 5, T, 40)),
            mend_steer(name, b, t, T)
        );
        return()
    );

    if(stage == 5,
        if(T >= st:'tr_t', tr_finish(name, st, T, 100); return());
        if(!query(b, 'on_ground'), return());
        src = tm_find_box(b, tm_needed(b, st, T));
        cell = tr_spot(b);
        if(src == null, tr_finish(name, st, T, 100); return());
        if(cell == null,
            // no room here: take a few steps and try again
            cp_move(name, st, 1, 0);
            return()
        );
        cmd(name, 'stop');
        put(st, 'ctl', '');
        if(src != global_tm_flint - 1, hotbar_swap(name, b, global_tm_flint - 1, src));
        cmd(name, 'hotbar ' + global_tm_flint);
        put(st, 'tr_cell', cell);
        tr_next(st, 6, T, 20);
        return()
    );

    cell = st:'tr_cell';
    [x, y, z] = cell;
    centre = [x + 0.5, y + 0.5, z + 0.5];

    if(stage == 6,
        if(tr_box_placed(cell), tr_next(st, 7, T, 4); return());
        held = inventory_get(b, global_tm_flint - 1);
        if(T >= st:'tr_t' || held == null || ((held:0) ~ 'shulker_box$') == null, tr_finish(name, st, T, 100); return());
        if(cp_aim_block(name, b, [x, y - 1, z], [x + 0.5, y - 0.02, z + 0.5]), cp_use(name, global_tm_flint));
        return()
    );

    if(stage == 7,
        if(near || !tr_box_placed(cell), tr_next(st, 9, T, 120); return());
        if(T >= st:'tr_t' && cp_aim_block(name, b, cell, centre),
            cmd(name, 'use once');   // opens the lid
            tr_next(st, 8, T, 6),
            T >= st:'tr_t' + 20,
            tr_next(st, 8, T, 0)
        );
        return()
    );

    if(stage == 8,
        if(near || !tr_box_placed(cell), tr_next(st, 9, T, 120); return());
        cp_aim_block(name, b, cell, centre);
        if(T >= st:'tr_t',
            if(tr_take(name, st, b), tr_next(st, 8, T, 3), tr_next(st, 9, T, 120))
        );
        return()
    );

    if(stage == 9,
        if(!tr_box_placed(cell),
            cmd(name, 'stop');
            put(st, 'tr_mining', false);
            put(st, 'ctl', '');
            tr_next(st, 10, T, 100);
            return()
        );
        if(T >= st:'tr_t', tr_recover(name, st, b); tr_finish(name, st, T, 100); return());
        eye = query(b, 'pos') + [0, query(b, 'eye_height'), 0];
        if(cp_dist(eye, centre) > 4.2,
            // knocked out of reach: walk back to the box
            put(st, 'tr_mining', false);
            cmd(name, 'look at ' + r2(centre:0) + ' ' + r2(centre:1) + ' ' + r2(centre:2));
            cp_move(name, st, 1, 0);
            return()
        );
        if(!st:'tr_mining',
            cmd(name, 'stop');
            put(st, 'ctl', '');
            pick = mace_find(b, '_pickaxe$');
            if(pick != null && pick != global_tm_sword - 1, hotbar_swap(name, b, global_tm_sword - 1, pick));
            cmd(name, 'hotbar ' + global_tm_sword)
        );
        if(cp_aim_block(name, b, cell, centre) && !st:'tr_mining',
            cmd(name, 'attack continuous');
            put(st, 'tr_mining', true)
        );
        return()
    );

    // stage 10: walk over the dropped box
    drops = tr_dropped_boxes(cell);
    if(length(drops) == 0,
        tr_finish(name, st, T, if(st:'tr_got' > 0, 40, 200));
        return()
    );
    drop = (sort_key(drops, cp_dist(query(b, 'pos'), query(_, 'pos')))):0;
    if(T >= st:'tr_t' + 40, tr_finish(name, st, T, if(st:'tr_got' > 0, 40, 200)); return());
    // couldn't walk to it in time: bring it to the bot
    if(T >= st:'tr_t', modify(drop, 'pos', query(b, 'pos')); return());
    [ix, iy, iz] = query(drop, 'pos');
    cmd(name, 'look at ' + r2(ix) + ' ' + r2(iy + 0.2) + ' ' + r2(iz));
    cp_move(name, st, 1, 0);
    if(query(b, 'on_ground') && iy > query(b, 'pos'):1 + 0.6, cmd(name, 'jump once'))
);

// ---------- Unified junk cleanup (ALL modes including tnt_minecart) ----------
// Items that are useful in every mode
global_universal_keep_items = ['golden_apple$', 'ender_pearl$', 'totem_of_undying$', 'experience_bottle$',
    'water_bucket$', 'cobweb$', 'splash_potion$', '_sword$', '_axe$', 'shield$', 'mace$',
    'wind_charge$', 'firework_rocket$', 'tnt_minecart$', 'rail$', 'flint_and_steel$', 'bow$', 'pickaxe$', 'oak_log$',
    'arrow$', 'netherite_spear$'];

// Items that are only useful in one mode. Empty buckets are for picking water up again,
// and in mace mode whichever of elytra and chestplate is not worn waits in the inventory
global_mode_keep_items = {
    'cpvp' -> ['respawn_anchor$', 'end_crystal$', 'glowstone$', 'obsidian$'],
    'tnt_minecart' -> ['bucket$'],
    'diamond_smp' -> ['bucket$'],
    'mace' -> ['bucket$', 'elytra$', '_chestplate$']
};

global_keep_items = {};   // mode and item name -> is it on one of these lists?
// Checks if an item is junk that can be thrown away - UNIFIED for ALL modes
is_junk(st, b, slot) -> (
    it = inventory_get(b, slot);
    if(it == null, return(false));
    id = it:0;
    mode = bot_combat_mode(st);

    if(pb_is_block(id),
        if((id ~ 'oak_planks$') != null, return(false));
        // two stacks for climbing and bridges, the rest is in the way
        return(!gamerule_for(st, 'building')
            || length(filter(range(0, slot), other = inventory_get(b, _); other != null && pb_is_block(other:0))) >= 2)
    );

    // what only depends on the kind of item is worked out once
    key = mode + ' ' + id;
    if(!has(global_keep_items, key),
        put(global_keep_items, key, first(list_concat(global_universal_keep_items, global_mode_keep_items:mode || []), (id ~ _) != null) != null)
    );
    if(global_keep_items:key, return(false));

    // Keep shulker boxes unless empty
    if((id ~ 'shulker_box$') != null, return((str(it:2) ~ 'minecraft:container[^a-z_]') == null));

    // Mending armor may be parked while repairing. Everything else is junk
    !(has_mending(it) && item_max_durability(it) > 0)
);

find_junk(st, b) -> first(range(0, 36), is_junk(st, b, _));

// Throw one junk stack behind the bot
throw_junk(name, st, b, T) -> (
    if(!gamerule_for(st, 'cleanup') || st:'eating' || T < st:'junk_t', return(false));
    put(st, 'junk_t', T + global_junk_delay);
    junk = find_junk(st, b);
    if(junk == null, return(false));
    // Look behind and slightly up to throw away from the bot's path
    [bx, by, bz] = query(b, 'pos');
    [mx, my, mz] = query(b, 'motion');
    sp = sqrt(mx * mx + mz * mz);
    if(sp > 0.02,
        // Moving: throw opposite to motion
        nx = -mx / sp; nz = -mz / sp,
        // Not moving: throw away from current threat if any, otherwise random
        th = st:'threat';
        if(th != null && is_valid(b, th),
            [tx, ty, tz] = query(entity_id(th), 'pos');
            dx = bx - tx; dz = bz - tz;
            hd = max(sqrt(dx * dx + dz * dz), 0.001);
            nx = dx / hd; nz = dz / hd,
            // No threat: throw in a fixed direction (behind bot's yaw)
            yaw = query(b, 'yaw');
            nx = sin(yaw); nz = -cos(yaw)
        )
    );
    cmd(name, 'look at ' + r2(bx + nx * 5) + ' ' + r2(by + 2.5) + ' ' + r2(bz + nz * 5));
    cmd(name, 'dropStack ' + junk);
    true
);

tm_tick(name, st, b, T) -> (
    hp = query(b, 'health');
    cp_totem(name, st, b, T);
    danger = gamerule_for(st, 'totem') && (hp <= global_totem_hp || inventory_get(b, 40) == null);

    // a restock in progress owns the tick
    if(st:'tr' > 0,
        if(st:'fighting', tr_tick(name, st, b, T), tr_abort(name, st));
        return()
    );
    // armor repair, never in the middle of a cart or a potion throw
    if(st:'mstage' > 0 || (st:'tm' == 0 && st:'tm_load' == 0 && !st:'eating' && st:'tm_buff' == 0),
        mending = st:'mstage' > 0;
        if(auto_mend(name, st, b, T), return());
        // armor repair was broken off because of low health: heal
        if(mending && mend_unsafe(st, b), put(st, 'heal_t', T + 100))
    );
    if(st:'tm' == 0 && st:'tm_load' == 0 && !st:'eating' && st:'tm_buff' == 0 && T >= st:'tm_rest',
        tm_restock(name, b, danger)
    );

    // Junk cleanup (early, like cpvp_tick) - runs even when not fighting
    if(throw_junk(name, st, b, T), return());

    if(!st:'fighting',
        put(st, 'tm_buff', 0);
        tm_cancel(name, st);
        cp_cancel(name, st);
        return()
    );
    cands = filter(st:'targets', is_valid(b, _));
    if(length(cands) == 0, halt_bot(name); return());
    t = entity_id((sort_key(cands, dist2(b, _))):0);
    bpos = query(b, 'pos');
    tpos = query(t, 'pos');
    if(bpos == null || tpos == null, return());

    // a cart sequence is short, so it isn't interrupted to block
    if(st:'tm' > 0,
        cp_move(name, st, 0, 0);
        tm_step(name, st, b, T);
        return()
    );
    if(st:'tm_buff' > 0, tm_buff_step(name, st, b, T); return());
    if(brace(name, st, b, T), put(st, 'eating', false); put(st, 'tm_load', 0); return());
    if(st:'ctl' == 'brace', cmd(name, 'stop'); put(st, 'ctl', ''));   // lower the shield

    [bx, by, bz] = bpos;
    [tx, ty, tz] = tpos;
    ty = ty + 0.9;
    dx = tx - bx; dz = tz - bz;
    hd = max(sqrt(dx * dx + dz * dz), 0.001);
    de = sqrt(hd * hd + (ty - by - 1.62) ^ 2);
    nx = dx / hd; nz = dz / hd;
    safety = gamerule_for(st, 'pathfinding');

    // escape pearl when low
    if(gamerule_for(st, 'pearling') && hp < global_retreat_hp && de < 8 && T >= st:'pearl_ok' && T >= st:'retreat_ok'
            && cp_has(b, global_tm_pearl, 'ender_pearl$'),
        aim = tm_away_aim(b, t, 30);
        // cornered: fight on instead of throwing into the wall
        if(aim != null,
            tm_cancel(name, st);
            cp_pearl(name, st, aim, T);
            put(st, 'retreat_ok', T + global_retreat_cd);
            put(st, 'heal_t', T + 100);
            return()
        )
    );

    // golden apples, backing off while eating
    if(st:'eating',
        if(T >= st:'eat_end',
            cp_cancel(name, st);
            put(st, 'eat_ok', T + global_eat_cd),
            cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty) + ' ' + r2(tz));
            cp_move(name, st, if(!safety || nav_safe(bpos, -nx, -nz, 1.5), -1, 0), 0)
        );
        return()
    );
    // retreating or badly hurt: always eat. Otherwise the difficulty's eat_chance applies
    must_heal = T < st:'heal_t' || hp <= global_retreat_hp;
    want_apple = gamerule_for(st, 'eating') && hp < global_eat_hp && T >= st:'eat_ok' && (must_heal || T >= st:'skip_t')
        && cp_has(b, global_tm_apple, 'golden_apple$');
    if(want_apple && !must_heal && rand(1) >= global_eat_chance,
        put(st, 'skip_t', T + 60);
        want_apple = false
    );
    if(want_apple,
        tm_cancel(name, st);
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_tm_apple);
        cmd(name, 'use continuous');
        put(st, 'eating', true);
        put(st, 'eat_end', T + global_eat_time);
        put(st, 'ctl', '');
        return()
    );

    // resupply from a shulker box, then buff
    if(st:'tm_load' == 0 && (tr_start(name, st, b, T) || tm_buff_start(name, st, b, T)), return());

    // chase pearl
    if(gamerule_for(st, 'pearling') && de >= global_pearl_min_dist && hp >= global_pearl_min_hp && T >= st:'pearl_ok'
            && T >= st:'chase_t' && cp_has(b, global_tm_pearl, 'ender_pearl$') && tm_may_chase(st, b, t, T),
        pd = min(de, 45);
        aim = [tx, ty + global_pearl_arc * pd * pd, tz];
        if(tm_pearl_clear(b, aim, 8),
            tm_cancel(name, st);
            cp_pearl(name, st, aim, T);
            put(st, 'chased_at', T);
            put(st, 'chase_from', bpos);
            // the random part stops two bots from throwing in step
            put(st, 'chase_t', T + global_tm_chase_cd + floor(rand(global_tm_chase_cd / 2)));
            return()
        )
    );

    // crossbow: finish loading, or start loading it ahead of the next crossbow cart
    if(st:'tm_load' > 0,
        if(T >= st:'tm_load',
            cmd(name, 'stop');   // releasing leaves the crossbow loaded
            put(st, 'tm_load', 0);
            put(st, 'tm_rest', T + 3);
            put(st, 'ctl', '')
        ),
        if(tm_xbow_allowed(st) && T >= st:'tm_xbow_t' && de >= 2.5 && mace_find(b, 'arrow$') != null,
            src = mace_find(b, 'crossbow$');
            if(src != null && !tm_loaded(inventory_get(b, src)),
                if(src != global_tm_bow - 1, hotbar_swap(name, b, global_tm_bow - 1, src));
                cmd(name, 'stop');
                cmd(name, 'hotbar ' + global_tm_bow);
                cmd(name, 'use continuous');
                put(st, 'tm_load', T + global_tm_load_time);
                put(st, 'ctl', '')
            )
        )
    );

    // movement: stay a few blocks out when a cart is ready, close in when it isn't
    route = if(safety, nav_update(name, st, b, t, T), null);
    if(type(route) == 'list',
        cmd(name, 'look at ' + r2(route:0) + ' ' + r2(by + 1.62) + ' ' + r2(route:2));
        cp_move(name, st, 1, 0);
        if((query(b, 'on_ground') && route:1 > by + 0.6) || liquid(bpos), cmd(name, 'jump once'));
        return()
    );
    // hang back only when a cart is (nearly) ready, otherwise get well inside sword reach
    cart_ready = T >= st:'tm_next' - 10 && T >= st:'melee_until' && tm_can_cart(b);
    want = if(cart_ready, 3.8, global_reach - 0.6);
    f = if(de > want + 0.3, 1, de < want - 0.8, -1, 0);
    s = 0;
    if(gamerule_for(st, 'strafing') && de <= 5,
        if(T >= st:'strafe_t',
            if(rand(1) < 0.6, put(st, 'strafe', -st:'strafe'));
            put(st, 'strafe_t', T + 8 + floor(rand(20)))
        );
        s = st:'strafe'
    );
    if(safety,
        // blocked ahead: sidestep instead of standing there
        if(f != 0 && !nav_safe(bpos, nx * f, nz * f, 1.2), f = 0; s = st:'strafe');
        if(s != 0 && !nav_safe(bpos, nz * s, -nx * s, 1.2),
            s = -s;
            put(st, 'strafe', s);
            if(!nav_safe(bpos, nz * s, -nx * s, 1.2), s = 0)
        )
    );
    cp_move(name, st, f, s);
    if(f == 1 && query(b, 'on_ground') && blocks_movement(bx + nx * 0.9, by + 0.3, bz + nz * 0.9), cmd(name, 'jump once'));

    cmd(name, 'look at ' + r2(tx) + ' ' + r2(ty) + ' ' + r2(tz));
    if(st:'tm_load' > 0, return());   // hands are busy

    // carts first
    if(T >= st:'tm_next' && T >= st:'melee_until' && de <= 6.5,
        if(tm_plan(name, st, b, t, T), put(st, 'nospot', 0); return());
        // no good spot for a while: stop circling and use the sword for a bit
        if(de <= 4.5 && query(b, 'on_ground'),
            put(st, 'nospot', st:'nospot' + 1);
            if(st:'nospot' >= 15,
                put(st, 'nospot', 0);
                put(st, 'melee_until', T + 50)
            )
        )
    );

    // melee between carts, axe against a shield
    // only hold a totem in the main hand while the offhand one is gone
    if(danger && inventory_get(b, 40) == null && cp_has(b, global_tm_guard, 'totem_of_undying$'),
        cmd(name, 'hotbar ' + global_tm_guard),
        de <= global_reach && T - st:'last_atk' >= global_sword_cd,
        axe = gamerule_for(st, 'axe_swap') && T >= st:'noaxe' && holds_shield(t) && cp_has(b, global_tm_axe, '_axe$');
        cmd(name, 'hotbar ' + if(axe, global_tm_axe, global_tm_sword));
        cmd(name, 'attack once');
        put(st, 'last_atk', T);
        if(axe, put(st, 'noaxe', T + global_axe_lockout))
    )
);

// ---------- main AI ----------
// ---------- climbing ladders and building up ----------
// Takes over while the target is 2+ blocks above or below, or across a gap

pb_is_block(id) -> (id ~ '^(cobblestone|cobbled_deepslate|stone|dirt|deepslate|netherrack|end_stone|andesite|diorite|granite|tuff|blackstone|basalt|sandstone|terracotta|bricks)$|(_planks|_wool|_concrete|_terracotta|_bricks)$') != null;

pb_block_slot(b) -> first(range(0, 36),
    it = inventory_get(b, _);
    it != null && pb_is_block(it:0)
);

// Other actions that must not be interrupted
pb_busy(st, b) -> (
    st:'tm' > 0 || st:'tr' > 0 || st:'mstage' > 0 || st:'tm_buff' > 0 || st:'tm_load' > 0 || st:'eating'
        || st:'ostage' > 0 || st:'pstage' > 0 || st:'rstage' > 0 || st:'wstage' > 0 || st:'wf' != null || st:'mc_phase' > 0 || st:'cp_bow' > 0
        || query(b, 'health') < global_retreat_hp || nav_type(map(query(b, 'pos'), floor(_))) == 'web'
);

pb_climb_end(name, st, T) -> (
    slot = st:'cl_slot';
    src = st:'cl_src';
    b = player(name);
    // put the borrowed hotbar slot back the way it was
    if(slot != null && b != null,
        if(inventory_get(b, src) == null,
            if(inventory_get(b, slot) != null, hotbar_swap(name, b, src, slot)),
            hotbar_swap(name, b, slot, src)
        )
    );
    put(st, 'cl', null);
    put(st, 'cl_slot', null);
    put(st, 'cl_next', T + 20);
    put(st, 'ctl', '');
    put(st, 'weapon', 'none');   // re-selects the weapon
    nav_reset(st);
    cmd(name, 'stop')
);

// Which way (towards the target) is there a gap next to the standable cell? null = none
pb_gap_dir(cell, tpos) -> (
    [x, y, z] = cell;
    dx = tpos:0 - x - 0.5;
    dz = tpos:2 - z - 0.5;
    ways = if(abs(dx) >= abs(dz), [[if(dx > 0, 1, -1), 0, abs(dx)], [0, if(dz > 0, 1, -1), abs(dz)]],
        [[0, if(dz > 0, 1, -1), abs(dz)], [if(dx > 0, 1, -1), 0, abs(dx)]]);
    way = first(ways,
        [ox, oz, far] = _;
        far >= 1 && !blocks_movement(x + ox, y - 1, z + oz) && !blocks_movement(x + ox, y, z + oz)
            && !blocks_movement(x + ox, y + 1, z + oz)
    );
    if(way == null, null, [way:0, way:1])
);

// Put building blocks on the hotbar (borrowing slot 9 if needed); false if the bot has none
pb_hold_block(name, st, b) -> (
    src = pb_block_slot(b);
    if(src == null, return(false));
    slot = src;
    if(src > 8,
        slot = 8;
        hotbar_swap(name, b, slot, src);
        put(st, 'cl_slot', slot);
        put(st, 'cl_src', src)
    );
    put(st, 'cl_hot', slot + 1);
    true
);

pb_climb_start(name, st, b, t, T) -> (
    put(st, 'cl_next', T + 10);
    bpos = query(b, 'pos');
    tpos = query(t, 'pos');
    dy = tpos:1 - bpos:1;
    building = gamerule_for(st, 'building') && pb_block_slot(b) != null;
    // while bridging or building is an option, a deep drop doesn't count as a way across
    drop = global_nav_max_drop;
    if(building && dy > -2, global_nav_max_drop = 3);
    cache = {};
    start = nav_cell(cache, bpos);
    goal = nav_goal(cache, tpos);
    direct = abs(dy) < 2 && nav_direct(bpos, tpos);
    path = if(direct, [], nav_search(cache, start, goal));
    global_nav_max_drop = drop;
    if(direct, return(false));

    end = if(length(path) > 0, path:(length(path) - 1), start);
    reached = end == goal;
    ladder = nav_type(start) == 'ladder' || first(path, nav_type(_) == 'ladder') != null;
    pillar = dy >= 2 && (tpos:0 - bpos:0) ^ 2 + (tpos:2 - bpos:2) ^ 2 <= 3.5 ^ 2;
    walk = false;
    mode = null;

    if(ladder && (reached || abs(end:1 - goal:1) < abs(start:1 - goal:1) - 1),
        walk = true,
        !reached && building,
        if(pillar, mode = 'pillar',
            pb_gap_dir(end, tpos) != null,
            // get to the edge first, then pillar up to the target's height or bridge across
            if(end != start, walk = true, mode = if(dy >= 2, 'pillar', 'bridge'))
        )
    );

    if(walk,
        put(st, 'cl', 'path');
        put(st, 'cl_path', path);
        put(st, 'cl_i', 0),
        mode != null && pb_hold_block(name, st, b),
        put(st, 'cl', mode);
        put(st, 'cl_y0', bpos:1);
        put(st, 'cl_far', max(5, sqrt((tpos:0 - bpos:0) ^ 2 + (tpos:2 - bpos:2) ^ 2) + 3));
        put(st, 'cl_cell', start - [0, 1, 0]);
        put(st, 'cl_last', null);
        put(st, 'cl_count', 0),
        return(false)
    );
    cmd(name, 'stop');
    put(st, 'cl_jump', false);
    put(st, 'cl_t', T);
    put(st, 'ctl', '');
    true
);

// Sneak backwards to the edge, place a block against the side of the one underfoot, back onto it, repeat
pb_climb_bridge(name, st, b, t, T) -> (
    [x, y, z] = query(b, 'pos');
    tpos = query(t, 'pos');
    [sx, sy, sz] = st:'cl_cell';
    held = inventory_get(b, st:'cl_hot' - 1);
    dx = tpos:0 - sx - 0.5;
    dz = tpos:2 - sz - 0.5;
    if(held == null || !pb_is_block(held:0) || T - st:'cl_t' > 60 || st:'cl_count' >= 48 || y < sy + 0.5
            || (abs(dx) < 1.5 && abs(dz) < 1.5),
        pb_climb_end(name, st, T);
        return()
    );
    ox = 0; oz = 0;
    if(abs(dx) >= abs(dz), ox = if(dx > 0, 1, -1), oz = if(dz > 0, 1, -1));
    nx = sx + ox; nz = sz + oz;
    // a wall in the way
    if(blocks_movement(nx, sy + 1, nz) || blocks_movement(nx, sy + 2, nz), pb_climb_end(name, st, T); return());

    cmd(name, 'hotbar ' + st:'cl_hot');
    cmd(name, 'sneak');
    // how far the bot is from the middle of its block, in the bridging direction
    along = (x - sx - 0.5) * ox + (z - sz - 0.5) * oz;
    // how far it has drifted sideways off the middle line
    latx = if(ox == 0, x - sx - 0.5, 0);
    latz = if(oz == 0, z - sz - 0.5, 0);
    eye = y + 1.27;   // sneaking eye height
    solid = blocks_movement(nx, sy, nz);
    if(solid && along >= 0.7,
        // stepped onto the next block; if it isn't one we placed, the gap is crossed
        if(st:'cl_count' > 0 && st:'cl_last' != [nx, sy, nz], pb_climb_end(name, st, T); return());
        put(st, 'cl_cell', [nx, sy, nz]);
        put(st, 'cl_t', T)
    );
    // Never stop: back to the gap, pitch 81 degrees down, walking backwards
    // (12.63 down over 2 across; latx/latz steer back to the middle line)
    cmd(name, 'look at ' + r2(x - ox * 2 + latx) + ' ' + r2(eye - 12.63) + ' ' + r2(z - oz * 2 + latz));
    cmd(name, 'move backward');
    // far enough over the edge for that view to hit the side face: right-click
    if(!solid && along >= 0.71,
        cmd(name, 'use once');
        if(st:'cl_last' != [nx, sy, nz],
            put(st, 'cl_last', [nx, sy, nz]);
            put(st, 'cl_count', st:'cl_count' + 1)
        )
    )
);

// Follow a path that goes up or down a ladder
pb_climb_path(name, st, b, T) -> (
    path = st:'cl_path';
    i = st:'cl_i';
    [x, y, z] = query(b, 'pos');
    while(i < length(path) && (x - path:i:0 - 0.5) ^ 2 + (z - path:i:2 - 0.5) ^ 2 < 0.2 && abs(y - path:i:1) < 0.6, 16,
        i += 1;
        put(st, 'cl_t', T)
    );
    // the air block on top of a ladder can't be stood in: head straight for the ledge behind it
    if(i + 1 < length(path) && path:(i + 1):1 == path:i:1 && nav_type(path:i) != 'ladder'
            && nav_type(path:i - [0, 1, 0]) == 'ladder' && nav_type(map([x, y, z], floor(_))) == 'ladder',
        i += 1
    );
    put(st, 'cl_i', i);
    if(i >= length(path), pb_climb_end(name, st, T); put(st, 'cl_next', T + 1); return());
    if(T - st:'cl_t' > 60, pb_climb_end(name, st, T); return());

    [wx, wy, wz] = path:i;
    hd = sqrt((x - wx - 0.5) ^ 2 + (z - wz - 0.5) ^ 2);
    up = wy > y + 0.3;
    forward = if(up, hd > 0.15, wy < y - 0.3, hd > 0.25, true);
    cmd(name, 'look at ' + r2(wx + 0.5) + ' ' + r2(y + 1.6) + ' ' + r2(wz + 0.5));
    if(!up && st:'cl_jump', cmd(name, 'stop'));
    cmd(name, if(forward, 'move forward', 'move'));
    if(up && !st:'cl_jump', cmd(name, 'jump continuous'));
    put(st, 'cl_jump', up)
);

// Jump and place a block underneath, again and again, until level with the target
pb_climb_pillar(name, st, b, t, T) -> (
    [x, y, z] = query(b, 'pos');
    tpos = query(t, 'pos');
    ground = query(b, 'on_ground');
    held = inventory_get(b, st:'cl_hot' - 1);
    fx = floor(x); fz = floor(z);
    if(held == null || !pb_is_block(held:0) || T - st:'cl_t' > 60
            || (tpos:0 - x) ^ 2 + (tpos:2 - z) ^ 2 > st:'cl_far' ^ 2
            || (ground && (y >= tpos:1 - 0.6 || blocks_movement(fx, floor(y + 0.01) + 2, fz))),
        level = ground && y >= tpos:1 - 0.6;
        pb_climb_end(name, st, T);
        // reached the height: check for a gap to bridge before the bot wanders off
        if(level, put(st, 'cl_next', T + 1));
        return()
    );
    cmd(name, 'hotbar ' + st:'cl_hot');

    if(ground,
        if((x - fx - 0.5) ^ 2 + (z - fz - 0.5) ^ 2 > 0.04,
            // line up with the middle of the block first
            cmd(name, 'look at ' + r2(fx + 0.5) + ' ' + r2(y + 1.6) + ' ' + r2(fz + 0.5));
            cmd(name, 'sneak');
            cmd(name, 'move forward'),

            cmd(name, 'move');
            cmd(name, 'unsneak');
            cmd(name, 'look down');
            put(st, 'cl_y0', y);
            cmd(name, 'jump once')
        ),
        // high enough to fit a block underneath
        cmd(name, 'look down');
        cell = [fx, floor(st:'cl_y0' + 0.01), fz];
        if(y >= st:'cl_y0' + 1.05 && !blocks_movement(cell),
            cmd(name, 'use once');
            put(st, 'cl_t', T)
        )
    )
);

// True if climbing or building owns this tick
pb_climb(name, st, b, T) -> (
    active = st:'cl' != null;
    if(!active && (!st:'fighting' || !gamerule_for(st, 'pathfinding') || T < st:'cl_next' || !query(b, 'on_ground')),
        return(false)
    );
    cands = if(st:'fighting', filter(st:'targets', is_valid(b, _)), []);
    if(length(cands) == 0 || pb_busy(st, b),
        if(active, pb_climb_end(name, st, T));
        return(false)
    );
    t = entity_id((sort_key(cands, dist2(b, _))):0);
    if(!active,
        bpos = query(b, 'pos');
        tpos = query(t, 'pos');
        // on level ground this is only about gaps, which need blocks
        if(abs(tpos:1 - bpos:1) < 2 && (!gamerule_for(st, 'building') || pb_block_slot(b) == null), return(false));
        // already close enough to hit: leave it to the fighting code
        if(cp_dist(bpos, tpos) <= global_reach && nav_sight(bpos, tpos), return(false));
        return(pb_climb_start(name, st, b, t, T))
    );
    if(st:'cl' == 'path', pb_climb_path(name, st, b, T),
        st:'cl' == 'bridge', pb_climb_bridge(name, st, b, t, T),
        pb_climb_pillar(name, st, b, t, T)
    );
    true
);

tick_bot(name) -> (
    st = global_bots:name;
    b = player(name);
    if(b == null || (st:'spawned') == false, return());
    T = global_t;

    // >>> PERFORMANCE: Cache expensive queries ONCE per tick <<<
    bpos = query(b, 'pos');
    if(bpos == null, return());
    hp = query(b, 'health');
    bmotion = query(b, 'motion');
    on_ground = query(b, 'on_ground');

    pb_autosort(name, st, b, T);

    if(pb_climb(name, st, b, T), return());

    mode = bot_combat_mode(st);
    mode_sword = mode == 'sword';
    mode_mace = mode == 'mace';

    // crystal PvP has its own AI
    if(mode == 'cpvp', cpvp_tick(name, st, b, T); return());
    if(mode == 'tnt_minecart', tm_tick(name, st, b, T); return());

    // --- 1. WEB ESCAPE (Water Bucket) ---
    if(web_escape(name, st, b, T), put(st, 'eating', false); return());

    if(mode_mace, mace_totem(name, st, b, T));

    // mace attack already in the air
    if(st:'mc_phase' > 0, mace_air(name, st, b, T); return());

    // --- 2. MAINTENANCE ---
    if(!st:'eating',
        water_refill(name, st, b, T); 

        // pearl-less web bubble in progress
        if(web_drop(name, st, b, T), return());

        // --- 2a. FETCH WATER ---
        if(st:'wba' == 0 && water_scoop(name, st, b, T), return());

        // --- 2b. ARMOR MENDING (XP Bottles) ---
        if(auto_mend(name, st, b, T), return());

        // --- 2c. JUNK CLEANUP (throw out useless items) ---
        if(throw_junk(name, st, b, T), return())
    );

    // --- 3. HEALTH / POTIONS / PEARLS / COMBAT ---
    // hp cached at tick start

    // Use stricter patterns from global_slot_items
    apple_pat   = global_slot_items:'golden_apple';
    totem_pat   = global_slot_items:'totem_of_undying';
    pearl_pat   = global_slot_items:'ender_pearl';
    axe_pat     = global_slot_items:'_axe';
    
    apple_item = inventory_get(b, global_apple_slot - 1);
    has_apple = apple_item != null && ((apple_item:0) ~ apple_pat) != null;
    totem_item = inventory_get(b, global_totem_slot - 1);
    has_totem = totem_item != null && ((totem_item:0) ~ totem_pat) != null;
    pearl_item = inventory_get(b, global_pearl_slot - 1);
    has_pearl = pearl_item != null && ((pearl_item:0) ~ pearl_pat) != null;

    pot_item = inventory_get(b, global_potion_slot - 1);

    // Potion throw in progress
    os = st:'ostage';
    if(os > 0,
        cmd(name, 'look down');
        if(os == 1, cmd(name, 'use once'));
        put(st, 'ostage', if(os >= 2, 0, os + 1));
        return()
    );

    // Pearl State Machine (Includes Retreat Webbing)
    ps = st:'pstage';
    if(ps > 0,
        // --- RETREAT SPECIFIC: WEBBING PHASE (Stages 2-6) ---
        if(st:'pmode' == 'retreat' && ps >= 2,
            // Stage 2: Switch to Cobwebs, Look Straight Down
            if(ps == 2,
                if(!gamerule_for(st, 'web_bubble'),
                    put(st, 'pstage', 6);
                ,
                    cobweb_ok = ensure_cobweb(name, st, b);
                    if(!cobweb_ok, 
                        put(st, 'pstage', 6);
                    , 
                        cmd(name, 'hotbar ' + global_cobweb_slot);
                        cmd(name, 'look 90 0');
                        put(st, 'pstage', 3);
                    )
                );
                return(true)
            );

            // Stages 3, 4, 5: Spam Place (Feet, Head, Top)
            if(ps == 3 || ps == 4 || ps == 5,
                cmd(name, 'use once');
                // Cache result to avoid repeated inventory scans
                if(!st:'cobweb_cached', put(st, 'cobweb_cached', ensure_cobweb(name, st, b)));
                put(st, 'pstage', ps + 1);
                return(true)
            );

            // Stage 6: Restore Weapon & Enter Flight Wait
            if(ps == 6,
                put(st, 'cobweb_cached', false);
                restore_slot = if(st:'weapon' == 'axe', global_axe_slot, 
                               st:'weapon' == 'shield', global_totem_slot, 
                               global_sword_slot);
                cmd(name, 'hotbar ' + restore_slot);
                put(st, 'web_ok', global_t + 40); 
                put(st, 'pstage', 0);
                put(st, 'ctl', ''); put(st, 'ctl_t', 0);
                return(true)
            );
        );

        // --- STANDARD PEARL LOGIC (Chase / Normal) ---
        if(ps == 1,
            aim = st:'pa';
            cmd(name, 'look at ' + r2(aim:0) + ' ' + r2(aim:1) + ' ' + r2(aim:2));
            cmd(name, 'use once');
            put(st, 'pstage', 2);
            return(true)
        );

        if(ps == 2,
            put(st, 'pstage', 0);
            return(true)
        );
    );

    // Totem <-> Shield swap
    rs = st:'rstage';
    if(rs > 0,
        if(rs == 1, cmd(name, 'swapHands'));
        if(rs >= 2,
            put(st, 'rec', st:'rdir' == 'in');
            put(st, 'rec_t', T);
            put(st, 'ctl', '')
        );
        put(st, 'rstage', if(rs >= 2, 0, rs + 1));
        return()
    );
    rec = st:'rec';

    // Buff potion due?
    buff_due = gamerule_for(st, 'potion_use') && (st:'fighting') && !rec && hp >= global_buff_min_hp && potion_needed(b, st, T, pot_item);

    // Retreat pearl wanted?
    cands = if(st:'fighting', filter(st:'targets', is_valid(b, _)), []);
    near2 = if(length(cands) > 0, (sort(map(cands, dist2(b, _)))):0, 999999);
    retreat_base = has_pearl && st:'pfly' < 0 && T >= st:'pearl_ok' && T >= st:'retreat_ok'
        && hp < global_retreat_hp && hp >= global_retreat_min_hp
        && near2 < global_retreat_enemy_dist * global_retreat_enemy_dist;
    totem_first = retreat_base && !rec && has_totem && hp <= global_pearl_damage;
    retreat_wanted = retreat_base && !totem_first;

    // Low HP with no pearls: web bubble and run
    if(st:'fighting' && !rec && hp < global_retreat_hp && hp >= global_retreat_min_hp
            && hp > global_totem_hp
            && near2 < global_retreat_enemy_dist * global_retreat_enemy_dist
            && T >= st:'retreat_ok' && can_web_drop(name, st, b, T),
        put(st, 'eating', false);
        put(st, 'retreat_ok', T + global_retreat_cd);
        web_drop_start(name, st, T);
        return()
    );

    // Too low: Totem Swap
    if(gamerule_for(st, 'totem') && !rec && has_totem && !retreat_wanted && (hp <= global_totem_hp || totem_first),
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_totem_slot);
        put(st, 'eating', false);
        put(st, 'rdir', 'in');
        put(st, 'rstage', 1);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'rec');
        return()
    );

    // Healed up: Swap back
    if(gamerule_for(st, 'totem') && rec && !(st:'eating') && (hp > global_rec_exit_hp || T - st:'rec_t' > global_rec_timeout),
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_totem_slot);
        put(st, 'rdir', 'out');
        put(st, 'rstage', 1);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'rec');
        return()
    );

    // Diving or rushing attacker: shield first, everything else waits
    if(brace(name, st, b, T), return());

    // Buff Fetch
    if(gamerule_for(st, 'potion_use') && (st:'fighting') && !rec && !(st:'eating'), buff_fetch(name, st, b, T));

    // Throw Buff
    if(gamerule_for(st, 'potion_use') && buff_due && !(st:'eating') && st:'pstage' == 0 && T >= st:'buff_ok',
        bu = st:'buff_used';
        put(bu, (buff_entry(pot_item)):0, T);
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_potion_slot);
        cmd(name, 'look down');
        put(st, 'ostage', 1);
        put(st, 'buff_ok', T + global_buff_cd);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'pot');
        return()
    );

    if(st:'eating' && retreat_wanted,
        put(st, 'eating', false);
        put(st, 'ctl', '');
        cmd(name, 'stop')
    );

    if(st:'eating',
        if(T >= st:'eat_end',
            put(st, 'eating', false);
            put(st, 'eat_ok', T + max(global_eat_cd, global_sword_cd + 12));
            put(st, 'ctl', '');
            cmd(name, 'stop'),
            return()
        )
    );

    // Eat Golden Apple
    if(gamerule_for(st, 'eating') && !(st:'eating') && !retreat_wanted && has_apple && hp < global_eat_hp && T >= st:'eat_ok',
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_apple_slot);
        cmd(name, 'use continuous');
        look = query(b, 'look');
        if(nav_safe(bpos, -(look:0), -(look:2), 1.2), cmd(name, 'move backward'));
        put(st, 'eating', true);
        put(st, 'eat_end', T + global_eat_time);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'eat');
        return()
    );

    // Idle State
    if((st:'fighting') == false,
        idle_want = if(rec, 'shield', 'sword');
        if(st:'weapon' != idle_want,
            cmd(name, 'hotbar ' + if(rec, global_totem_slot, global_sword_slot));
            put(st, 'weapon', idle_want);
            put(st, 'sh_up', false)
        );
        if(rec && st:'ctl' != 'rshield',
            cmd(name, 'stop');
            cmd(name, 'use continuous');
            put(st, 'ctl', 'rshield')
        );
        return()
    );

    // --- COMBAT LOGIC ---
    // cands already computed above (valid targets, stable within this tick)
    
    // AUTO-STOP: If we were fighting but no valid targets remain (killed/left), halt completely.
    if(length(cands) == 0,
        if((st:'fighting') == true,
            halt_bot(name); // Clears targets, sets fighting=false, stops movement
        ,
            // Not fighting, just ensure idle
            if(st:'ctl' != 'idle', cmd(name, 'stop'); put(st, 'ctl', 'idle'))
        );
        return()
    );
    t = entity_id(if(length(cands) == 1, cands:0, (sort_key(cands, dist2(b, _))):0));

    tpos = query(t, 'pos');
    thealth = query(t, 'health');
    tuuid = query(t, 'uuid');
    if(bpos == null || tpos == null, return()); // Safety: entity unloaded (bpos cached at tick start)
    
    [bx, by, bz] = bpos;
    [tx, ty, tz] = tpos;
    // after a web break the feet are open: aim at the feet while the head/waist is still covered by cobweb
    ty = ty + if(T < st:'wba_feet' || web_above_feet(t), 0.1, 0.9);

    dx = tx - bx; dz = tz - bz;
    hd = max(sqrt(dx * dx + dz * dz), 0.001);
    dy = ty - (by + 1.62);
    de = sqrt(hd * hd + dy * dy);
    nx = dx / hd; nz = dz / hd;

    // Mace: wind charge jumps and elytra dives. Between them the normal ground fighting below applies.
    // Before each aerial attack, wait until every available buff has been applied
    if(mode_mace && st:'mc_phase' == 0,
        buffing = gamerule_for(st, 'potion_use') && !rec && hp >= global_buff_min_hp && buff_pending(b, st, T);
        if(!buffing, put(st, 'buff_wait', null), st:'buff_wait' == null, put(st, 'buff_wait', T));
        // give up after 6 seconds (e.g. no free slot to fetch a potion) so the bot can't get stuck
        if(!buffing || T - st:'buff_wait' > 120,
            if(mace_start(name, st, b, t, T), return())
        )
    );

    // Route: null = fight directly, 'hold' = can't get closer safely, list = next waypoint
    safety = gamerule_for(st, 'pathfinding');
    route = if(safety && !rec, nav_update(name, st, b, t, T), null);
    moving_route = type(route) == 'list';

    if(moving_route,
        // face the waypoint exactly, smoothing here would swing the bot over edges
        put(st, 'ax', route:0); put(st, 'ay', by + 1.62); put(st, 'az', route:2);
        cmd(name, 'look at ' + r2(route:0) + ' ' + r2(by + 1.62) + ' ' + r2(route:2));
        aligned = false
    );

    // Pearl Chase Logic
    tid = query(t, 'uuid');
    pp = st:'pp';
    vx = 0; vy = 0; vz = 0;
    if(pp != null && st:'ptid' == tid && st:'ppt' == T - 1,
        vx = tx - pp:0; vy = ty - pp:1; vz = tz - pp:2;
        if(sqrt(vx * vx + vy * vy + vz * vz) >= global_pearl_jump,
            put(st, 'pearl_until', T + global_pearl_window);
            vx = 0; vy = 0; vz = 0
        )
    );
    put(st, 'pp', [tx, ty, tz]);
    put(st, 'ptid', tid);
    put(st, 'ppt', T);

    // Pearl Landed Check
    bp = st:'bp';
    if(st:'pfly' >= 0,
        if(bp != null && st:'bpt' == T - 1
                && sqrt((bx - bp:0) ^ 2 + (by - bp:1) ^ 2 + (bz - bp:2) ^ 2) >= 2,
            put(st, 'pfly', -1),
            T - st:'pfly' > global_pearl_timeout,
            put(st, 'pfly', -1)
        )
    );
    put(st, 'bp', [bx, by, bz]);
    put(st, 'bpt', T);

    // Far Flying Target
    fy = ty - 0.9;
    t_air = !blocks_movement(tx, fy - 1, tz) && !blocks_movement(tx, fy - 2, tz) && !blocks_movement(tx, fy - 3, tz);
    if(t_air && de >= global_fly_dist, put(st, 'pearl_until', T + global_pearl_window));

    // Pearl Aim Calc
    pd = min(de, 45);
    lead = pd / 1.5 * global_pearl_lead;
    px = tx + vx * lead;
    py = ty + vy * lead + global_pearl_arc * pd * pd;
    pz = tz + vz * lead;

    // Chase Pearl
    if(gamerule_for(st, 'pearling') && has_pearl && !rec && st:'pfly' < 0 && T < st:'pearl_until' && T >= st:'pearl_ok'
            && de >= global_pearl_min_dist && hp >= global_pearl_min_hp,
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_pearl_slot);
        cmd(name, 'look at ' + r2(px) + ' ' + r2(py) + ' ' + r2(pz));
        put(st, 'pmode', 'chase');
        put(st, 'pa', [px, py, pz]);
        put(st, 'pstage', 1);
        put(st, 'pearl_ok', T + global_pearl_cd);
        put(st, 'pfly', T);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'pearl');
        return()
    );

    // Retreat Pearl
    if(gamerule_for(st, 'pearling') && retreat_wanted,
        rtx = bx - nx * global_retreat_dist;
        rtz = bz - nz * global_retreat_dist;
        rty = by + 1.62 + global_retreat_dist * global_retreat_up;
        cmd(name, 'stop');
        cmd(name, 'hotbar ' + global_pearl_slot);
        cmd(name, 'look at ' + r2(rtx) + ' ' + r2(rty) + ' ' + r2(rtz));
        put(st, 'pa', [rtx, rty, rtz]);
        put(st, 'pmode', 'retreat');
        put(st, 'pstage', 1);
        put(st, 'pearl_ok', T + global_pearl_cd);
        put(st, 'retreat_ok', T + global_retreat_cd);
        put(st, 'pfly', T);
        put(st, 'weapon', 'none');
        put(st, 'chk_t', -1);
        put(st, 'blk', 0);
        put(st, 'ctl', 'pearl');
        return()
    );

    // Hit Check -> Axe Swap
    axe_item = inventory_get(b, global_axe_slot - 1);
    has_axe = axe_item != null && ((axe_item:0) ~ axe_pat) != null;
    chk_t = st:'chk_t';
    if(chk_t >= 0 && T >= chk_t,
        if(thealth >= st:'chk_hp',
            if(st:'chk_w' == 'sword' && has_axe && holds_shield(t) && T >= st:'noaxe',
                put(st, 'axe_pending', true)
            ),
            put(st, 'axe_pending', false)
        );
        put(st, 'chk_t', -1)
    );

    // Alignment for direct combat (not on a route)
    if(!moving_route,
        if(st:'ax' == null, put(st, 'ax', tx); put(st, 'ay', ty); put(st, 'az', tz));
        ax = st:'ax'; ay = st:'ay'; az = st:'az';
        // Aim smoothing, two steps per tick
        loop(2,
            ax += (tx + rand(0.3) - 0.15 - ax) * global_aim_speed;
            ay += (ty + rand(0.3) - 0.15 - ay) * global_aim_speed;
            az += (tz + rand(0.3) - 0.15 - az) * global_aim_speed
        );
        put(st, 'ax', ax); put(st, 'ay', ay); put(st, 'az', az);
        aim_err = sqrt((ax - tx) ^ 2 + (ay - ty) ^ 2 + (az - tz) ^ 2);
        aligned = aim_err < 0.5;
        cmd(name, 'look at ' + r2(ax) + ' ' + r2(ay) + ' ' + r2(az));
    );

    // Weapon Selection
    weapon = st:'weapon';
    want = if(gamerule_for(st, 'axe_swap') && st:'axe_pending' && has_axe, 'axe', 'sword');
    if(rec, want = 'shield');
    if(want != weapon,
        cmd(name, 'hotbar ' + if(want == 'axe', global_axe_slot, want == 'shield', global_totem_slot, global_sword_slot));
        put(st, 'weapon', want);
        put(st, 'sh_up', false);
        put(st, 'last_atk', if(want == 'axe', T - (global_axe_cd - global_axe_swap_delay), T));
        weapon = want
    );
    combo = mode_sword && weapon == 'sword' && !rec && combo_enabled(st);
    cd = if(weapon == 'axe', global_axe_cd, combo, max(global_sword_cd, global_combo_cd), global_sword_cd);
    ready = (T - st:'last_atk') >= cd;
    if(weapon == 'shield', ready = false);

    // --- OFFENSIVE WEB BREAK (diamond_smp only) ---
    // Target in a web bubble (a web at its feet AND one on its upper body): pour water at the bottom, wait for the
    // webs to wash away, scoop the water back up, then attack. A target with only one web is left alone.
    // wba stages: 0 idle, 1 switch to water and aim, 2 pour, 3 wait, 5 scoop it back, 4 restore weapon
    wba = st:'wba';
    if(mode == 'diamond_smp' && gamerule_for(st, 'web_break') && wba == 0 && T >= st:'web_ok'
            && !st:'eating' && web_at_feet(t) != null && web_above_feet(t),
        wbb = web_bubble_bottom(t);
        water_pat = global_slot_items:'water_bucket';
        it = inventory_get(b, global_water_slot - 1);
        if(wbb != null && it != null && ((it:0) ~ water_pat) != null && web_aim_ok(b, wbb:0, wbb:1),
            put(st, 'wba', 1);
            put(st, 'wba_t', T);
            put(st, 'wba_tries', 0);
            put(st, 'wba_target', tuuid);
            put(st, 'wba_save_weapon', weapon);
            wba = 1
        )
    );

    if(wba > 0,
        wbb = web_bubble_bottom(t);
        // before pouring: abort if the target changed, left the web or can't be reached any more
        if((wba == 1 || wba == 2) && (tuuid != st:'wba_target' || wbb == null || !web_above_feet(t)
                || !web_aim_ok(b, wbb:0, wbb:1)),
            wba = 4
        );
        if(wba == 1,
            cmd(name, 'stop');
            put(st, 'ctl', '');
            cmd(name, 'hotbar ' + global_water_slot);
            cmd(name, 'look at ' + r2((wbb:1):0) + ' ' + r2((wbb:1):1) + ' ' + r2((wbb:1):2));
            put(st, 'wba_cell', wbb:0);
            put(st, 'wba_src', null);
            put(st, 'wba', 2);
            put(st, 'wba_t', T),
            wba == 2,
            // one tick after the hotbar switch and the aim, so the right item is in hand
            put(st, 'wba_before', web_sources(wbb:0));
            cmd(name, 'look at ' + r2((wbb:1):0) + ' ' + r2((wbb:1):1) + ' ' + r2((wbb:1):2));
            cmd(name, 'use once');
            put(st, 'wba_tries', st:'wba_tries' + 1);
            put(st, 'wba', 3);
            put(st, 'wba_t', T),
            wba == 3,
            if(T - st:'wba_t' >= 2,
                it = inventory_get(b, global_water_slot - 1);
                if(it != null && ((it:0) ~ (global_slot_items:'water_bucket')) != null,
                    // nothing was poured: try again, or give up for a while
                    if(st:'wba_tries' >= global_web_water_tries,
                        put(st, 'web_ok', T + global_web_drop_cd);
                        put(st, 'wba', 4),
                        put(st, 'wba', 1)
                    ),
                    if(st:'wba_src' == null,
                        before = st:'wba_before';
                        new = filter(web_sources(st:'wba_cell'), before ~ _ == null);
                        if(length(new) > 0, put(st, 'wba_src', new:0))
                    );
                    // water needs 5 ticks per block to flow into the web
                    if(T - st:'wba_t' >= 30 || (T - st:'wba_t' >= 7 && web_at_feet(t) == null),
                        put(st, 'wba', if(st:'wba_src' == null, 4, 5));
                        put(st, 'wba_t', T)
                    )
                )
            ),
            wba == 5,
            src = st:'wba_src';
            it = inventory_get(b, global_water_slot - 1);
            if(!pb_is_source(src) || it == null || it:0 != 'bucket',
                // picked up (or gone)
                put(st, 'wba', 4),
                pos = query(b, 'pos');
                centre = [src:0 + 0.5, src:1 + 0.5, src:2 + 0.5];
                if(T - st:'wba_t' > 12 || cp_dist([pos:0, pos:1 + 1.62, pos:2], centre) > 4.5,
                    // missed, or knocked too far away: let the water fetching walk over to it
                    put(st, 'wf', src);
                    put(st, 'wf_t', T + 100);
                    put(st, 'wf_path', null);
                    put(st, 'wf_p', 0);
                    put(st, 'wba', 4),
                    cmd(name, 'stop');
                    put(st, 'ctl', '');
                    cmd(name, 'hotbar ' + global_water_slot);
                    cmd(name, 'look at ' + r2(centre:0) + ' ' + r2(centre:1) + ' ' + r2(centre:2));
                    if((T - st:'wba_t') % 4 == 1, cmd(name, 'use once'))
                )
            )
        );
        if(wba == 4,
            restore_slot = if(st:'wba_save_weapon' == 'axe', global_axe_slot,
                           st:'wba_save_weapon' == 'shield', global_totem_slot,
                           global_sword_slot);
            cmd(name, 'hotbar ' + restore_slot);
            put(st, 'weapon', st:'wba_save_weapon');
            put(st, 'sh_up', false);
            // empty ctl so the movement code below sends its keys again
            put(st, 'ctl', '');
            put(st, 'ctl_t', 0);
            put(st, 'wba', 0);
            put(st, 'wba_target', null);
            put(st, 'wba_cell', null);
            // aim low for a moment, the feet are what is open now
            put(st, 'wba_feet', T + global_web_feet_time);
            put(st, 'web_ok', max(st:'web_ok', T + 20));
            // let the refill code top the slot up if it is empty
            put(st, 'wref_t', min(st:'wref_t', T + global_water_refill_delay))
        );
        return()
    );

    // Strafing
    s = st:'strafe';
    if(gamerule_for(st, 'strafing'),
        if(T >= st:'strafe_t',
            // Extreme difficulty: strafe much less, focus on crit jumping
            if(bot_difficulty(st) == 'extreme',
                if(rand(1) < 0.2, s = -s);
                put(st, 'strafe_t', T + 30 + floor(rand(40))),
                if(rand(1) < 0.7, s = -s);
                put(st, 'strafe_t', T + 8 + floor(rand(22)))
            )
        );
        if(blocks_movement(bx + nz * s * 0.9, by + 0.5, bz - nx * s * 0.9), s = -s);
    );
    put(st, 'strafe', s);
    if(de > 5, s = 0);

    // Spacing
    f = 0;
    if(de > 2.7, f = 1, de < 1.9, f = -1);
    if(rec, f = if(de < 8, -1, 0));
    // Combo: keep sprinting into the target, letting go briefly after each hit (w-tap)
    if(combo,
        f = if(T - st:'combo_hit' <= global_combo_reset, 0, de > 1.2, 1, -1)
    );

    // Follow the route, or make sure direct combat movement doesn't go over an edge
    if(moving_route,
        f = 1; s = 0,
        route == 'hold',
        f = 0; s = 0,
        safety,
        if(f != 0 && !nav_safe(bpos, nx * f, nz * f, 1.2), f = 0);
        if(s != 0 && !nav_safe(bpos, nz * s, -nx * s, 1.2),
            s = -s;
            put(st, 'strafe', s);
            if(!nav_safe(bpos, nz * s, -nx * s, 1.2), s = 0)
        );
        // both keys together move diagonally, check that too
        if(f != 0 && s != 0 && !nav_safe(bpos, (nx * f + nz * s) * 0.707, (nz * f - nx * s) * 0.707, 1.2), s = 0)
    );

    // Use cached values from tick start
    mv = bmotion:1;
    do_jump = false;
    do_attack = false;

    // Step Up / Swim
    if(moving_route,
        wdx = route:0 - bx; wdz = route:2 - bz;
        if((on_ground && route:1 > by + 0.6 && wdx * wdx + wdz * wdz < 2.25) || liquid(bpos),
            do_jump = true
        ),
        f == 1 && on_ground,
        fx = bx + nx * 0.9; fz = bz + nz * 0.9;
        if(blocks_movement(fx, by + 0.3, fz) && !blocks_movement(fx, by + 1.3, fz) && !blocks_movement(fx, by + 2.3, fz),
            do_jump = true
        )
    );

    // Shield Logic (Smoothed with hysteresis & prediction)
    hotbar_shield = mace_has(b, global_totem_slot - 1, 'shield$') && !mace_has(b, 40, 'shield$');
    has_shield = holds_shield(b) || hotbar_shield;
    block = 0;
    if(gamerule_for(st, 'shielding') && has_shield && !(st:'eating'),
        // Predict enemy position in global_shield_predict_ticks
        // Simple linear prediction based on current velocity
        pred_de = de;
        tv = query(t, 'motion');
        if(tv != null && length(tv) >= 3,
            pred_dx = dx + tv:0 * global_shield_predict_ticks;
            pred_dz = dz + tv:2 * global_shield_predict_ticks;
            pred_hd = max(sqrt(pred_dx * pred_dx + pred_dz * pred_dz), 0.001);
            pred_dy = dy + tv:1 * global_shield_predict_ticks;
            pred_de = sqrt(pred_hd * pred_hd + pred_dy * pred_dy);
        );
        
        // Hysteresis: use different thresholds for raising vs lowering shield
        was_blocking = st:'blk' == 1;
        shield_raise_dist = global_block_dist;
        shield_lower_dist = global_block_dist + global_shield_hysteresis;
        
        should_block = T >= st:'noblock' && pred_de < if(was_blocking, shield_lower_dist, shield_raise_dist) 
                        && !(ready && de <= global_reach);
        
        // Minimum hold time once blocking
        if(was_blocking && T - st:'ctl_t' < global_shield_min_hold,
            should_block = true
        );
        
        if(should_block && !moving_route && !combo, block = 1);
        
        // Force block when weapon is shield
        if(weapon == 'shield', block = 1);
    );
    // A hotbar shield replaces the sword, so only block right after a hit or while still closing in
    if(hotbar_shield && (weapon != 'sword' || (T - st:'hit_t' >= global_hotbar_shield_window && de <= global_reach + 1)),
        block = 0
    );

    // Attack Logic
    if(ready && de <= global_reach && aligned,
        go = true;
        // no jump crits when the leap could carry the bot over an edge
        if(gamerule_for(st, 'crit_jump') && !combo && st:'crit_try' && (!safety || f != 1 || nav_safe(bpos, nx, nz, 2.5)),
            // Crit jump more frequently at mid-range (still within reach)
            crit_cd = if(bot_difficulty(st) == 'extreme',
                if(de > 2.0, 3, 5),
                if(bot_difficulty(st) == 'hard',
                    if(de > 2.0, 5, 8),
                    14));
            if(on_ground && T >= st:'crit_until',
                do_jump = true; put(st, 'crit_until', T + crit_cd); put(st, 'crit_jumped_t', T); go = false
            );
            if(!on_ground && mv > -0.03, go = false)
        );
        if(go && st:'blk' == 1,
            put(st, 'noblock', T + 6); block = 0; go = false
        );
        if(go && T - st:'crit_jumped_t' >= global_crit_jump_delay,
            do_attack = true;
            put(st, 'crit_jumped_t', -100);
            if(combo, put(st, 'combo_hit', T));
            block = 0;
            put(st, 'last_atk', T);
            put(st, 'chk_t', T + global_hit_check);
            put(st, 'chk_hp', query(t, 'health'));
            put(st, 'chk_w', weapon);
            put(st, 'noblock', T + if(hotbar_shield, 1, 4));
            put(st, 'hit_t', T);
            put(st, 'crit_try', rand(1) < global_crit_chance);
            if(weapon == 'axe',
                put(st, 'axe_pending', false);
                put(st, 'noaxe', T + global_axe_lockout)
            )
        )
    );

    // Swap the hotbar shield in and out. Swapping back restarts the attack cooldown.
    if(hotbar_shield,
        if(block == 1 && !st:'sh_up',
            cmd(name, 'hotbar ' + global_totem_slot);
            put(st, 'sh_up', true),
            block == 0 && st:'sh_up',
            cmd(name, 'hotbar ' + global_sword_slot);
            put(st, 'sh_up', false);
            put(st, 'last_atk', T);
            do_attack = false
        )
    );

    // Apply Movement
    put(st, 'blk', block);
    ctl = join(',', [f, s, if(f == 1, 1, 0), block]);
    if(ctl != st:'ctl' || T >= st:'ctl_t',
        cmd(name, 'stop');
        if(f == 1, cmd(name, 'move forward'), f == -1, cmd(name, 'move backward'));
        if(s == 1, cmd(name, 'move left'), s == -1, cmd(name, 'move right'));
        if(f == 1, cmd(name, 'sprint'));
        if(block == 1, cmd(name, 'use continuous'));
        put(st, 'ctl', ctl);
        put(st, 'ctl_t', T + 40)
    );

    if(do_jump, cmd(name, 'jump once'));
    if(do_attack, cmd(name, 'attack once'))
);

// --- STATE PERSISTENCE (JSON) ---
// Saves difficulty and combat mode to apexbot.data/apexbot_bots.json, but only where they
// differ from the defaults, so the settings survive /script load, reloads and restarts.

// Does this bot have any non-default setting saved?
_is_configured(name) -> has(global_saved_difficulty, name) || has(global_saved_combat_mode, name) || has(global_bot_gamerules, name);

// Saved value for a name, ignoring case (/apexbot spawn theo must find "Theo")
_saved_setting(saved, name) -> (
    key = first(keys(saved), lower(_) == lower(name));
    if(key == null, null, saved:key)
);

// Store a setting only if it isn't the default; going back to the default forgets it
_remember(saved, name, value, default) -> (
    if(value == default,
        delete(saved, name),
        put(saved, name, value)
    )
);

// Get all online carpet bots (fake players)
_online_bot_names() -> (
    res = [];
    for(entity_list('player'),
        if(is_fake(_), put(res, length(res), query(_, 'name')))
    );
    res
);

// Register an online carpet bot with fresh state (keeps saved settings if there are any)
adopt_bot(name) -> (
    b = player(name);
    if(!is_fake(b), return(false));
    real = query(b, 'name');
    diff = global_saved_difficulty:real;
    if(diff == null, diff = global_default_difficulty);
    cm = global_saved_combat_mode:real;
    if(cm == null, cm = global_default_combat_mode);
    st = new_bot_state(diff);
    put(st, 'combat_mode', cm);
    put(st, 'spawned', true);
    put(st, 'weapon', 'none');
    // Load per-bot gamerule overrides into bot state
    if(has(global_bot_gamerules, real),
        put(st, 'gamerules', copy(global_bot_gamerules:real))
    );
    put(global_bots, real, st);
    true
);

// Only restore bots that are currently online
restore_bots() -> (
    global_saved_difficulty = {};
    global_saved_combat_mode = {};
    global_bot_gamerules = {};
    data = read_file('apexbot_bots', 'json');
    if(data == null || type(data) != 'map', return());
    if(type(data:'bots') != 'map', return());
    global_saved_difficulty = data:'bots';
    if(has(data, 'combat_modes') && type(data:'combat_modes') == 'map',
        global_saved_combat_mode = data:'combat_modes'
    );
    if(has(data, 'bot_gamerules') && type(data:'bot_gamerules') == 'map',
        global_bot_gamerules = data:'bot_gamerules'
    );
    if(has(data, 'global_gamerules') && type(data:'global_gamerules') == 'map',
        // merge instead of replace, so gamerules added after the file was saved are kept
        saved_rules = data:'global_gamerules';
        for(keys(saved_rules),
            if(has(global_gamerules, _), put(global_gamerules, _, saved_rules:_))
        )
    );
    n = 0;
    for(_online_bot_names(), if(_is_configured(_) && adopt_bot(_), n += 1));
    save_bots();   // also drops default entries left in an older file
    if(n > 0, print('ApexBot: reconnected to ' + n + ' bot(s)'))
);

// Save configured bots (online + offline history) so late joiners restore correctly
save_bots() -> (
    // Update saved maps with current online bot states
    for(keys(global_bots),
        nm = _;
        st = global_bots:nm;
        _remember(global_saved_difficulty, nm, bot_difficulty(st), global_default_difficulty);
        _remember(global_saved_combat_mode, nm, bot_combat_mode(st), global_default_combat_mode);
        // The bot's own gamerules
        if(length(st:'gamerules' || {}) > 0,
            put(global_bot_gamerules, nm, copy(st:'gamerules')),
            delete(global_bot_gamerules, nm)
        )
    );
    // Drop any default values that came from an older file
    for(keys(global_saved_difficulty),
        if(global_saved_difficulty:_ == global_default_difficulty, delete(global_saved_difficulty, _))
    );
    for(keys(global_saved_combat_mode),
        if(global_saved_combat_mode:_ == global_default_combat_mode, delete(global_saved_combat_mode, _))
    );
    write_file('apexbot_bots', 'json', {'bots' -> global_saved_difficulty, 'combat_modes' -> global_saved_combat_mode, 'bot_gamerules' -> global_bot_gamerules, 'global_gamerules' -> global_gamerules})
);

// A saved bot that comes back online later (e.g. after a server restart)
__on_player_connects(p) -> (
    name = query(p, 'name');
    if(!has(global_bots, name) && _is_configured(name), adopt_bot(name); save_bots())
);

// Handle bot respawn (same entity, didn't disconnect)
__on_player_respawns(p) -> (
    name = query(p, 'name');
    if(!has(global_bots, name) && _is_configured(name) && is_fake(p), adopt_bot(name); save_bots())
);

// --- DEBUG COMMAND ---

debug_bot(bot) -> (
    b = player(bot);
    if(b == null, print('ApexBot: no online player named ' + bot); return());
    if(!has(global_bots, bot), print('ApexBot: no bot state for ' + bot); return());
    
    st = global_bots:bot;
    apply_difficulty(bot_difficulty(st), bot_combat_mode(st));
    print('§e=== ApexBot Debug: ' + bot + ' ===');
    print('§bDifficulty: §r' + bot_difficulty(st));
    print('§bCombo: §r' + (bot_combat_mode(st) == 'sword' && combo_enabled(st)));
    print('§bCombatMode: §r' + bot_combat_mode(st));
    print('§bState: §r fighting=' + st:'fighting' + ' weapon=' + st:'weapon' + ' rec=' + st:'rec');
    print('§bTargets: §r' + length(st:'targets') + ' valid');
    print('§bHP: §r' + query(b, 'health'));
    print('§bPos: §r' + str(query(b, 'pos')));
    if(bot_combat_mode(st) == 'tnt_minecart',
        xb = mace_find(b, 'crossbow$');
        print('§bTntCart: §r stage=' + st:'tm' + ' loading=' + (st:'tm_load' > 0) + ' xbow_allowed=' + tm_xbow_allowed(st)
            + ' xbow_loaded=' + (xb != null && tm_loaded(inventory_get(b, xb))) + ' cart_in=' + (st:'tm_next' - global_t)
            + ' restock=' + st:'tr' + ' restock_ok=' + (st:'tr_ok' - global_t))
    );
    print('§bShield: §r' + holds_shield(b) + ' blk=' + st:'blk');
    print('§bCooldowns: §r noblock=' + (st:'noblock' - global_t) + ' pearl_ok=' + (st:'pearl_ok' - global_t) 
        + ' retreat_ok=' + (st:'retreat_ok' - global_t) + ' eat_ok=' + (st:'eat_ok' - global_t));
    print('§bPearl: §r pstage=' + st:'pstage' + ' pfly=' + st:'pfly' + ' pmode=' + st:'pmode');
    print('§bWeb: §r wstage=' + st:'wstage' + ' mode=' + st:'wmode' + ' fails=' + st:'wfails' + ' web_ok=' + (st:'web_ok' - global_t));
    print('§bBuff: §r ostage=' + st:'ostage' + ' buff_ok=' + (st:'buff_ok' - global_t));
    print('§bTotem: §r rstage=' + st:'rstage' + ' rec_t=' + st:'rec_t');
    print('§bMending: §r stage=' + st:'mstage' + ' mend_ok=' + (st:'mend_ok' - global_t)
        + ' xp_bottles=' + count_xp_bottles(b) + ' used=' + st:'mused' + ' swapped=' + st:'mswap'
        + ' threshold=' + (global_mending_threshold * 100) + '%');
    print('    targets (slot -> durability): ' + str(st:'mplan') + ' parked (slot -> [inv, item]): ' + str(st:'mparked'));
    for(global_armor_slots,
        it = inventory_get(b, _);
        if(it != null,
            p = armor_pct(b, _);
            print('    armor slot ' + _ + ': ' + it:0 + ' mending=' + has_mending(it)
                + ' dmg=' + item_damage(it) + '/' + item_max_durability(it)
                + if(p == null, '', ' (' + round(p * 100) + '% left)')
                + if(p != null && p <= global_mending_threshold, ' §c<NEEDS MENDING§r', ''))
        )
    );
    print('§bInventory: §r sword=' + str(inventory_get(b, global_sword_slot - 1)) 
        + ' axe=' + str(inventory_get(b, global_axe_slot - 1))
        + ' apple=' + str(inventory_get(b, global_apple_slot - 1))
        + ' totem=' + str(inventory_get(b, global_totem_slot - 1))
        + ' potion=' + str(inventory_get(b, global_potion_slot - 1))
        + ' pearl=' + str(inventory_get(b, global_pearl_slot - 1))
        + ' water=' + str(inventory_get(b, global_water_slot - 1))
        + ' cobweb=' + str(inventory_get(b, global_cobweb_slot - 1))
        + ' xp_bottle=' + str(inventory_get(b, global_xp_bottle_slot - 1)))
);
