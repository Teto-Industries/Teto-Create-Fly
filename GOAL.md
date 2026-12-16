# Teto Create Fly

Maintain `aeronautics/26.3` as Cumcraft’s long-lived integration branch. Backport isolated fixes in both directions. Preserve the `create` ID, namespaces and save formats; build full and server jars from the same commit.

## What counts as done

Players can build, pilot, crash, repair, save and recover the same machines as on the [references](docs/parity.md), solo and on a dedicated server. No loss, duplication, ghost blocks, stuck passengers or orphan bodies.

## Ownership and layout

- Create Fly: `src/main` for common code, `src/client` for rendering, Ponder and Flywheel. No hard Sable dependency or client types on dedicated servers.
- [Sable patch](ports/sable.patch): plots, transforms, collision, physics sync and persistence. Plot addresses are not physical positions.
- [Aeronautics patch](ports/aeronautics.patch): Simulated assembly, controls and docking; Aeronautics lift and propulsion; Offroad vehicles. The server owns motion and inventory; clients interpolate.
- [Integration tests](integration-tests/java) run only in the GameTest mod. Cumcraft owns deployment and the actual pack manifest.

## Development loop

Minecraft 26.3, Java 25, Loader 0.20.1, Fabric API 0.168.0+26.3 (build and release target). Use Bash in a separate checkout on `desktop`; follow [GPU and test rules](AGENTS.md). Review Minecraft’s EULA first: test tasks set acceptance. Start with empty run directories, never production.

| Command | Purpose |
|---|---|
| `scripts/dev prepare` | Fetch pinned ports in `.suite/` and verify both patches. |
| `scripts/dev build` | Build Create → Sable → Aeronautics bundle and compile integrated tests. |
| `scripts/dev create-server` / `scripts/dev server` | Standalone / integrated GameTests. |
| `scripts/dev client` | Client scenarios on a display. |
| `scripts/dev smoke` / `scripts/dev client-smoke` | Packaged dedicated server / client render loop. |
| `scripts/restart` / `scripts/restart churn` | Three JVMs / repeated cargo assembly. |
| `scripts/pair` | Two observers; optional modes: `ride`, `soak`, `fleet`, `fleet-soak`. |
| `python3 -m unittest discover -s tests` | Staging tests. |

Reproduce the smallest failure, fix its owner, then rerun focused, full and packaged checks. Inspect logs under `.suite/aeronautics/aeronautics/build/`; don’t refresh snapshots to hide mismatches.

Edit ports in `.suite/<name>`. Use `git add -N` there for new sources, then from the root export `git -C .suite/<name> -c diff.suppressBlankEmpty=true diff HEAD > ports/<name>.patch`. Review every hunk; exclude assets, binaries, generated runs and secrets. Save changes before moving stale checkouts aside and rerunning prepare.

## Current status

[Alpha 7 · `da6c3215`](docs/fixes.md#current-verification-snapshot): 46/46 standalone, 207/207 integrated, restart 3/3. RX 7700 XT suites passed on vanilla, Sodium/Voxy and Iris/Voxy before the final server review. The community VB-01 schematic passed import and powered takeoff from a held start, not a piloted mission.

## Release gates

1. Compare identical fixtures on pinned references, Create alone and the stack. Record build hashes, environment and state changes.
2. Soak production-sized moving factories, aircraft, trains and vehicles with two real clients. Check late join, unload, restart, tick and frame tails, memory and bandwidth.
3. Validate [Cumcraft profiles and rollback](docs/migration.md) with deployment configs and resources. Rehearse the current build on an independent world copy and prove the old restore before cutover.

## Sources and distribution

[Create Fly](https://github.com/ZurrTum/Create-Fly) and [bundled notices](licenses); [Sable port](https://github.com/LyXith/sable-port) and [PolyForm Shield terms](https://github.com/ryanhcode/sable/blob/main/LICENSE.md); [Aeronautics port](https://github.com/LyXith/create-aeronautics-fly) and [official terms](https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/main/LICENSE.md). The Simulated Team's code is MIT; the original assets are reserved. The maintainer confirmed clearance for the full stack in this private Teto repository only. Preserve the [asset notices](https://github.com/LyXith/create-aeronautics-fly/blob/943753a38209dde0f24eaeacc89240772d9e5581/LICENSE.md) and Shield terms. This does not authorize public distribution or deployment.

The prebuilt Rapier natives are not rebuilt by Gradle. The pinned Sable native archive matches the [upstream 2.0.0 tree](https://api.github.com/repos/ryanhcode/sable/git/trees/b7226222caf4eace63a708bdcd73ef36c971137d?recursive=1) (blob `bec86cf9cf784411b10ce468f05bd1a4912f2f21`, SHA-256 `427caa80b6b7d365703c3196b20aa29097ebf7fe5a61e20ed8c57b2a71ba0401` on desktop). This identifies the archive, not a reproducible build from the locked Rapier fork. This repository's root license does not relicense third-party work.
