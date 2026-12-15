# Teto Create Fly

This is the long-lived Teto-Industries fork, not a feature branch to merge wholesale into Create Fly. Maintain `aeronautics/26.3` as the integration line. Start at Cumcraft `4d0655d0` (including cart tracking, experimental minecart and deployer fixes). Backport isolated fixes in both directions. Keep unrelated upstream changes out of physics fixes.

## What counts as done

A Cumcraft player can build, control, crash, repair, save and recover the same machines as in Create and Create Aeronautics, alone and on a dedicated server. No item loss, duplication, ghost blocks, stuck passengers or orphan physics bodies. Compare mechanics, not just registries. A successful build, a menu and intact Ponder NBT do not prove gameplay parity.

Target: Minecraft 26.3, Java 25, Fabric Loader 0.20.1, Fabric API 0.168.0+26.3. Production inputs come from `/Users/sleroq/develop/cumcraft` (initial manifest revision `2c7984e9`), not a guessed list of mods. Keep the existing `create` ID, namespaces, save formats and separate full and server artifacts. Release the two from the same commit.

## Ownership

- Root Gradle project: Create Fly. Common logic lives in `src/main`, rendering, Ponder and Flywheel in `src/client`. Never load client types on dedicated servers. Do not introduce a hard dependency on Sable here.
- `ports/sable.patch`: moving plots, coordinate transforms, collision, physics synchronization and persistence. The port carries prebuilt Rapier natives; building the Java jar does not rebuild or certify those binaries.
- `ports/aeronautics.patch`: Simulated assembly, controls, connectors and Create interactions; Aeronautics propulsion and lift; Offroad ground vehicles. Use the actual fork's arm, inventory and kinetic contracts. Server owns movement and inventory; clients interpolate. A plot position addresses a block, not necessarily its location for reach, sound, rendering or forces.
- `scripts/dev` pins the port repositories and builds them sequentially against local artifacts. Only the deltas are versioned here. `.suite/` is disposable **after saving changes**. The upstream `libs/` binaries are not inputs. `build4In1Jar` is a historical name: it nests Simulated and Offroad in Aeronautics, not Sable. Use either that bundle plus Sable or four individual jars, never both. Cumcraft staging uses individual jars.
- `integration-tests/java` is compiled into the Fabric GameTest mod only. Keep regressions here or in the owning port. `scripts/cumcraft.py` assembles an isolated mod directory; the Cumcraft repo owns actual deployment.

## Development loop

Run on `desktop` over SSH, in a separate checkout. The host's login shell is Nu; invoke Bash explicitly. Review Minecraft's EULA before running: the port's test tasks set the acceptance flag. Start from an empty run directory for clean-world results. Don't point test launchers at production.

```bash
scripts/dev prepare
scripts/dev build
scripts/dev smoke                       # packaged dedicated server + Create server jar
scripts/restart                         # three JVMs: assemble, disassemble, verify
scripts/restart churn                   # 300 cargo round trips; timings exclude TPS limiter
scripts/pair                            # two observers, plot growth, range crossing, 100 sampled ticks
scripts/pair soak                       # 2 min warmup, 5 min of two-chunk edits
scripts/pair ride                       # two seats, one pilot, throttle-controlled climb and descent
scripts/pair fleet                      # two waves of ten winged aircraft plus the edits
scripts/pair fleet-soak                 # 140 waves including warmup
scripts/dev create-server               # standalone Fly, no external checkouts required
scripts/dev server                      # shared Fly cases + integrated GameTests and Ponder
scripts/dev client-smoke                # packaged render loop, needs a display
scripts/dev client                      # client scenarios, including belt multiplayer
python3 -m unittest discover -s tests
```

Run a focused scenario with `scripts/dev server -PponderGameTestFilter=aeronautics-gametest:teto_game_tests_glued_barrel_and_shaft_survive_relocation`. Verify the log shows the expected number of completed tests. For hangs, use an outer `timeout`, preserve crash reports and collect `jcmd <pid> Thread.print`. Look under `.suite/aeronautics/aeronautics/build/{run,production-smoke}`. Do not regenerate snapshots to hide mismatches. Reproduce the smallest failure, compare the pinned reference, fix the owning layer, rerun focused and full tests, then verify the packaged artifacts.

For upstream edits, work inside `.suite/<name>` and export `git -C .suite/<name> -c diff.suppressBlankEmpty=true diff HEAD > ports/<name>.patch` before the next build. Use `git add -N` for new source files first. Review every hunk. Never include third-party assets, binaries, generated runs or credentials. If pins or patches change, move stale checkouts aside and run `prepare` again.

