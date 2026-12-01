# DragonMine Z: FTB Support

Protects your FTB Chunks claims from DragonMine Z's ki destruction and attacks,
and makes FTB Teams the team system behind DragonMine Z's parties.

## What it does

- **Claim protection.** Ki blasts and sword terrain cuts respect FTB Chunks
  claims: inside a claimed chunk, terrain only breaks when the claim's
  "explosions can damage terrain" flag allows it (FTB Chunks bypass holders
  excepted), and ki damage to players and mobs inside a claim follows the
  claim's flags. Unclaimed terrain behaves exactly as if this mod were absent.
- **FTB Teams as the party system.** DragonMine Z's party runs on FTB Teams
  instead of its native storage: your FTB party *is* your DMZ party, so quest
  sharing, the party HUD, friendly fire and raid brackets follow FTB Teams
  membership. DMZ's party UI keeps working - create, invite, kick and leave
  write through to FTB Teams.

## Dependencies

| | Mod | Why |
|---|---|---|
| Required | Minecraft | 1.20.1 |
| Required | Forge | 47.x - the loader line this mod ships on |
| Required | DragonMine Z | 2.2+ - the mod being integrated; the ki gate mixin and party seam target it |
| Required | FTB Chunks | 2001.3+ - claim lookup and the per-claim flags |
| Required | FTB Teams | 2001.3+ - the underlying team system (FTB Chunks hard-requires it too) |

All three integrations are mandatory: without them there is nothing to protect
or integrate, so the mod simply does not load (Forge reports the missing
dependency rather than crashing the game).

## In-game config editing

Mods built with this template can be edited in-game with
[Configured](https://www.curseforge.com/minecraft/mc-mods/configured) - install
it like any other mod; it adds no code to this one. Open the mod list, select a
mod, press Config, and change values directly: Configured writes through
Forge's config system, so a reload applies the new values without restarting
the game.

This repo pre-wires the config-screen background in
`src/main/templates/META-INF/mods.toml`
(`[modproperties.${mod_id}] configuredBackground`) - point it at any texture you
like. Note Configured only shows a menu for mods that actually register a
config: a mod with no registered settings has nothing to show.

## Using this template

This repository is a **template** for new NeoForge mods in this org. To start a
mod from it: create a new repository from this template (or copy the folder),
then work through the **rename checklist** below. Every step is mechanical.

### Rename checklist

The mod's identity is deliberately concentrated so a rename touches a handful of
known places. Search the repo for each of these before you start.

1. **`gradle.properties`**: set `mod_id`, `mod_name`, `mod_version`,
   `mod_group_id`, `mod_authors`, `mod_description`. This is the single source
   of truth: `build.gradle` reads these, and the `mods.toml`
   placeholders are filled from them at build time.
2. **`settings.gradle`**: set `rootProject.name` to the same value as `mod_id`.
3. **`build.gradle`**: `archivesName` reads `mod_id` plus the loader line
   (`loader_id` + `minecraft_version`), giving the org-standard jar name
   `<mod_id>-<loader>-<mc_version>-<version>.jar`. Leave it unless you want a
   jar name that differs from that formula.
4. **Default branch**: it must be the loader line, never `main` -
   `neoforge-1.21.1` when the template's line is right for you, or rename it
   to your line (`gh api -X POST repos/HexaHexes/<repo-name>/branches/<old>/rename -f
   new_name=<loader>-<mc_version>`) before the first PR. The branch rulesets
   track the default branch, so they follow the rename. (This repo ships
   `forge-1.20.1` - DragonMine Z has no 1.21.1 build.)
5. **Java package**: move `src/main/java/org/bitwisemadness/examplemod/` and
   `src/gametest/java/org/bitwisemadness/examplemod/` to your new
   `mod_group_id` path, and update the `package` declarations.
6. **`ExampleMod.MOD_ID`**: set the constant to the new `mod_id`. It is the
   value `@Mod` is annotated with, and it must match `mod_id` exactly.
7. **Mixins config**: rename `src/main/resources/examplemod.mixins.json` to
   `<mod_id>.mixins.json`, and set its `package` to your mixin package. On a
   forge line the config also carries `refmap` and `JAVA_17` (the production
   jar is SRG-reobfuscated; mixin-rules.md's no-refmap rule is NeoForge-scoped)
   and is registered by the `mixin { }` block plus the jar manifest's
   `MixinConfigs` entry in `build.gradle`.
   See [`docs/mixin-rules.md`](docs/mixin-rules.md) for the mixin rules:
   no inherited-member `@Shadow`s, and how to verify client mixins
   (CI never loads the `client` array).
8. **GameTest template structure**: this line's harness reads
   `<gameDir>/gameteststructures/<name>.snbt`, staged from
   `src/gametest/gameteststructures/` by `prepareGametestStructures`. The
   smoke test's `@GameTest(template = "empty")` resolves it.
9. **`agents/REPO.md`**: fill in the repo header (repo, mod id, loader line,
   jar name), the
   description, the dependencies, the test line and the gotchas. Do not edit
   `agents/AGENTS.md`: it is pulled verbatim from the template repo and only
   changes there.
10. **Publishing block in `build.gradle`**: set the GitHub Packages URL in the
    `publishing` block to this repository
    (`https://maven.pkg.github.com/HexaHexes/<repo-name>`); the artifactId and the
    pom metadata already read from `gradle.properties`.
11. **`NOTICE`**: replace `<project name>` with the mod name and add attribution
    for anything the mod reads through public APIs or includes. The file is
    mandatory and must never be deleted.

Search for leftovers before your first build:

```
examplemod
Example Mod
org.bitwisemadness.examplemod
```

All three should return nothing once the rename is complete.

## Credits

- Built on [Forge](https://mcforge.readthedocs.io/).
- Integrates [DragonMine Z](https://www.curseforge.com/minecraft/mc-mods/dragonminez)
  by Yuseix300 & ezShokkoh, [FTB Chunks](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks)
  and [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams) by the
  FTB Team through their public APIs.

## License

GNU Lesser General Public License v2.1 - see [`LICENSE`](LICENSE).
Copyright (c) 2026 Bitwise Madness.

## AI disclosure

Parts of this project were written with the assistance of AI coding tools.
AI-assisted code, data and documentation ship only after human review by the
maintainers.
