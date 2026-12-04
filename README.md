# DragonMine Z: FTB Support

DragonMine Z: FTB Support ties DragonMine Z into the FTB mods your pack
already runs. Ki blasts and sword cuts stop at claim boundaries the way
explosions do, ki duels follow your claim's PvP rule, and DragonMine Z's
parties become FTB Teams parties - so the team you see on FTB's screens is
the party your quests, HUD and raids actually work with.

Claims come first. Inside a claimed chunk, terrain only breaks when the
owning team's own settings allow it: a "Ki Griefing" toggle in the FTB
Teams team settings decides whether ki may tear up that team's claims,
independently of FTB Chunks' explosion flag - a base that welcomes TNT can
still forbid ki, and the reverse works too. Ki damage to players inside a
claim follows the claim's PvP flag, and mobs can only be ki-farmed by the
claim's own members and allies. Unclaimed land behaves exactly as if this
mod weren't installed, and anyone holding FTB Chunks' bypass permission
walks straight through.

Parties become shared. Creating, inviting to, kicking from or leaving a
party through DragonMine Z's own party screen writes straight through to
FTB Teams - there is no second party system to keep in step. Quest sharing,
the party HUD, friendly-fire rules and raid brackets all read the same FTB
Teams membership, and parties that already existed in DragonMine Z's own
storage are imported the first time the server starts, keeping their
original ids so raids and tournaments still recognise them.

The mod is server-authoritative: players do not need it installed to join
or to receive any of the gameplay. A server running DragonMine Z: FTB
Support applies claim protection, serves party membership and imports old
parties for everyone connected, and nothing in the mod renders on a client
or asks one to install it.

## What it does

- **Ki respects claims.** Terrain inside a claimed chunk breaks only while
  the team's Ki Griefing setting allows it, for everyone including the
  team's own members; the FTB Chunks bypass permission is the admin escape
  hatch, and unclaimed terrain keeps DragonMine Z's own rules.
- **Ki damage follows the claim too.** Hitting a player inside a claim
  obeys that claim's PvP flag; mobs inside a claim can be damaged only by
  the claim's members and their allies.
- **One party system.** DragonMine Z's party operations write through to
  FTB Teams, so membership, quests, the HUD, friendly fire and raid
  brackets all see one and the same team - including parties imported from
  DragonMine Z's previous storage, id for id.
- **Both halves are switchable.** Server config turns claim protection and
  the party bridge off independently, restoring DragonMine Z's shipped
  behaviour exactly.

## Settings

Every value below is server config, so the person running the server owns
them; with [Configured](https://www.curseforge.com/minecraft/mc-mods/configured)
installed they can be edited in-game from the mod list without restarting.

Claim protection lives in `dragonminez_ftb-server.toml`:

| Key | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch for claim protection; off = ki behaves exactly as DragonMine Z does without this mod |
| `protectTerrain` | `true` | Ki blasts and sword cuts follow the claim rules above |
| `protectEntities` | `true` | Ki damage to players and mobs inside claims follows the claim rules above |

The party bridge lives in `dragonminez_ftb-party-server.toml`:

| Key | Default | What it does |
|---|---|---|
| `bridgeParties` | `true` | DragonMine Z's parties use FTB Teams as their storage; off = DragonMine Z's native party storage behaves as shipped |
| `migrateNativeParties` | `true` | Import existing DragonMine Z parties into FTB Teams once at startup, keeping their ids; already-imported parties are skipped |

## Team settings

Two toggles belong to the team, not the server, and appear in the FTB
Teams team-settings screen:

| Setting | Default | What it does |
|---|---|---|
| Allow Ki Griefing Actions (in the FTB Chunks section) | off | Whether ki blasts may damage terrain in that team's claimed chunks - independent of the claim's explosion flag, so TNT and creeper damage keeps following that flag |
| Allow PvP Combat (FTB Chunks' own flag) | off | Whether players can fight in that team's claims - DragonMine Z's party-PvP toggle reads and writes this same flag |

## Dependencies

The mod runs only beside its integration targets, so all of them are
required - without DragonMine Z there is nothing to protect, and without
FTB Chunks and FTB Teams there are no claims or teams to consult:

| | Mod | Why |
|---|---|---|
| Required | Minecraft | 1.20.1 |
| Required | Forge | 47.x - the loader line this mod ships on |
| Required | [DragonMine Z](https://www.curseforge.com/minecraft/mc-mods/dragonminez) | 2.2+ - the mod being integrated |
| Required | [FTB Chunks](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks) | 2001.3+ - claim lookup and the claim flags |
| Required | [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams) | 2001.3+ - the underlying team system |

Forge reports any missing dependency cleanly instead of crashing.

## Credits

- Built on [Forge](https://mcforge.readthedocs.io/).
- Integrates [DragonMine Z](https://www.curseforge.com/minecraft/mc-mods/dragonminez)
  by Yuseix300 & ezShokkoh, [FTB Chunks](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks)
  and [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams) by the
  FTB Team through their public APIs.
- This mod embeds no third-party assets, textures, models or code.

## License

GNU Lesser General Public License v2.1 - see [`LICENSE`](LICENSE).
Copyright (c) 2026 Bitwise Madness.

## AI disclosure

Parts of this project were written with the assistance of AI coding tools.
AI-assisted code, data and documentation ship only after human review by the
maintainers.