## Desktop handoff — first integration

The isolated working copy is `desktop:~/develop/teto-aero`. Sync changes before testing. `scripts/dev prepare` rejects stale external edits, so sync the changed upstream files too or make fresh checkouts. On the NixOS host, for a software-rendered test without a desktop session:

```bash
nix-shell -p xvfb-run libglvnd vulkan-loader mesa
export LD_LIBRARY_PATH="$(nix-build --no-out-link '<nixpkgs>' -A libglvnd)/lib:$(nix-build --no-out-link '<nixpkgs>' -A vulkan-loader)/lib:/run/opengl-driver/lib"
export LIBGL_ALWAYS_SOFTWARE=1 ALSOFT_DRIVERS=null
timeout 420 xvfb-run -a bash scripts/dev client-smoke
```

- Packaged minimal server and client reached their success markers. The focused glued shaft + barrel test passed, including slot 7 preservation. It teleports the body; it doesn't demonstrate flight or persistence.
- `test2.log` passed all 77 server tests. Repeats showed intermittent tick-zero fixture mismatches: `simulated:ponder/auger_shaft/extracting` (oak planks → air) and `aeronautics:ponder/airpressure/vent` (plain → window). Investigate placement/tick order before accepting new overrides.
- `gameclient3.log`: the rendered-client stationary slope case moved uphill by 0.025 blocks over 20 ticks (limit 0.02). Compare server and client motion rather than relaxing that assertion. Not all multiplayer scenarios ran.
- `stage2` used 38 top-level server mods from the manifest plus replacements, not the live server configuration. Startup and restart reached the smoke marker with VMP optimized entity tracking off. REI still logged brewing display errors. Inspect `pack2.log` and `restart2.log`. This was a **new** world, not a save migration.
- Still required: run the reference instances, compare real flight, handling and crashes, resolve the Voxy profile, exercise all pack clients, and rehearse a copied-world upgrade. Do not treat this branch as release-ready.

## Alignment checkpoint — after first integration

Use `desktop:~/develop/teto-align` for this revision. The old `teto-aero` checkout only has the earlier client fixture fixes. Compare with [the fix list](docs/fixes.md). Neither advertised version has been bumped: this is a partial backport of Create 6.0.10 and Aeronautics 1.3.3 behavior.

- `finalSolo.log`: 8/8 required tests including seven shared Fly cases. `dock.log` and `finalSuite.log`: 87/87 each. No new Ponder overrides; the historical intermittent mismatches are not proven resolved.
- `clipRed.log` reproduced the clipboard crash. `clipGreen.log` passed the rendered suite including singleplayer and dedicated belts. The slope test inherited the walk-off velocity; an absolute teleport now gives zero drift with unchanged limits. The software renderer still reports narrator and anisotropic setting errors.

## Reference, restart and migration checkpoint

