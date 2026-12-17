# Teto Create Fly

Maintain Teto Create Fly for Fabric 26.3 on `aeronautics/26.3` as Cumcraft’s long-lived integration branch. Backport isolated fixes both ways.
Preserve `create`, namespaces and saves. Build regular and server jars from the same commit.

## Done means playable parity
Players can build, automate, pilot, crash, repair, save and recover the same machines as on the [references](docs/parity.md), solo and on a dedicated server.
No lost or duplicated items, ghost blocks, stuck passengers, orphan bodies or broken links. Record known differences; compilation is not parity.

## Owners
- Create Fly: `src/main` common; `src/client` rendering, Ponder and Flywheel. No hard Sable dependency or client classes on dedicated servers.
- [Sable](ports/sable.patch): plots, transforms, collision, physics sync and persistence. Plot addresses are not physical positions.
- [Suite](ports/aeronautics.patch): Simulated assembly, controls and docking; Aeronautics lift/propulsion; Offroad vehicles. Server owns motion/inventory; clients interpolate.
- [Integration tests](integration-tests/java) stay in the GameTest mod. Cumcraft owns the manifest and deployment.

## Work and verify
Minecraft 26.3, Java 25, Loader 0.20.1, Fabric API 0.168.0+26.3. Follow [AGENTS.md](AGENTS.md).
Use Bash on `desktop` in a separate checkout with empty run dirs. Review the EULA before tasks accepting it. Never test in production.
Run `scripts/dev prepare` then `scripts/dev build`. Reproduce, fix the owner, add a regression and record paired evidence in [fixes](docs/fixes.md).
Edit ports in `.suite/<name>`; mark new sources with `git add -N` there. From root export:
`git -C .suite/<name> -c diff.suppressBlankEmpty=true diff HEAD > ports/<name>.patch`
Review hunks; no assets, binaries, generated runs or secrets. Preserve work before replacing stale checkouts.

## Cumcraft release gates — all required
1. Compare identical fixtures on pinned references, Create alone and the stack. Record hashes, environment and state changes.
2. Run `scripts/dev` modes `create-server`, `server`, `client`, `smoke`, `client-smoke`; `scripts/restart` including churn; `python3 -m unittest discover -s tests`.
3. Run `scripts/pair` and soak production-scale moving factories, aircraft, trains and vehicles with two real clients. Check rejoin, unload, restart, tick/frame tails, memory and bandwidth.
4. Follow [migration](docs/migration.md): actual configs/resources, matched standalone jars, server and every client profile. Prefer a new world.
5. Freeze and checksum the full deployment; prove the old restore and rehearse the candidate on an independent copy. Compare player data, inventories, machines and rail graphs after restart.
6. Stop on discrepancies. Promote only after approval and isolated smoke checks. Roll back the complete matching snapshot, never downgrade a modified save.

## Sources and credits
Members of the upstream teams have cleared our porting and bug-fix work. Thanks to the teams behind:
- [Create](https://github.com/Creators-of-Create/Create), [Create Fly](https://github.com/ZurrTum/Create-Fly), Flywheel, Vanillin and Ponder ([bundled notices](licenses)).
- [Sable](https://github.com/ryanhcode/sable) and [LyXith’s Fabric port](https://github.com/LyXith/sable-port) ([PolyForm Shield](https://github.com/ryanhcode/sable/blob/main/LICENSE.md)).
- [Simulated, Aeronautics and Offroad](https://github.com/Creators-of-Aeronautics/Simulated-Project) and [LyXith’s Fabric port](https://github.com/LyXith/create-aeronautics-fly) ([code and asset notices](https://github.com/LyXith/create-aeronautics-fly/blob/943753a38209dde0f24eaeacc89240772d9e5581/LICENSE.md)).

The prebuilt Rapier natives are not rebuilt by Gradle. The pinned Sable native archive matches the [upstream 2.0.0 tree](https://api.github.com/repos/ryanhcode/sable/git/trees/b7226222caf4eace63a708bdcd73ef36c971137d?recursive=1) (blob `bec86cf9cf784411b10ce468f05bd1a4912f2f21`, SHA-256 `427caa80b6b7d365703c3196b20aa29097ebf7fe5a61e20ed8c57b2a71ba0401` on desktop). This identifies the archive, not a reproducible build from the locked Rapier fork.
