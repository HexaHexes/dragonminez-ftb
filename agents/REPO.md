# Repo rules - dragonminez-ftb

Repo-specific rules and notes. The org-wide `AGENTS.md` beside this file is
maintained in [`neoforge-mod-template`](https://github.com/HexaHexes/neoforge-mod-template)
and pulled in verbatim - **never hand-edit it.** Everything in this file is this
repo's own and is edited freely; keep it aligned with the org rules rather than
restating them.

**Repo:** `HexaHexes/dragonminez-ftb` - **Mod ID:** `dragonminez_ftb` - **Branch:** `forge-1.20.1` (the loader line; this is the default branch - no `main`)
**Platform:** Minecraft 1.20.1 / Forge 47.4.18 / JDK 17 toolchain (Gradle runs on 21) - **Jar:** `build/libs/dragonminez_ftb-forge-1.20.1-<version>.jar`

Protects FTB Chunks claims from DragonMine Z's ki terrain destruction and ki
damage (per-claim flag rules), and backs DragonMine Z's party system with FTB
Teams so membership is FTB Teams membership everywhere DMZ reads a party

**Scope policy (owner ruling)**
- **Every FTB Chunks feature lands in this repo** - claim rules (the
  protected-structure claim denial, this repo's issue #22), map and marker
  behaviour, team bridges, anything keyed off FTB Chunks' API. Sibling mods
  express their side as *data* - structure tags, datapacks - and reference
  this mod; they never implement FTB Chunks behaviour themselves. The tags
  from dragonminez-expandedworlds#23 are the worked example: membership
  lives in the tags, enforcement (this repo) reads them..

**Dependencies**
- Required: Minecraft 1.20.1, Forge 47.x, DragonMine Z 2.2+ (`maven.modrinth:dragonminez`), FTB Chunks 2001.3+ (`curse.maven:ftb-chunks-314906`), FTB Teams 2001.3+ (`curse.maven:ftb-teams-404468`). All three are mandatory in `mods.toml` - the mod cannot run without them - but the jar never embeds them (`compileOnly` only).
- No optional dependencies: there is no behaviour without the required set.

**Test:** `./gradlew runGameTestServer` - `SmokeGameTests` + `ClaimProtectionGameTests` + `PartyBridgeGameTests` (23 tests). `expectedTests = 23`
in `build.gradle` must match the `@GameTest` count across the gametest source set.
The run stages DMZ plus its three mandatory deps (geckolib, curios, terrablender)
and the FTB chain (ftbchunks, ftbteams, ftblibrary, architectury) - ftbchunks
hard-requires all three FTB-side jars, so they stage together or the FTB mods
refuse to load.

**Gotchas**
- DragonMine Z's terrain pipeline fires **no Forge event** when it swaps a block: the claim gate is a mixin into `MainGameRules$KiGriefGate.canGrief(BlockPos)` (class-literal target, `remap = false`, DMZ class, `required: true` - DMZ is mandatory so it is always present and the annotation processor can resolve it). Every DMZ terrain path (carve/eat/slice, sword cuts) funnels through that per-block check; quick-loot's separate `KiTerrainDestruction$Job` redirect must keep coexisting (different target, no injection conflict).
- DMZ's party system funnels through `PartySavedData` (eight instance methods) plus `PartyInstance`'s setters - the FTB Teams bridge write-throughs target exactly those, so any new DMZ storage call site needs the same treatment.
- The production jar is SRG-reobfuscated (`reobfJar`), so mixins carry a refmap (`dragonminez_ftb.refmap.json`) and `mixin.env.remapRefMap` properties in every run - the forge-line divergence from docs/mixin-rules.md's NeoForge-scoped no-refmap rule.
- Client-array mixins load nowhere in CI (gametests run a dedicated server): never
  `@Shadow` inherited Minecraft members, and launch `runClient` once before a release
  - full rules in `docs/mixin-rules.md`.
- FTB Teams/Chunks state persists at `run/world/ftbteams`; the `runGameTestServer`
  `doFirst` deletes it (stale parties break mock joins), and
  `GameTestServerFixes` drops the server-config file watch (the night-config
  autosave/reload race documented in neoforge-mod-template#116).