- After explicit EULA approval, both official NeoForge servers ran on loopback and shut down. All 216 installed-file checks passed. See `desktop:~/develop/teto-references/comparison.txt` and [reference observations](docs/parity.md#reference-observations). Motor reversal matched. Scheduled drops at the same altitude matched within 0.000001 blocks. The comparison exposed missing stress costs: `stressGreen.log` passed 96/96 and the packaged retest restored 1,024 SU. Repeat Create alone on 21.1.247.
- Use `desktop:~/develop/teto-flight` for this revision. `solo10.log`: 10/10; `suite95.log`: 95/95. `trackGreen.log`: rendered client and 97/97 integrated tests. The stable-plot regression failed before the patch (`teto-join/trackRed.log`). `air3.log` reproduced early drill mining; `atomic1.log` through `atomic5.log` passed 94/94 after deferring snapshot placement. `modsClient2.log` passed the rendered suite, including shared keys, with zero stationary drift. The narrator and anisotropic option diagnostics persist.
- `scripts/restart` runs three fresh JVMs against one disposable save. `swivelRestart.log` passed assembly, gravity and collision, swivel plate identity and connection, cargo and glue, disassembly and no remaining bodies. `twoBodies.log` also passed a moving swivel parent and plate across both restarts. A moving parent with a terrain plate still needs a restart test. `scripts/restart churn` passed 300 round trips with ten simultaneous bodies both before and after the guard fix. Post-fix batch p95 tick work: 11.84 / 5.71 / 3.13 ms; max 77.20 ms. No connected players; this does not establish multiplayer performance.
- The 38-mod staging server started and restarted without REI display failures. Six staging unit tests passed. `smoke/qa-trials.log` passed packaged low, DH with the verified Complementary zip, and opt-in shaderless Voxy. The clients logged offline account, Realms and missing narrator errors. This verifies startup, not visual quality or multiplayer. See [migration rehearsal](docs/migration.md#offline-rehearsal) for the independent old-stack and upgraded saves. No production files were changed.
- `release98.log` and `repeat98.log` passed 98/98; `release10.log` passed 10/10. `kinSuite.log` passed all three restart phases. `kinRender.log` passed the rendered suite. `kinPair.log` verified simultaneous observers, one joining late, and both seeing the same locked assembly, edits, targeting and disassembly. `teto-road/{nA,nB,fA,fB,fFix1,fFix2}/log` records the [vehicle correction](docs/fixes.md). A warmed vertical −256 RPM motor and andesite propeller assembled at Y=120 reached center Y=125.029, 127.608, 120.904 after 10, 30 and 60 stepped ticks on both servers (`teto-references/warmrig.KwFR8tPD` and `teto-flight/flyfix.EgDxUoiT`).
- `multiChunk.log`: both rendered observers saw a 17-block platform extend to the second plot chunk. At 512 blocks the late observer lost the body. The other saw the second chunk change while alone; the returning observer got the new barrel and matching UUID. Both verified restoration.
- `toolRed.log` reproduced three shared toolbox crashes. `toolGreen.log` passed standalone 13/13 and `toolAll.log` integrated 101/101 after the #397 backport.
- `soak1.log` (before the toolbox change): locked two-chunk plot, two observers, two edits/tick. After 2,400 warmup ticks, 6,000 ticks in 300 s, server callback work p50/95/99 1.327/1.594/1.825 ms, max 56.124 ms, one over 50 ms, 1,091 chunks at each checkpoint. Approximate aggregate outbound TCP payload 21,894 B/s including unrelated traffic. `pair-run.6nHbLsTD/server.jfr` sampled 275 s; chunk serialization led allocation pressure (42%), post-GC heap 283 → 265 MB. This run checked the server and restored terrain, not intermediate client delivery. No native retention or production throughput claim.
- After independent review, `pairBurst.log` checks intermediate client states too. In 20 warmup plus 100 sampled ticks, the two clients saw 67 and 119 matching transitions across both chunks and the final state before disassembly. Client ticks may coalesce updates. The longer run failed this tick-based check: `soakDiag.log` showed one client sampling only iron. The packet probe now reads local state immediately after each applied plot chunk instead.
- `packetBurst.log` and `packetSoak.log`: each observer verified all 120 and 8,400 alternating changes per chunk respectively, including warmup. The long sample held 20 TPS with callback work p50/95/99 1.379/1.833/2.254 ms, max 56.977 ms, one over 50 ms, 22,787 B/s aggregate outbound and 1,091 chunks. Both targeted the restored barrel. This was a stationary locked body, not a piloted machine.
- `anchor2.log` passed the three restart phases with five bodies. A hanging swivel remained supported at the terrain pivot before and after reload, then detached without a leftover plate. The initial fixture put the pivot one block above the bearing; both share the same world block in different coordinate spaces.
- In disposable worlds load [flight](integration-tests/reference/flight) or [offroad](integration-tests/reference/offroad) like the airflow fixture. Run `function teto:flight/start` or `function teto:offroad/controls/start`, then `data get storage teto:flight` after 510 ticks or `data get storage teto:offroad` after 160. Run the respective `compare.py official.log fabric.log`. Desktop evidence: `teto-wings/{ref,fab}{1,2}.log` and `teto-road/{n,f}Lever{1,2}/log`. All 27 wing samples matched Aeronautics 1.3.3; turning and braking differed by <0.000017 blocks and <0.000004°. These are scripted controls, not piloted flight.
- `ctrlRed.log` reproduced remote steering, nonfinite angle and throttle 16. `releaseRed.log` reproduced competing releases and a wheel stranded by a reach-only check. `releaseGreen.log` passed 103/103. `peak1.log` passed two rendered players, +45°/12 then −45°/3 on the locked plot and 20 independent aircraft per observer. Each UUID must match the server, with peak altitude within one block and peak positive roll within 5°.
- `ride1.log`: two rendered clients rode separate Create seats. The pilot’s throttle powered two gearshifts; both propellers reached −256 RPM before unlock. Both clients observed the riders above Y=165. The pilot cut power in flight; both drives returned to +256 RPM. The lever peaked at Y=171.699 then descended to 170.433. This is a Fabric control check, not a paired reference trajectory or a landing test.
- `fleetSoak1.log`: both observers matched all 1,400 aircraft UUIDs in 140 waves and 8,400 changes per edited chunk. Largest peak errors: 0.960 blocks and 0.820°. The measured five minutes held 20 TPS, p50/95/99 1.851/3.728/9.703 ms, max 59.933 ms, one over 50 ms, 83,489 B/s aggregate outbound and 1,091 chunks. Aircraft flew without riders in this run. The 165 s `pair-run.ybPh3wEz/fleet.jfr` sample had 8,519 allocation samples, led by AABB.move (37.96%). Post-GC heap rose from 313.9 to 348.7 MB; the follow-up below isolates three Java retaining paths.
- `vmpTrial.log` with the managed VMP file reproduced the injection crash before and reached startup after. That trial also logged an account-service public key failure. `vmpStage.log` passed strict `scripts/stage-server` fresh boot and restart with 38 mods, no staging override. VMP itself disables only optimized entity tracking while Sable is installed.
- Fleet retention: compare `c455b52d` (`memBaseline.log`, `pair-run.251OtVNU`) with `ee6b3baf` (`memAfter.log`, `pair-run.JwQW8UWH`). Run `scripts/pair fleet-soak`, sample `jcmd PID GC.class_histogram` on the server and PairFirst at 40, 170, 320, 520, 820, 1,150 and 1,340 launches. First to last live object bytes: server 261.34 → 348.78 MB before vs 259.38 → 259.64 MB after; client 358.77 → 405.71 MB vs 356.92 → 356.27 MB. All seven corrected samples held 14 server plot holders, 20 client propellers and 2 avatar render states. See [retaining paths](docs/fixes.md). Neither diagnostic run passed flight tolerances under intrusive collection; do not use them to claim timing or flight parity. `memGreen.log` passed short fleet with both observers and zero stale chunks, globals or retained test states.
- Dirty plot broadcasts: `snapRed.log` counted 480 full snapshots for 240 edits. After `9a9031f1`, `snapRide.log` counted 240 with both clients observing 120 changes per chunk and completing the two-rider throttle reversal. `snapServer.log` passed 111/111; `memGlueGreen.log` passed all three restart phases. Earlier `memRestart{,2}.log` assembled only the barrel before checking cargo; `36085329` waits for entity ticking and checks glue before moving anything.
- `snapSoak.log` at `7d54e61d` (no histogram probes): 16,800 snapshots, both observers 8,400/8,400 edits per chunk and 1,400/1,400 flights, max height/roll errors 0.994 blocks/0.814°, no stale globals or plot chunks, unsubmitted states collected. Five minutes at 20 TPS, p50/95/99 callback work 1.681/2.703/7.938 ms, max 56.232 ms, one over 50 ms, 84,578 B/s outbound. This does not establish a general TPS or bandwidth gain. Keep flight stability open: `memClean.log` before snapshot reuse missed the one-block bound by up to 0.491 blocks even without heap probes, and `snapGreen.log` after reuse by 0.066. In `peakNative.log` both received the exact peak at tick 6009, but abrupt removal cut off PairLate at 6007.33 (1.094 blocks low). `d65ed4a0` adds a separate four-tick locked control: `JAVA_TOOL_OPTIONS=-Dteto.holdPeak=true scripts/pair fleet-soak`. With Sodium 0.9.4 and Voxy 0.2.21-beta, `voxyMemLong.log` passed 1,400/1,400 flights and 8,400/8,400 changes per observer, 0.000016 blocks and 0.817° max errors. 20 TPS, p95 2.754 ms, max 87.183 ms, one over 50 ms. JVM native tracking excludes third-party native allocations. Neither the original tolerance nor gameplay interpolation changed.
- Performance review: profile sparse dirty updates and plot-local light caching next. Preserve initial sync, light propagation, transient block-entity effects and recovery. Verify native section lifetimes, empty render bounds, modded packet mutation and integrated LAN. `SubLevelTicketLoadingSystem` already drops active and UUID tickets on permanent removal; audit the unload pointer lookup separately.
- Next: finish the [version audit](docs/parity.md#shared-create-target), compare piloted trajectories, exercise crash recovery, profile native memory and validate production pack gameplay. Keep release gates closed.

## Alpha 2 gameplay regressions

Desktop `~/develop/teto-issue6`, isolated from the concurrent retention work. Integrated `786a0207`: 111/111 required server tests and the rendered client suite passed (`mergedServer.log`, `mergedClient.log`). [Issue #6](https://github.com/bobqianic/create-aeronautics-fabric/issues/6) led to the focused before/after cases in [the ledger](docs/fixes.md). See `cardRed/Green`, `navRed/Green`, `navRenderRed/Green`, `propRed/Green`, `wheelRed2/Green`, `typeRed/Green`, `plungeRed/Green`, `rotRed3/Green2` and `rxWaitRed/rxWait` logs. The corrected rotor fixture waits for terrain and compares actual blade pixels. An earlier screenshot showed only sky on both builds. A dead rotor and invisible sails are reproduced, but not the reporter’s crash. Do not equate the tire air-gap test with every floating wheel report, or the slope check with riding a moving deck. Check cross-plot wireless range transitions, held typewriter binding, sail placement with the reported pack, and gyro and borehead visuals separately.

## Combined integration checkpoint — 5c838808

Desktop `~/develop/teto-final`: clean port apply and build, 13/13 standalone and 123/123 integrated server tests. All 12 client scenarios passed on the RX 7700 XT under vanilla, Sodium/Voxy and Iris/Complementary with Euphoria, including the unchanged rotor pixel check. Two observers verified incremental edits, terrain meshes, lighting, seated flight and 20/20 fleet flights each. The 1,154-block lit flight held 20 TPS with no full resends over 100 sampled ticks. Restart light: 14 → 0 → 14.

The current 39-mod Cumcraft stage booted twice without errors after the REI 26.3.825 workaround. Farmer’s Delight 3.6.31 fixed its own display issue. See [measurements and fixes](docs/fixes.md#combined-verification). Short test runs are not a production soak or a saved-world upgrade.

## Release gates

[Behavior matrix and reference builds](docs/parity.md) · [Cumcraft staging, migration and rollback](docs/migration.md)

1. Run the same fixtures on the reference and candidate; record hashes, environment, inputs, state transitions and exceptions. Investigate differences rather than assuming either implementation is correct. Keep observations separate from expected behavior.
2. Verify Create alone, then Sable, then the suite. Cover physical aircraft and ground vehicles, mounted machinery, two real clients, late join, chunk unload and full restart. Check worst-case tick time, memory and frame times over repeated assembly cycles.
3. Test the dedicated Cumcraft pack and each client profile (`low`, `dh-opengl`, `voxy-opengl`) with actual configs and resources. Target [Voxy 0.2.20-beta with Sodium 0.9.3-beta.1 and Iris 1.11.7 via `--voxy-with-iris`](docs/migration.md#compatibility-gates). Use a new build: Alpha 3 crashes on placement previews and can disconnect on plot growth with Sodium. Do not bypass Fabric's compatibility checks.
4. Rehearse on an independent offline copy of the old world. Verify the old snapshot restores. Never in-place downgrade a modified save. No automatic deployment from this repo.

## Sources and distribution

[Create Fly](https://github.com/ZurrTum/Create-Fly) and [bundled notices](licenses); [Sable port](https://github.com/LyXith/sable-port) and [PolyForm Shield terms](https://github.com/ryanhcode/sable/blob/main/LICENSE.md); [Aeronautics port](https://github.com/LyXith/create-aeronautics-fly) and [official terms](https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/main/LICENSE.md). The Simulated Team's code is MIT; the original assets are reserved. The maintainer confirmed clearance for the full stack in this private Teto repository only. Preserve the [asset notices](https://github.com/LyXith/create-aeronautics-fly/blob/943753a38209dde0f24eaeacc89240772d9e5581/LICENSE.md) and Shield terms. This does not authorize public distribution or deployment. The pinned Sable native archive matches the [upstream 2.0.0 tree](https://api.github.com/repos/ryanhcode/sable/git/trees/b7226222caf4eace63a708bdcd73ef36c971137d?recursive=1) (blob `bec86cf9cf784411b10ce468f05bd1a4912f2f21`, SHA-256 `427caa80b6b7d365703c3196b20aa29097ebf7fe5a61e20ed8c57b2a71ba0401` on desktop). This identifies the archive, not a reproducible build from the locked Rapier fork. This repository's root license does not relicense third-party work.
