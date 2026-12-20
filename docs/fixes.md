# Fixes and upstream status

## Current verification snapshot

### Alpha 9 · portable engine heat overlay

Simulated · Teto `933f9c1c` against `1581ef0c`. Extract `PortableEngineRenderer` and `SimRenderTypes` from `ports/aeronautics.patch` for LyXith/create-aeronautics-fly `943753a3`. No matching upstream PR found or submitted. All 16 blockstates and casing models match Simulated 1.3.3. Its renderer draws cutout parts and translucent heat on the same faces. Default partial layers let idle pixels win. Splitting passes alone still lost the glow at 14.6 blocks under Iris; the translucent decal now uses Minecraft’s view-space layering. No Sable or asset change.

RX 7700 XT, headless sway, OpenGL. The red pair (terrain and assembled plot) had **0/714** hot slot pixels on the first vanilla, low and DH runs and **363/714** on Voxy (175 terrain, 188 plot). A repeat vanilla baseline hit 714: the failure was intermittent. `PortableEngineClientGameTest` checks idle → running → idle and a distant row of all dyes. Final counts were **0 → 714 → 0** and **32/32** lit engines on each profile. Vanilla and low used Flywheel indirect. Voxy/Iris 1.11.7 and DH/Iris 1.12.3 used Complementary Reimagined r5.10.1 + Euphoria 1.11.7. Separate captures followed a scripted rising, turning plot. Focused clients, not the full manifest. Build passed; server GameTests **46/46** standalone and **243/243** integrated. Screenshots, counts and logs: `desktop:~/develop/teto-engine-933f9c1c/`.

### Wave 6B · offline restore

[Snapshot `8d8056e2`](migration.md#offline-rehearsal-and-cutover), 2026-12-18. Cumcraft `3.2` → Teto `ed8be0e8`, same Wave 5 manifest. No confirmed Create, Sable or suite migration defect; no port patch or upstream PR. The final replay retained 270 Create block entities, all compared cargo and both Create data files. New default fields: `ConnectedToExtraKinetics=false` on 141 blocks and `Boiler.SimVents=0` on nine tanks. Belt positions, timers, kinetic refresh flags, pump state and packager summary changed during ticks.

- **Old restore:** 38 WARN, 280 ERROR, no FATAL. REI failed to display 279 brewing recipes; DH could not contact Modrinth offline. Lithium disabled FerriteCore’s detector mixin. Manifest-only BlueMap lacked `cumcraft:create_mesh`. Cumcraft supplies `cumcraft-create-meshes.jar` outside `mods.json` via `nix/server.nix`. Adding it and disabling DH updates on the old control restart removed those two diagnostics, not the 279 REI errors. Use the same staging adjustments on the candidate.
- **Final candidate:** 37/38 WARN, zero ERROR/FATAL. Both boots: missing recommended Mod Menu, udev and 11 refmaps; optional Starlight/ScalableLux, DiagonalBlocks, Serene Seasons and client-only `ContraptionColliderClient` lookups; Carpet climate accessor conflicts with Architectury and Lithostitched; Sable’s VMP tracking opt-out; Servux locales, DH GC advice, EasyAuth secure-profile advice, isolated network discovery/hardware address and BlueMap version checks, VSS disk-priority fallback under C2ME. First boot also logged three absent suite client configs at INFO. JVM native access, deprecated Unsafe and MineSkin key notices appeared on stderr.
- **VSS 0.24.0:** restart logged one `minecraft:chain` block palette warning during LOD backfill. The old control restart reproduced it. In the source, 2,363 sections in 1,789 chunks still used that key at DataVersion 4325. All those compressed chunk payloads matched after migration. None contained Create block entities. This is a VSS compatibility issue, not a clean LOD validation or evidence of terrain loss. No save rewrite or warning suppression.
- **Extended candidate trial:** 37/75 WARN, zero ERROR/FATAL. Nine BlueMap threads finished the configured map (67,503 tile files). Restart logged a 2,132 ms backlog and 21 VSS palette warnings with 1,224 suppressed. The extra factory load moved three salmon from entity slot 840 to 841/872 in `r.0.-1.mca`; all UUIDs accounted for. The final independent replay passed the unchanged slot checker.

### Wave 6 · chain conveyor reversal

Create Fly · `49fd8545` (`ChainConveyorBlockEntity` and `ChainFrogportTests`). On `7013c281`, `reversingChainSwapsBothParcels` failed after nine idle ticks, +64 RPM on tick 10 and −64 on lazy tick 11. The shape refresh consumed the reversal. Tracking parcel direction separately exposed a second failure at +64 on tick 12: a parcel arriving after the receiver tick still skipped its next flip. Only flag transfers to receivers with a pending reversal. Both swaps passed on desktop: **46/46** standalone and **243/243** integrated. No matching upstream fix at `ZurrTum/Create-Fly` `c9881703` or PR found; not submitted.

### Wave 5 · gameplay regressions

Desktop baseline `76eba31b`, Sable `113035f3` and Aeronautics `943753a3`. Local fixes only; no matching upstream PR found or submitted. Extract the named classes from the indicated commits, not the entire port patch.

| Teto | Owner and files | Reproduction → verification |
|---|---|---|
| `ba650eb7` | Sable: `SubLevelAssemblyHelper`, `BlockSubLevelAssemblyListener`, `ChainConveyorBlockMixin` | Assemble one end of a loaded six-block span. `assemblySplitsLoadedChainOnce` dropped one parcel but zero chains. Both halves now unlink before the move; one parcel and two chains after repeated validation. |
| `695794b8` | Create: `ChainConveyorBlockEntity` | `reversingChainSwapsBothParcels` failed at +64 → −64 RPM. Reading receiver geometry consumed its reversal. Passed the original non-lazy case only; superseded by `49fd8545`. |
| `6e5ce81a` | Simulated: `LinkedTypewriterBlockEntity` and `RedstoneAccumulatorBlockEntity` | VB-01 imported 0/10 bindings and signal 0/15. Read the original root fields when there is no port envelope. Same schematic: 10/10 and 15/15, W/A maneuver and Q descent (`235a94cd`). |
| `c4f6fb88` | Sable: `PlotSectionMesh` | Exiting mid-flight at tick 1,200 crashed Voxy + Iris: “Cannot wait on a fence for the current submit”. Submit before the final wait. Same exit and observer relaunch passed. `8bdbde89` separately repairs the stale pair compiler probe. |
| `3a564229` | Sable: `PlotChunkHolder` | Live `save-all flush` hit the 60 s watchdog both with and without C2ME. A temporary probe in the save lambda identified a plot holder at [1280064, 1280064] with no latest terrain chunk and readiness permanently false. Plot storage is separate and there is no terrain work to wait for. Both the new convoy flush assertion and console flush completed; no plot-address terrain regions appeared. |
| `d9093d1a` | Simulated: `AbstractLinkedReceiverBlockEntity` | `scripts/restart vb01` (`d11780cc`) intermittently lost nacelle gears. Trace on the saved landing: a receiver registered before its transmitter, signal 12 → 0 → 12 (ticks 444–445), commanding 512 RPM. Keep saved output through registration. Same save now restores both drive gears; a fresh flight also passed. |

Desktop: 243/243 integrated GameTests and 46/46 Create standalone. Tests ran at multiple revisions; see the report for scope. `4eb7e921` exercises a powered rope winch and checks tracked borehead zinc cargo against ore removal. `ad0955f5` measures Levitite hover at y=120.491 after 60 ticks and y=112.201 after removing lift. Docking covers locked item/fluid transfer, transaction abort and release. `ad5cf1ec` (`scripts/restart balloons`) ran two JVMs with a working burner and steam vent on constructed rigs, not the two Ponder scenes. Gas at save → reload → descent: air 90.15 → 90.50 → 41.34, steam 85.91 → 86.28 → 38.44. Same UUIDs, two balloons; peak → final y 166.70 → 163.66 and 145.33 → 141.50.

Run logs: `desktop:/tmp/teto-w5.sjc1Xj/` (`postfix.*`, `releasecheck.*`, `lastvb.log`, `lastrecover.log`, `hot.log`, `cv3.log`, `cv4.log`, `cv6.log`). In a failed harness launch (`cv5`), missing OpenGL environment variables killed both clients but the server stayed up. `fede0d0c` checks each child PID separately. The correctly configured `cv6` replay finished.

Full Cumcraft staging (manifest SHA-256 `6e30b1cac0653ce9fcec8a4e94a59520e897374f322d8442990d721da70c8725`): **39** active server mods with Fabric API 0.169.4, plus a test probe on first boot. Copied managed configs, set FerriteCore's small detector false, accepted BlueMap's download and disabled its web server. Three moving ships, `save-all flush`, clean stop and restart without the probe: **33/29 WARN, no ERROR/FATAL** on the first successful flush run. With the receiver fix included, `releasecheck` repeated this on a fresh world: 32/29 WARN and zero ERROR/FATAL. BlueMap 5.30 reported three idle render threads and three updated maps on each boot (48 Overworld tile files). Nether and End initially had no regions. No client joined that instance. Loaded on both boots: Lithium 0.26.6, C2ME 0.4.2-alpha.0.126, VMP beta.7.238, ServerCore 1.5.21, Voxy Server Side (lss) 0.24.0, REI 26.3.825, Farmer's Delight 3.6.31, SnowRealMagic 26.3.6, EasyAuth 3.5.3 and Spark 1.10.199.

Warnings included remapping and missing optional targets, climate accessor conflicts, Sable's VMP opt-out, missing udev, Servux locales, first schematic directory, DH GC advice, EasyAuth offline advice, Voxy Server Side 0.24.0 disk priority fallback and a 2.014 s first-boot backlog. Fresh suite config reads also print missing-file traces at INFO. Clients logged offline account/Realms failures, narrator and Steam Deck checks; warnings included SDL/audio, PCI/Vulkan probes, optional classes, refmaps, Sodium/Tweakeroo/Iris opt-outs, Lithium rules, REI reload tasks, vanilla missing textures, Flywheel indirect → off under Iris and shader diagnostics. Not warning-free.

### Wave 4

Wave 4 · `5ce18104` → `8d001f3b`. Desktop prepare and build passed. **46/46** Create standalone, **238/238** integrated (+9 since `8d6018f6`), **3/3** restart JVMs (assemble, disassemble, verify; light 14 → 0 → 14). Both checkouts matched at `8d001f3b`. Both patch exports matched their applied sources on each machine. The root ast-grep scan passed.

RX 7700 XT on headless sway (`/dev/dri/renderD128`): **4/4 full client suites passed**. Each used the 26-entry manifest (+2), logged `TETO_GPU_OK` for the 1,001-block flight and finished successfully. Logs: `desktop:~/develop/wave4/` (`*.out` for the commands, `<profile>.log` for each client).

| Profile | Client additions |
|---|---|
| `vanilla` | None |
| `low` | Sodium 0.9.4, BBE 1.4.1, MoreCulling 1.9.2, Sodium Extra 0.9.7, Cloth Config 26.3.172 |
| `voxy-opengl` | Sodium 0.9.3-beta.1, Iris 1.11.7, Voxy 0.2.20-beta |
| `dh-opengl` | Sodium 0.9.4, Iris 1.12.3, Distant Horizons 3.4.1 |

Both Iris runs loaded Complementary Reimagined r5.10.1 + EuphoriaPatcher 1.11.7. Voxy still reports `inIceCaves` as undeclared and falls back to its normal rendering pipeline. The passing suite does not establish that the Voxy shader patch works.

`5ce18104` sets the Cumcraft release criteria. These runs cover the regressions below, not paired reference gameplay or release approval. Local changes only: Create, LyXith Sable `113035f3` and Aeronautics `943753a3`; no upstream PRs opened. Include `sable.mixins.json` with the Sable hooks.

| Teto commit | Owner / extraction point | Reproduction and regression |
|---|---|---|
| `2539a9d2` | Sable `GridInventory`, inventory, behaviour and fan processing mixins | `GridMachineryTests`: roll the chute and packager toward the furnace fuel face, then move them to another furnace. Move a fan away from world water and a chute; neither should remain in range. |
| `b8bb8450` | Create `AirFlowParticle`, `AirParticle`, `AllHandle`; Sable `create/particles` | Move a fan and pipe past the camera. Check airflow direction and pipe particle distance in world space. No dedicated visual assertion. |
| `70565a99`, `8d001f3b` | Sable `NozzleHoveringHelper`, `NozzleHoveringMixin`, `NozzleBlockEntityExtension` | `NozzlePhysicsTests`: compare free fall with a powered downward nozzle over a second body. Check lift and downward reaction. Dust direction on a rotated impact surface needs a separate visual check. |
| `a8ef2eaf` | Sable ejector mixins, `SubLevelScanResult`, `SubLevel` | `EjectorPhysicsTests`: launch rotated cargo from a falling ejector. Check the four-scan delay, opposite horizontal momenta and upward separation. |
| `3d6fa3da` | Sable factory panel and stock ticker mixins; Create `LivingEntityRendererMixin` | Move a panel out of physical reach and seat a rider beside a plot ticker. Check connection range and the logistics hat at the seat. No dedicated client assertion. |
| `30474613` | Aeronautics `LevititeCrystallizerManager` | `LevititeQueueTests`: save simultaneous Overworld and Nether growth, then reload in reverse order. Check both crystal types and empty queues. |
| `eb67c623` | Simulated `RopeBreakPacket` | `RopeBreakTests`: deliver a late break after the owner chunk unloads. The packet must not reload the chunk or remove the owner. |
| `c8df4b22` | Simulated `ServerRopeStrand`; Sable `RopePhysicsObject` | `RopeTransportTests`: check tracking, late join, stop and resume. Native rope snapshots must not duplicate strands and must clear once after the last removal. |
| `4c07e8bf` | Sable `create/frogports`, `FrogportFrames` | `ChainFrogportTests`: split a loaded chain and count one drop. Move a port out of range and back before catching a parcel. `PlotPickingClientGameTest` targets a rotated chain and its hanging parcel. |
| `f6c8a01a` | Sable Create interaction mixins and `AbstractBellBlockCallback` | `PlotSurvivalClientGameTest`: check blueprint reach across eight blocks, a north-side bell impact and scrolling to the upper elevator floor. |
| `55b5a5d8` | Sable `create/tracks`, including `CarriageContraptionVisualMixin` | `PlotTrackClientGameTest`: check local rail axis, selected end and curve on a rotated plot. A nearer hit hides the rail. The test does not assert bogey pixels. |

### Earlier Wave 3B review

Wave 3B review · `3e866246` → `2b6add1c`. Desktop build passed, **46/46** Create standalone, **229/229** integrated (+5), **3/3** restart JVMs (light 14 → 0 → 14). Logs: `desktop:~/develop/wave3br/`. The 20 changed source, test and patch files match the desktop inputs by SHA-256. Both patch exports match their applied sources on both machines. `scripts/dev prepare` and the root ast-grep scan passed.

RX 7700 XT on headless sway: **4/4 full client suites passed** (`vanilla`, `low`, `voxy-opengl` with Iris 1.11.7, `dh-opengl` with Iris 1.12.3). Each ran the 24-entry manifest and logged `TETO_GPU_OK` for the 1,001-block flight. Voxy still logs the pre-existing `inIceCaves` shader compilation error; suite success is not a clean shader log.

The comparison is against the independent source and bytecode review, not paired gameplay runs. Local changes on Create, LyXith Sable `113035f3` and Aeronautics `943753a3`; no upstream PRs opened. Include `sable.mixins.json` with the new placement hooks.

| Finding / Teto commit | Owner / extraction point | Reproduction and regression |
|---|---|---|
| 1 · `f3775d28` | Sable `SchematicAttachment`, `SchematicPlacement`; Simulated swivel, plate and spring BEs | Repeat a print at the same anchor or obstruct only the second pivot. Neither attempt allocates a plot or changes the original links. Check reciprocal endpoints again after writing. |
| 2 · `ec164846` | Sable `PrintJournal`, `SchematicPlacement`, `SchematicBlockMixin`, `SchematicEntityMixin` | Abort after a real pivot replaces a loaded barrel, with a plot stand and a root stand present. Compare original state, BE data, live entities, plots, occupancy and context. |
| 3 · `25d86844` | Create `SchematicHandler` | Move, turn, unflip and click Print in the same tick. The server writes the two distinct cells at the new destination and leaves the stale anchor empty. |
| 4 · `d943eab6` | Sable `StructureTemplateMixin` | Save an occupied deck. Check one world-space rider and one plot-local stand at their own offsets, then reload the file. |
| 5 · `315ad6ab` | Sable `SubLevelTemplates` | Corrupt one stone entry in an otherwise valid child. Reject a missing identifier and an unresolved identifier in the second selectable palette before allocating. |
| 6 · `839e42da` | Create `SchematicItem` | Upgrade an old child beside a future sibling under a skipped root. Compare the backup, disk versions, UUID and pose. |
| 7 · `a47b1c28` | Create `SchematicHandler`, `MinecraftMixin`; Sable `SchematicHandlerMixin` | Unequip, print and disconnect. Inspect renderer slots and item ownership, then reopen the same filename in another level. |
| 8 · `424f23ff` | Create `SchematicAndQuillHandler`, `MinecraftMixin`; Sable `SchematicAndQuillHandlerMixin` | Replace a plot in the same slot while the prompt is open. The old selection cannot save the replacement or cross a disconnect. |
| 9 · `0220d5af` | Create `SchematicTransformation` | Flip 2×1×1 bounds in both orders. Compare submitted cell centers, inverse picking and actual printed blocks. |
| 10 · `a578db40` | Create `AllHandle`, both link handlers, `ServerLevelMixin`, `ServerPlayerMixin`; Sable `MovingRedstoneLinksMixin`, `RedstoneLinkNetworkHandlerMixin` | Batch movement and release between samples. Check the old and current neighborhoods without updating a remote receiver. Test disconnect, death and Nether transfer on joined server players. |
| 11 · `6dc79957` | Create `LinkedControllerServerHandler` | Two players press the same frequency in one tick on opposite sides of range. Release the nearby transmitter; only the distant one remains. |
| 12 · `0d8eb619` | Sable `SubLevelContainer`; Teto `SchematicServerTests`, `SchematicFile`, `SchematicRig` | Count synchronous additions: zero for invalid prints including oversize and second-level nesting, one before exhaustion. Check both offsets and both ends of each link through all four rotations and restart. |

Fixture-only change `2b6add1c`: the VB-01 import repeatedly timed out within its 20-tick budget. `PhysicsTestChunk` now lets `VertibirdTests` check the static import when entities are ready; only physics scenes wait another ten ticks for colliders. The deadline and import assertions are unchanged.

### Earlier Wave 3B checks

Wave 3B · `153555ed` → `a4e1e7d6`. Desktop build passed, **46/46** Create standalone, **224/224** integrated (+4), **3/3** restart JVMs (light 14 → 0 → 14). Logs: `desktop:~/develop/wave3b/{build,create-server,server,restart,*-final}.log`. Both patch exports match their applied sources on both machines. `scripts/dev prepare` and the root ast-grep scan passed.

RX 7700 XT, headless sway, OpenGL: **4/4 full client suites passed** (vanilla, low, Voxy/Iris 1.11.7, DH/Iris 1.12.3). Each ran the 24-entry manifest and logged `TETO_GPU_OK` for the 1,001-block flight. Voxy still logs the pre-existing `inIceCaves` shader compilation error; suite success is not a clean shader log.

Compared with `sable-neoforge-1.21.1-2.0.6.jar` via `javap`, not a paired gameplay run. Local changes on LyXith Sable `113035f3` and Aeronautics `943753a3`; no upstream PRs opened. Include `sable.mixins.json`, `simulated.mixins.json` and the Sable English translations when extracting the corresponding changes.

| Teto commit | Owner / extraction point | Reproduction and regression |
|---|---|---|
| `1e7c14b2` | Sable `MovingRedstoneLinksMixin` | A held Linked Controller changes its world position without notifying the network. A stationary plot receiver now checks 15 → 0 → 15 across the range boundary. |
| `80eade23` | Sable `compatibility/create/schematics` template, level and export classes; `SubLevelSchematicSerializationContext`; Create `SchematicItem`, `SchematicAndQuillItem` | Selecting just the pivots must save whole child grids, not clip the glued cargo. Decode child structures independently, including their palette upgrades. Ordinary mirrored prints have no child tags. |
| `edadb4f4`, `23bcba7c` | Create `AllHandle`; Sable schematic printer, placement and cannon mixins, `SchematicChildren`, `SchematicPlacement`, `SubLevelContainer`; Simulated `SchematicLink`, spring, swivel and plate BEs; remove `schematicannon_fix` | The first 90° print turned back toward zero under motor power. Check both ends of each link, inventories, glue, poses and distinct UUIDs for the source and two copies across restart and disassembly. Reject mirrors, duplicate UUIDs and cannon printing. Exhaust the allocator after one child and throw during root printing; check occupancy, live plots and context. |
| `305f372f`, `a4e1e7d6` | Create `SchematicRenderer`; Sable client schematic mixins, `SchematicFrame`, `SchematicChildPreview` | `PlotSchematicClientGameTest` moves and turns the first plot, selects across grids, checks resize and deploy rays, compares submitted root/child and outline matrices, checks child mesh reuse and cancels without ghost draws. |

### Earlier Wave 3A review

Wave 3A review · `bb00c2d3` → `171f0c67`. Desktop build passed, **46/46** standalone, **220/220** integrated (+3), restart **3/3** (light 14 → 0 → 14). Logs: `desktop:~/develop/wave3afix/`. Both patch exports match the applied sources; `scripts/dev prepare` and the root ast-grep scan passed. Local fixes on LyXith Sable `113035f3` and Aeronautics `943753a3`; no upstream PRs opened. The review traced the old paths in source and bytecode, not paired gameplay runs.

RX 7700 XT, headless sway, OpenGL: **4/4 full client suites passed** (`vanilla`, `low`, `voxy-opengl` with Iris 1.11.7, `dh-opengl` with Iris 1.12.3). Each ran the 23-entry manifest and logged `TETO_GPU_OK` for the 1,001-block flight. These are suite exits, not 92 separate scores. Voxy still logs the `inIceCaves` shader compilation error. Elevator scrolling and chain interactions remain outside this review batch.

| Finding / Teto commit | Owner / extraction point | Reproduction and regression |
|---|---|---|
| 1 · `c6813f94` | Sable `SubLevelAssemblyHelper` | `MobileFactoryTests` moves a wheel spinning at 4 RPM and measures the first impulse for zero and −2 RPM changes. |
| 2 · `d6f59afa` | Sable `SubLevelHelper`, `funnels/PackageEntityMixin` | A live package crosses a local block boundary. Check the world section, cached chunk and default delay through a single insertion. |
| 3 · `8f9d899b` | Sable `ContraptionColliderClientMixin` | `PlotSailClientGameTest` acquires a pulley lock through client collision, then raises only the parent by half a block. |
| 4 · `733724a3` | Sable `ContraptionColliderMixin` | `ContraptionPhysicsTests` compares ice sliding for parent and child pitch, and cancelling pitch against flat ice. |
| 5 · `4e824f5d` | Sable `ContraptionColliderMixin` | Resolve an off-center mounted tip under parent roll and pitch; check the result in child coordinates. |
| 6 · `5c313b4c` | Teto `SchematicAndQuillHandler`, `RaycastHelper`; Sable `RaycastHelperMixin` | `PlotPickingClientGameTest` looks out of a world selection toward another plot and into a rotated plot selection. |
| 7 · `5ff49792` | Sable `RaycastHelperMixin` | Compare local rider aim in unlocked and locked views with an interpolating vehicle. |
| 8 · `132e6eb4` | Sable `SableRaycastHelper`, `clip_overwrite/BlockGetterMixin` | Reverse cell-center and entry ordering, then clip against a nearer 0.4-scale solid and farther world terrain. |
| 9 · `171f0c67` | Teto `RedstoneLinkBlockEntity`; Sable `MovingRedstoneLinksMixin` | `MobileFactoryTests` places a fresh receiver, raises it out of range and returns it. The input stays at 15; received power and block state follow 15 → 0 → 15. |
| 10 · `4bd67914` | Sable `PlotBlockEntities`, `sublevel_render/BlockEntityRendererMixin` | `PlotCameraClientGameTest` checks the belt eye, basin filter at 5 and 11 physical blocks, and both sides of the nameplate cutoff at scale 0.4. |
| 11 · `834d385b` | Aeronautics `simulated` removal of `redstone_link/RedstoneLinkNetworkHandlerMixin` and its registration | Both Create link call sites retain native range at scale 2 on one plot and strict physical range across grids. |

### Earlier Wave 3A checks

Wave 3A · `4e908ba7` → `5ec148ef`. Desktop build, **46/46** Create standalone, **217/217** integrated (+8), restart **3/3** (14 → 0 → 14). Logs: `desktop:~/develop/wave3a/`. Compatibility reference: `sable-neoforge-1.21.1-2.0.6.jar` (code comparison, not a paired gameplay run). Local patches on LyXith Sable `113035f3` and Aeronautics `943753a3`; no upstream PRs opened.

RX 7700 XT, headless sway, OpenGL: **4/4 full runs passed** (`vanilla-final`, `low-final`, `voxy-opengl` with Iris 1.11.7, `dh-opengl` with Iris 1.12.3). The 23-entry manifest includes the camera, picking and toolbox checks. All four logged `TETO_GPU_OK` on the 1,001-block flight. Vanilla and low used Flywheel indirect; both Iris runs used shader fallback. These are suite exits, not error-free logs: Voxy still reports `inIceCaves` and falls back to its normal pipeline, and DH logs `stmt pointer is closed` in the regen queue. Both signatures also occur in `wave2br`. Both port exports, `scripts/dev prepare` and the root ast-grep scan passed.

| Teto commit | Owner / extraction point | Reproduction and regression |
|---|---|---|
| `4c2e2d3d` | Teto `BlockEntityStorage` | `ShaftClientGameTest` throws during update, relight and skip decisions. Only the failed member loses ownership; no retry on the next frame. |
| `5a826218` `2be283e7` | Sable `fluid_tank_heating`, `lectern_controller` and `LecternControllerBlockEntityExtension` | `SurvivalTransferTests` moves either heater or tank, checks passive priority and two plots, then transfers an occupied lectern both ways and counts one bound controller on break. |
| `7505b058` `35559e93` | Sable `toolbox`, `super_glue` | `ToolboxClientGameTest` checks key and overlay reach. `TetoGameTests` finds two physically overlapping glue entities but crops just one per grid at translation, yaw and pitch. |
| `4c13ea12` | Sable `raycasts/SableRaycastHelper`, `raycast`, `big_outlines_interaction`, `ContraptionHandlerClientMixin` | `PlotPickingClientGameTest` checks mounted aim, scaled nearest hit, local-only DDA, clamped conveyor shapes, obstruction distance and contraption dispatch. |
| `846db713` `5ec148ef` | Sable `contraptions` collider mixins, `Matrix3dAccessor`, `AbstractContraptionEntityMixin` | `ContraptionPhysicsTests` compares cargo contact and bounce, saves a seated server player and disassembles a moving pitched deck. `PlotSailClientGameTest` checks clipping correction, player contact and client disassembly. |
| `b1375301` | Sable `BlockEntityRenderDispatcherMixin`, `blaze_burner`, `render_fixes`, `ValueBoxMixin`; Aeronautics `create_sublevel` | `PlotCameraClientGameTest` checks belt camera and cargo, filter/link states, depot billboard, burner aim, outline snap and scaled ValueBox. Wave 2 already scopes `PlotBlockEntities.submit` to the local eye, including `DepotRenderer.renderItem`; a second depot transform would undo that contract. Removed chain/link compensation and the second ValueBox owner. |
| `5cb4a8ef` `2151adf0` `e175850c` | Sable `flywheel`, `LevelPlot`, `funnels`, `RedstoneLinkNetworkHandlerMixin` | `MobileFactoryTests` checks impulse sign, braking, repeated updates, saved speed and removal; front/back items and packages on rotated funnels; and link centers at range ±⅛ block and exactly at range. |

### Earlier Wave 2B review

Wave 2B review · `3bb66892` → `7bf5b175`. Desktop build, 46/46 standalone, 209/209 integrated and restart 3/3 (14 → 0 → 14). RX 7700 XT, headless sway, OpenGL: **5/5** full client runs passed. `desktop:~/develop/wave2br/{vanilla-indirect,vanilla-instancing,low,voxy-opengl,dh-opengl}.log` each reached the last belt test, mixed plots and the 1,001-block flight. The manifest has 20 entries, not 20 individually scored results. Voxy/Iris 1.11.7 and DH/Iris 1.12.3 exercised fallback, not Flywheel. The separate Voxy `inIceCaves` compiler error remains. Both patches verified; local fixes, no upstream PRs opened.

- Aeronautics `943753a3`: `10e6b3a8` (`AeronauticsClient`) and `6d930603` (`SimulatedClient`) retain the residual renderers. The mixed fixture checks one barrel, two bellows and one hovered outline without a second cog or handle.
- Teto + Aeronautics `PlotScenes`: `1514e776` gates both draw paths at the hull cutoff. The belt stays allocated while its draw and cargo disappear, then return. `ee233e8d` checks CPU and indirect frustum bounds for a 45° child under 2:1:1 scale.
- Teto + Sable `113035f3`: `55745609` (`ContraptionVisualMixin`) keeps rotor lighting in plot space. Nighttime red-channel means on the three Flywheel runs were 137–139 lit vs 41–42 unlit. `66e194d5` (`block_decal_render/LevelRendererMixin`) scales static decals; the full renderer test compares stage-6 vertices and UVs on a rotating shaft under nonuniform scale.
- Teto: `c79a03e2` checks packed single and double chest light across roof removal. `7bf5b175` throws after a plot factory allocates a child and shaft, checks rollback and one attempt, then checks both shaft rows in the screenshot.
- Sable `VanillaChunkedSubLevelRenderData`: `8c046a47` checks cancellation before admission, separately for an observed section and an unresolved anchor with no other backlog.

### Earlier Wave 2B baseline

Wave 2B · `cfafebe0` + test-only `afe6b83d`. Desktop build, 46/46 standalone, 209/209 integrated and restart 3/3 (14 → 0 → 14). Full 20-entry client runs passed on RX 7700 XT, OpenGL headless sway: `desktop:~/develop/wave2b/{vanilla-indirect-c,vanilla-instancing-d,low-c,voxy-opengl-c,dh-opengl-final}.log`. Both Flywheel backends exercised 378 rotating-instance combinations each (context × OIT × light × fog × cutout), including the formerly conflicting fog helpers. Two moving plots, 26 mixed members, belt cargo, held item, reversal, cracks, sky change, rebase, reload and slot reuse; zero tracked environments, instances and scene light sections after removal. Iris kept Flywheel off. Voxy still logs the separate End `inIceCaves` shader error.

Factory flight · `768fe355` + identical fixture vs `cfafebe0`. 1,150 blocks, 117 driven BEs checked at both ends, glowstone, glass and water. One uncapped 1280×720 flight per cell at distance 8, not a multiplayer soak. Logs `*-{before,after}.log` and raw `*-{before,after}-run/gpu-airship-frame-ns.txt` in the same directory. 1% low = reciprocal of the mean slowest 1% of END_MAIN intervals. No uniform improvement under Iris.

| Profile | Frames before → after | p50 ms | p95 ms | p99 ms | 1% low FPS |
|---|---:|---:|---:|---:|---:|
| Vanilla indirect | 23,247 → 38,393 | 0.460 → 0.285 | 0.575 → 0.353 | 2.128 → 0.634 | 227.03 → 393.37 |
| Low, Sodium 0.9.4 + BBE + MoreCulling + Sodium Extra | 23,870 → 37,866 | 0.448 → 0.285 | 0.557 → 0.364 | 2.076 → 0.748 | 241.01 → 363.26 |
| Voxy, Iris 1.11.7 | 6,997 → 6,715 | 1.572 → 1.646 | 2.168 → 2.311 | 5.589 → 5.465 | 140.44 → 145.42 |
| DH, Iris 1.12.3 | 2,490 → 2,530 | 4.129 → 4.065 | 9.205 → 9.416 | 16.257 → 15.464 | 46.84 → 51.77 |

Local changes against `dbb463de`; no upstream PRs opened:

- Sable `113035f3`: `b3b664db` (PlotSectionMesh, PlotMeshCompiler, VanillaChunkedSubLevelRenderData) bounds admission/replay and shutdown retries; the airship test checks cancelled demand before any new readiness query. `99096ac0` (PlotBlockEntities, ClientSubLevel, ContraptionVisualMixin) separates full and residual extraction and freezes the pose.
- Create-Fly: `768fe355` fixes the lost wakeup seen at DH shutdown in `dhbase.stack`. `3904fe60` owns scene admission, visibility, LightStorage/LUT, 192-byte embeddings, shaders and ShaftClientGameTest. Previously only selected kinetics ran in a separate effect.
- Aeronautics `943753a3`: `51043084` (PlotScenes, SimulatedClient, SmartBlockEntityRenderer, client registrations, residual renderers and simulated.mixins.json) retires PlotKinetics and the empty embedding. `cfafebe0` covers mixed ownership and flight in Teto's integration tests.
- Test harness only: `afe6b83d` (DedicatedClientEventIsolation, aeronautics-gametest.mixins.json). DH 3.4.1's FabricClientProxy casts a dedicated ServerLevel to ClientLevel when both share Fabric's event bus; `dh-opengl-c.log` and `dh-opengl-d.log` failed the first belt click. Scope its client listener to the client, not the server. No production mixin or pack change.

Wave 2A review · `b8c94654` against `02aac407`. Desktop build, 46/46 standalone, 209/209 integrated and restart 3/3 (light 14 → 0 → 14). RX 7700 XT, headless sway, OpenGL: GPU airship, visual parity, Physics Staff and VB-01 including the non-instanced boundary rotor passed on vanilla, low, Voxy/Iris 1.11.7 and DH/Iris 1.12.3. The four main runs published 20/20/19/19 dense generations during 60 ticks and converged after edits stopped. Five BE membership checks per run passed with shadows disabled, plus enabled and light-only airship runs on both Iris versions. Light-only used a test copy of the pack with `shadowBlockEntities=false` and `shadowLightBlockEntities=true`. Logs: `desktop:~/develop/wave2fix/*-final.log`. Voxy still logged `inIceCaves`; no pack-wide or multiplayer claim.

Wave 2A · `71b253e0`. Logs and raw 1,001-block flight intervals: `desktop:~/develop/wave2a/` (`*-old.log`, `*-sparse.log`). Build, 46/46 standalone, 208/208 integrated, restart 3/3. RX 7700 XT: four scenarios each on vanilla, low, Voxy/Iris 1.11.7 and DH/Iris 1.12.3. Separate BE-shadow and vanilla OIT flights passed. Voxy still fell back in the End (`inIceCaves`). These are renderer subsets, not a pack soak.

Alpha 7 · `da6c3215`. Recorded on `desktop:~/develop/teto-alpha7` under `flock /tmp/teto-desktop-mc.lock`. These are short runs, not a production soak or [world migration](migration.md).

- **Server `b0c88e73`** (HEAD only adds evidence): clean prepare/build, **46/46** standalone, **207/207** integrated, restart **3/3**, light 14 → 0 → 14. See `medium-{build,create-server,server,restart}.log`. The six `69cd2223` review findings were tested on the corrected build, not paired before/after.
- **Clients `f1e3b982`**: RX 7700 XT, headless sway, vanilla indirect, Sodium 0.9.4/Voxy 0.2.21-beta and Sodium 0.9.3-beta.1/Iris 1.11.7/Voxy 0.2.20-beta with Complementary Reimagined r5.10.1/Euphoria 1.11.7 passed (`vanilla1.log`, `sodium7.log`, `iris7.log`). Renderer subsets, not full packs or exception-free logs. Voxy End fallback: `inIceCaves`. No FPS comparison.
- **Multiplayer and pack `f1e3b982`**: both observers saw 120/120 changes without full resends in both runs, including a 1,154-block hull, 20 lanterns and 200 flight ticks. Fresh 39-mod server and restart passed (`pair7.log`, `air7.log`, `stage9.log`).
- **Machines**: [VB-01](../integration-tests/resources/schematics/vb01) (`df1533e8`) used eight engines and both gyros; same bodies at release, +15 and +35 ticks, rise >1 block, six glue boxes restored. Held-start takeoff, not landing. Fixed-camera checks `14ba8ba4` cover hull, rotors and excavator. Adapted Ponder rigs `d7958faa`, `09d2b39e`, `b9aecc92`, `441fee8a` cover bore, steering, docking and sticker-released helicopter climb, not unmodified community builds.

## Teto Create Fly

[Create Fly 26.3-6.0.9-3](https://github.com/ZurrTum/Create-Fly/commit/580caaa4), source reviewed through [`c9881703`](https://github.com/ZurrTum/Create-Fly/commit/c9881703). PR states are recorded snapshots. Local means no PR recorded. Revision denotes the source comparison unless a paired result is given. `3b09488a` review: nine baseline failures; see `teto-create610/logs/review{Baseline,Standalone,FinalServer}.log` on desktop.

| Fix / area | Teto commits | Extract | Compared revision · reproduction and evidence | Upstream PR / status |
|---|---|---|---|---|
| Cart stop | `bfe24c4a` | CartAssemblerBlockEntity | `580caaa4` · Experimental cart overshot assembler on disassembly. Retest both modes. | [#417](https://github.com/ZurrTum/Create-Fly/pull/417) open · verification pending |
| Deployer tool | `6245ca70` | DeployerMovementBehaviour, DeployerMovingInteraction | `580caaa4` · Empty-hand click lost held tool on fake-player replacement. Retest enchanted tool. | [#418](https://github.com/ZurrTum/Create-Fly/pull/418) open · verification pending |
| Cart yaw | `05ec48a0` | OrientedContraptionEntity | `580caaa4` · Re-enter tracking on straight rail: yaw reverted to assembly direction. Retest late observer. | [#421](https://github.com/ZurrTum/Create-Fly/pull/421) open · verification pending |
| Shared toolbox | `f0e9c739` | ToolboxBlockEntity | `580caaa4` · Two mock players, one compartment: unequip, refill and deposit threw before; balances passed after. | [#397](https://github.com/ZurrTum/Create-Fly/pull/397) open · DerVogel101 `95664929` |
| Moving drain | `1ac46b3a` | ItemDrainBlock only | `580caaa4` · Dropped bucket: `itemDrainAcceptsThrownBucketOnSubLevel` failed then passed. Standalone repeated contact accepts one. | Candidate |
| Smart chute | `253e12a0` | SmartChuteBlockEntity | `580caaa4` · Clear filter and seven ingots; `smartChuteClearsCargoAndFilter` failed then passed. | Candidate |
| Postbox | `cb7d2588` | PostboxBlockEntity | `580caaa4` · Close white box after red replacement; stale callback no longer changes it. Not a duplication test. | Candidate · #8759 |
| Inventory identity | `ac206278` `8e244f96` `7e53c15c` | InventoryCache, FluidInventoryCache, InventoryVersion, LevelChunkMixin, ItemHelper, FluidHelper | `3b09488a` · Both consumers see replacements; unload expires both versions without remote loads. Diamond reaches surviving chest half. | Local |
| Tank and pipe caches | `09d06adb` `26c95dac` `54bc41f8` `7e53c15c` | FluidTankBlockEntity, FlowSource, FluidNetwork | `3b09488a` · Convert tank to boiler and back: lava accepted/rejected/accepted. Detached source or missing output stops flow. | Local |
| Open pipe | `f83cccde` `a3d23830` | OpenEndedPipe, FluidNetwork | `c71eb959` · One source yielded 81,000 twice; standalone now gets 81,000 then zero. Partial, infinite and short draws tested against `7af1b400` by source review and regressions. | Local |
| Pump conservation | `e3852d54` | FluidNetwork, PipeConnection, CombinedTankWrapper, PortableFluidInterfaceBlockEntity | `69cd2223` · Offer 81 to 13+17 free: only 30 leave. If acceptance drops to 11, retry delivers remaining 70 without source. | Local |
| Harvest and paths | `45e0831b` `82fb0949` `a3d23830` | HarvesterMovementBehaviour, path.json | `580caaa4` · Rich soil preserves mushrooms; press makes paths from mycelium and podzol. `7af1b400` review: offset, veto and overlapping crops tested with automation player. | Local |
| Arm imports | `a1f3cfa3` `9198e1ba` | ArmBlockEntity, ArmInteractionPoint, CreateCodecs | `3b09488a` · Mixed-case mode and phase decode; unknown phase retains diamond. | Local |
| Legacy materials and links | `9151cc57` `a9e6bbb1` `85bf8c37` `2d0c423e` `a3d23830` | PonderSceneRegistry, SchematicBlockStates, SchematicItem | `1edce4be` · 57 templates load without old keys. `c71eb959` · VB-01 upload migrated 0 → 31 Copycats; packed positions, signed and malformed data checked. | Local |
| Reach | `127268c8` | AllHandle, TrainRelocatorClient, LogisticallyLinkedClientHandler, StockKeeperCategoryMenu, AbstractContraptionEntity, CarriageContraptionEntity | `580caaa4` · Threshold switch 26.5 blocks away: rejected at reach 4, accepted at 8 standalone and integrated. | Local |
| Rail authority | `938c1f30` `1f31dc37` `031b7fd3` `1fbe8bf0` | AllHandle, TrackGraphHelper | `3b09488a` · Removed train, stale curves, bounds, spectator, motion and wrench checks pass with mock players; valid relocation succeeds. | Local |
| Turntable | `a80a9636` `de43a96f` | TurntableHandler, MinecraftMixin | `3b09488a` · 30 RPM for one second: 0° at 20 FPS before, −400° at 20 and 60 after; frozen yaw stable. | Local |
| Modifier keys | `90781c7f` | AllKeys, AllHandle, binding callers and en_us.json | `580caaa4` · Shift plus sneak, then unbind Shift: ModifierClientGameTest passed. Physical remaps untested. | Local |
| Clipboard range | `bb14fa73` | ClipboardScreen, AllHandle | `580caaa4` · Distant empty clipboard crashed on save; ClipboardClientGameTest passes after closure. | Candidate · #10185 |
| IME focus | `c44424f2` `696c0882` `cd2678f9` | ClipboardScreen, AddressEditBox, EmptyPreeditOverlay, create.classtweaker | `3b09488a` · Compose, cancel and blur; unfocused address field no longer consumes events or writes overlay. | Fly `0bd8817c` / `e3618e9d` + local |
| GUI fire and Ponder casing | `58be57e5` `19713570` | QuadRenderHelperMixin, TunnelScenes | `580caaa4` · Repeated Sodium fire model parts and missing belt casing NBT; source sync only, no paired visual check. | Fly `ed28c303` / `b38eedc0` |
| Global render cleanup | `1b40ab29` | VisualizationHelper.BlockEntitySkipIterator | `580caaa4` · `scripts/pair fleet-soak`: at 1,340 launches one client held 5,360 propellers before vs 20 after; stale globals checked separately. | Local · includes `087a6b86` |
| Shader lighting | `5c838808` | EntityBlockRenderType | Fly `3e3eac3e` · Dark Iris rotor failed; vanilla sheets passed unchanged red blade area and displacement checks. | Local |
| Flywheel work | `fa87dc2c` `6570412b` `ff6fc0b4` | AllExtensions, StagingBuffer, IndirectCullingGroup, IndirectDrawManager, cull.glsl | `d250d9e2` · 1,001 blocks, two shafts: JFR showed outline lookups and fence polling. Flight and client tests passed; no isolated speedup claim. | Local |
| Depth culling | `f13539bb` `dc2b446e` | DepthPyramid, FrameUniforms, IndirectDrawManager, cull/downsample/frame shaders | `1edce4be` · Mixed mip 9 changed [0.75, 0.75] → [0.125, 0.75]; sweep alone passed before. `cc9da20e` · mip 7, bobbing, frustum and sampler restoration checked. | Local |
| Voxy draw counts | `61ecbaf3` | EngineImpl, GlStateTracker | `cc9da20e` · Sodium showed sky despite nonzero counts. Isolate and restore foreign parameter buffer: both shaft rows visible in eight views on all profiles. | Local |

## Sable

[LyXith `113035f3`](https://github.com/LyXith/sable-port/commit/113035f3) + [patch](../ports/sable.patch). Create groups are under `mixin/compatibility/create`; include matching helpers and `sable.mixins.json` entries. Machinery reference: NeoForge 2.0.6 bytecode (SHA-256 `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2`), not paired gameplay. See `teto-sable-create/{compare,grid4,reviewAll,reviewFinalRestart}.log`.

| Fix / area | Teto commits | Extract | Compared revision · reproduction and evidence | Upstream PR / status |
|---|---|---|---|---|
| Phase-aware terrain | `30bdbafa` | IrisPipelinesMixin | `1b068754` · DH/Iris 1.12.3 skipped opaque, shadow and translucent draws. At `71b253e0`, the 1,001-block flight changed 739 deck and 4,262 pool pixels; Voxy/Iris 1.11.7 changed 772 and 4,277. No matching plot-skip diagnostics in the logs. These are oak → hole → gold and water → dry pixel transitions, not proof of every draw or diagonal AO. | Local |
| Plot BE shadows | `b36c7b27` | IrisShadowMixin, block_entity_render mixins, BlockEntityRenderDispatcherMixin, PlotBlockEntities, PlotEntityCandidates and extensions | `1b068754` · Iris bypassed main extraction. Complementary HIGH disables BE shadows. With ENTITY_SHADOW=2, main/shadow submissions matched: DH 49,660 each, Voxy 140,192 each, no duplicates recorded for tracked transforms. These totals do not establish caster identity or visible shadows. | Local |
| Persistent plot meshes | `26cbb190` `71b253e0` | PlotSectionMesh, PlotMeshCompiler, PlotSprites, VanillaChunkedSubLevelRenderData, SubLevelBatchedTerrainRenderer, dispatcher and frame/level/shutdown mixins | Before: `30bdbafa` with counters. Low/DH/Voxy flight index allocations 3,264/2,856/3,216 → 0/0/0; no motion rebuilds on either build. Border, pool and copycat pixel checks, interrupted builds, F3+A, Iris toggles and teardown passed. Not a full resource-pack reload. | Local |
| VB-01 readiness | `8683e168` `71b253e0` | VanillaChunkedSubLevelRenderData, PlotMeshCompiler | `26cbb190` · Iris exposed a different stride at extraction. Frequent revisions could cancel cold builds before publication. All four clients saw seven ready sections and both moving rotors. | Local |
| Lift grouping | `29298fa6` | BlockSubLevelLiftProvider, ServerSubLevel | `1b068754` · Body and contraption providers scanned every group. SailPhysicsTests checked 1,024 sail positions in 512 components. | Local |
| Anchor readiness | `52f03e40` | VanillaChunkedSubLevelRenderData | `02aac407` · Terrain skipped empty or culled anchor sections. AirAnchorRotorClientTest checks both moving blade colors at the Y=15→16 boundary with Flywheel off, before and after F3+A. | Local |
| Progress and demand | `4744cb54` `bffbec4b` | VanillaChunkedSubLevelRenderData, PlotCaptureView, PlotMeshCompiler, PlotSectionMesh | `02aac407` · Edits could cancel every capture and hide dirty demand. GpuAirshipRenderClientTest checks owner publications, cancellation, a 1,024-block slab with tick edits and frame light invalidations, and a separate 1,024-block tinted rebuild. Final validation and replay of changed or opaque model batches are synchronous; frame deadlines are cooperative. | Local |
| Retirement and uploads | `1a74d82a` `1ae390de` | PlotRetirement, PlotSectionMesh, PlotMeshCompiler, VanillaChunkedSubLevelRenderData, VanillaSubLevelRenderDispatcher | `02aac407` · Index work escaped vertex credit and teardown could fence each section. Standalone PlotRetirementTest injects a failed enqueue and middle close, and counts one callback for 2,048 fake buffers across 32 owners. Not a GPU fault injection. | Local |
| Shadow scope and casters | `089d968c` `31465c73` | IrisShadowMixin, PlotBlockEntities | `02aac407` · Exceptional exits skipped cleanup; flight totals missed individual losses. PlotEntityPassTest checks extraction and submission of a tank outside the main frustum, breaking shaft, ender chest and replaced chest through renderer reload. Pass-local pose and overlay checks, not shadow pixels or a forced Iris exception. | Local |
| Sail position ownership | `dd0fbd66` | BlockSubLevelLiftProvider | `02aac407` · Reusing a placement cursor aliased separate sails. SailPhysicsTests checks opposite torques and independent body/contraption group accumulation. | Local |
| Shader and hull probes | `b8c94654` | Integration tests only | `02aac407` · An inactive pack or absent sections could pass. Require the active pack and short lookup on both Iris versions, phase lookup on 1.12.3, the neighboring section’s solid quad count (+1 then restored), and all seven server owner/section pairs for VB-01. | Local |
| Java excludes | `ec0b6c24` | build.gradle | `1b068754` · Three wildcard duplicates. Verified build and dedicated startup. | Local |
| Assembly support | `1ac46b3a` | SubLevelAssemblyHelper | `113035f3` · Supported sand and cane failed then survived pending ticks; unsupported pillar still falls. | Candidate |
| Mass | `5063a69b` `38b8d2f3` | MassData, cardboard tags and properties | `113035f3` · Positive mass needs center as in NeoForge 2.0.6. Ordinary cardboard 4 → 0.5; bound stays 0.5. | Local · [cardboard source](https://github.com/bobqianic/create-aeronautics-fabric/commit/790455c1) |
| Body retirement | `c98d2da4` | SubLevelHoldingChunkMap | `113035f3` · Disassemble saved assembly, stop: “Body has been removed” before; cargo, glue and no orphans across three JVMs after. | Local |
| Buoyancy | `b47662af` `7904cf3e` | SubLevelPhysicsSystem | `113035f3` · Paused removal failed at tick 5 before cleanup. Native step now owns lift; `submergedPlankRises` passes. | Local |
| Cabin seals | `9e080a66` `b9877a17` | water_occlusion, CabinCache, WaterOcclusionContainer, LevelChunkMixin, SableCommonEvents | `113035f3` · Lamp edit preserves cache; fence, slab, grate and hatch test flooding and resealing. | Local |
| Lightning | `97382204` | stop_lightning/ServerLevelMixin | `113035f3` · Thunder skips storage chunks (source review). | Local |
| Random ticks | `03f424ee` | plot/ChunkMapMixin | `32a350ff` · Unsupported leaves survived 12 ticks at speed 192. Now decay with one visit per chunk with and without Lithium. | Local |
| Lithium compatibility | `32a350ff` | fabric.mod.json, compatibility/lithium/ServerChunkCacheMixin | `591864a3` · Restored chunk access and ticking outside plots. Both active on the staged server. | Local |
| Chunk reuse | `ad241387` | plot/ServerChunkCacheMixin, retire compatibility/lithium hook | `32a350ff` · Empty neighbor hid same-tick allocation. Allocate, remove and reuse pass with and without Lithium 0.26.6. | Local |
| Tracking scans | `371de10a` | SubLevelTrackingSystem | `9f893305` · Unchanged plot for 10 client ticks: redundant scans 10 → 0, stale key cleaned once. | Local |
| Shared snapshots | `9a9031f1` | SubLevelTrackingSystem | `36085329` · `scripts/pair fleet`: two observers, two chunks, 120 ticks. Snapshot builds 480 → 240. Superseded by incremental edits. | Local |
| Incremental edits | `5f84c170` | SubLevelTrackingSystem, PlotChunkHolder, LevelChunkMixin, SableCommonEvents | `7904cf3e` · Both observers saw 120/120 changes per chunk without full resends. | Local |
| Broadcast cleanup | `9d1664a7` | ServerChunkCacheMixin, PlotBroadcasts, LevelPlot and client/server variants | `4e601271` · Direct write stayed queued after plot removal. Queue now clears immediately. | Local |
| Block events | `9553208c` | PlayerListMixin | `4e601271` · Observer 80 blocks below missed piston extension; both now receive one. | Local |
| Light cache | `4e601271` | SubLevelDynamicLights, SableConfig | `5f84c170` · Cache projected light between ticks and update on movement. Rotation edge case below. | Local |
| Light rotation | `1b2a8b48` | SubLevelDynamicLights | `4e601271` · Rounded rotation crossed a voxel but left the lamp behind. Boundary test passes. | Local |
| Light settings | `3b790f3c` | SableConfig, SableFabric | `4e601271` · Both clients follow server light 13 → 0 → 13 and interval 2 → 5 → 2. | Local |
| Light replay | `a54f2af9` | SubLevelDynamicLights, plot/lighting/ClientPacketListenerMixin | `3b790f3c` · Stale terrain light replay now recovers light 13. | Local |
| Saved light | `075c4a0a` | SubLevelDynamicLights, SerializableChunkDataMixin | `4e601271` · Restart with projection off cleared stale terrain light. Restore swivel: 14 → 0 → 14. | Local |
| Light teardown | `354d4006` | SubLevelDynamicLights | `fd4864ea` · Light tick after disconnect no longer crashes on unloaded server config. | Local |
| Plot retention | `f3e416cc` | LevelPlot, SableChunkEventPlatformImpl | `113035f3` · `scripts/pair fleet-soak`, 1,340 launches: holders 1,610 → 14. | Local |
| Avatar retention | `ee6b3baf` | EntityRenderDispatcherMixin, EntityRenderStateMixin, EntityTransformationExtension | `113035f3` · `scripts/pair fleet-soak`, 1,340 launches: avatar states 12,433 → 2. | Local |
| Sodium unload | `ad7254f5` | SableFabricClient | `113035f3` · `scripts/pair fleet-soak`: both clients retained 5,602 removed block entities before, zero after 1,400 flights. | Local |
| VMP hooks | `591864a3` `014fea94` `71ff1a8e` `9023e950` | compatibility/vmp/{NearbyEntityTrackingMixin,TrackedEntityMixin}, PlotTracker, AbstractSableMixinPlugin | `113035f3` · VMP beta.7.238 forced on: 384-block observer exit and stationary cart passenger range failed then passed. Hooks follow effective config in both modes. Pack opts out. | Local |
| Returning player | `96f6be74` `f641b542` | player_freezing/{LocalPlayerMixin,PlayerMixin} | `113035f3` · Retry sync before deck loads; GameplayParityClientTest checks suspension and immediate resumption. | Local |
| Placement and chains | `0746d1d0` `8d598f08` `34fb6207` | TransparentGhostBlockRendererMixin, LineOutlineMixin, ChainConveyorConnectionHandlerMixin | Fly `6db2b1e8` · [Preview](https://mclo.gs/ZjWfrlF) injection 0/1 → callback on terrain and plot. Rotated plot chain submits both centers; not pixels. | Local |
| Sodium plot growth | `12cc1f22` `d86c5926` | VanillaChunkedSubLevelRenderData, SubLevelBatchedTerrainRenderer, block_entity_render/LevelExtractorMixin | `113035f3` · Missing compiler disconnected observers. Both now submit gold → diamond and nearby chest, finish ride. Submission only. | Local |
| Plot faces | `cfa4a1ea` | ClientChunkCacheMixin, ClientSubLevel | `8936cd0f` · Invalidate stale faces and cull off-camera plots (source review). | Local |
| GPU mesh cache | `9c9bfd51` | PlotSectionMesh, VanillaChunkedSubLevelRenderData | `cfa4a1ea` · Cache moving terrain by section. GPU airship exercised later fixes below. | Local |
| Iris materials | `d57bf458` | PlotSectionMesh, PlotMaterials, VanillaChunkedSubLevelRenderData | `9c9bfd51` · Unknown materials on cached vertices. After both shader fixes, pool pixels with shaders off/on: 3,240/2,747. | Local |
| Fog and water | `a51cd500` | IrisPipelinesMixin, PlotPipeline, SubLevelBatchedTerrainRenderer, plot.vsh | `9c9bfd51` · Fog followed pivot. Reviewed near/far captures. Pool drain and border edit changed 4,302 water and 764 deck pixels. | Local |
| Deck lighting | `e0a35df2` | PlotSectionMesh, PlotPipeline, plot.vsh | `e91ead5f` · Inverted deck brightens with world-space lighting. | Local |
| Mesh invalidation | `dfe3ddc7` `b246eabe` `7c5d5ea8` | ViewAreaMixin, LevelPlot, LevelExtractorMixin, LevelRendererMixin, VanillaSubLevelRenderDispatcher, VanillaChunkedSubLevelRenderData, PlotSectionMesh | `113035f3` · Sodium Copycat swap changed 647/660 pixels; light revision advanced. Reload and teardown buffers 12 → 0 → 12 → 0. | Local |
| Visibility and sorting | `cf3469cc` `b3454ff3` `66cec06b` | LevelExtractorMixin, SubLevelBatchedTerrainRenderer, PlotSectionMesh, PlotSprites | `113035f3` · Rotate across frustum with cached pool. GPU airship passed on one 1,001-block plot; not an overlap, animation cadence or offscreen assertion. | Local |
| EntityCulling | `e99c1a76` | entity_rotations_and_riding/LevelRendererMixin | `113035f3` · 1.12.3 culled armor stand [null pivot](https://mclo.gs/D4JFiXo) → placeholder submitted. Direct render test also passed without mod. | Local |
| Bearing visibility | `a3a74787` `85765c96` `38c433b5` | entity/entity_rendering/EntityRendererMixin, ContraptionVisualMixin, ClientSubLevel, entity_rotations_and_riding/LevelRendererMixin, ContraptionEntityRendererMixin | `1edce4be` · Missing nine-block tip and head-on sails visible on both backends. `cc9da20e` review: three profiles extracted child sign at light 14. | Local |
| Turntable radius | `675fc20a` | TurntableHandlerMixin | `1edce4be` · Grounded player yaw timed out; now turns in driven direction. Three-tick check requires −90° to −5°. | Local |
| Reach integration | `41f3b9de` | AllHandleMixin; Aeronautics aeronautics.mixins.json | Fly `127268c8` · Obsolete distance injections blocked startup; integrated reach passes with projected player reach. | Teto only |
| Belt propulsion | `f1c696dc` | belt, physics/callback/BeltBlockCallback | `8fd21dca` · No travel at 48 RPM → rest at zero and >1.5 blocks each way and on conveyor near origin. | Local |
| Fan thrust | `e5752e01` | fans_provide_force | `8fd21dca` · West fan −256 RPM: zero east velocity before; blocked/open checks, airflow 23.04 and thrust 69.12. | Local |
| Sail lift | `1c363baf` | sails_providing_lift | `8fd21dca` · Both fell like wool; upright/inverted now give opposite relative lift and centered mass. | Local |
| Drills and saws | `46d8161f` `3d63b725` | block_breakers, SubLevelBlockBreakingUtility, block_decal_render/ServerLevelMixin | `8fd21dca` · Cut stone/oak, leave second layer. `7280791e` · Seven failures on gravel wait, own plot, stage change, rotated reach, cow and packets at 5/48 blocks; rerun plus unloaded terrain passed. | Local · [#983](https://github.com/ryanhcode/sable/pull/983) distinct |
| Stickers | `256b4811` `1f0952d7` | sticker, StickerAttachment, StickerBlockEntityExtension | `8fd21dca` · Load fell three blocks; now held until next pulse. `7280791e` review: reject reused UUID address, separated anchors and wrench turn. `0dd3001e` restart retains 48 RPM belt body, then no orphans. | Local |
| Redstone contacts | `7ee6bed7` `29790a78` | redstone_contacts, redstone_contact/RedstoneContactBlockEntity | `8fd21dca` · Aligned pair stayed off. `1f0952d7` · Missing terrain ticker failed; both sides now 15 → 0 on separation. | Local |
| Harvester | `6b4fa58d` `a3d23830` | harvester mixins and helpers | `c71eb959` · First mature cell survived; scripted hull now replants 24, drops 24 wheat, skips three guards. `7af1b400` review covers offset, veto and overlap. | Local |
| Bearing physics | `26a7b63d` `a3d23830` | contraptions/AbstractContraptionEntityMixin | `c71eb959` · Identical rudder yaw → signed response. Quarter-turn normals, merged mass, child removal and collider invalidation tested; not general collision parity. | Local |
| Moving pipe | `e1ecac7f` `a3d23830` | fluid_handling/OpenEndedPipeMixin | `c71eb959` · Missed world source → preview keeps it, extraction removes it, three-block move prevents stale drain. `7af1b400` review includes moving outlet. | Local |
| Hose root | `a9b72a80` `ffb921c8` | hose_pulley/{HosePulleyBlockEntityMixin,HosePulleyFluidHandlerMixin} | `7af1b400` · 32 RPM draws 81,000, no stale draw 100 ticks after four-block shift. `69cd2223` · Raise one block to lava; water remains. | Local |
| Moving press | `f1e3b982` | funnels, basin_interactions | `7af1b400` · Translated funnel and press pack nine ingots. | Local |
| Falling items | `f1e3b982` | entity_falls_on_block/BeltMillstoneBlocksMixin, basin_interactions | `7af1b400` · Moving basin, belt and millstone catch drops. | Local |
| Unloaded terrain | `71cd7be1` | basin_interactions/{BasinBlockEntityMixin,BasinOperatingBlockEntityMixin}, BeltMillstoneBlocksMixin, DeployerBlockEntityMixin | `69cd2223` · Projected basin notification leaves terrain unloaded. | Local |
| Arm grid | `f1e3b982` `3533c9e4` | mechnical_arm/MechanicalArmBlockEntity | `7af1b400` · Foreign depot survived decode. `69cd2223` · Neither chunk loads on demand; only onboard depot initializes on arrival. | Local |
| Display range | `f1e3b982` `e413ac5c` | display_link/DisplayLinkBlockEntityMixin | `69cd2223` · Nearby Nixie works; distant signal 13 leaves stored and origin displays at zero without redirecting. | Local |
| Deployer progress | `f1e3b982` `b0c88e73` | deployer/DeployerBlockEntityMixin | `69cd2223` · World placement passes. Switch stones between hits: second starts at first-hit progress. Not a crack pixel check. | Local |

## Aeronautics / Simulated / Offroad

[LyXith `943753a3`](https://github.com/LyXith/create-aeronautics-fly/commit/943753a3) + [patch](../ports/aeronautics.patch). Include corresponding registrations. See [paired reference results](parity.md) and `teto-schematics/{vbRed,vbGreen,machines9}.log`.

| Fix / area | Teto commits | Extract | Compared revision · reproduction and evidence | Upstream PR / status |
|---|---|---|---|---|
| Analog transmission | `7c19d5cf` | Simulated analog_transmission/{gear,item}.json | `1b068754` · Missing brass parent on startup. Resource test and all four client logs confirm resolution. | Local |
| Arm inputs | `1ac46b3a` | SimArmInteractions, AeroArmInteractionPoints | `943753a3` · Capacity and count-limited insert API compiles with Fly. Partial stacks and read-only queries need direct tests. | Candidate |
| Ponder hooks | `1ac46b3a` | WorldSectionElementImplMixin, PonderUIMixin | `943753a3` · Stale rotation/scale hooks crashed; packaged render loop reached. Multi-axis visuals unverified. | Candidate |
| Test discovery | `1ac46b3a` | aeronautics/src/gametest, including ClientSkullRenderGameTest | `943753a3` · 26.3 discovery restored (77 server tests), not absent probes. | Test only |
| Slope isolation | `2fae07e7` | ClientPhysicsCollisionGameTest | `943753a3` · Reset momentum before measurement: drift 0.024995 → 0. | Test only |
| Belt isolation | `22b53465` | ClientBeltGameTest | `943753a3` · Close prior connection before singleplayer: both belts pass. | Test only |
| Ponder placement | `d71fa216` | PonderStructureGameTest | `943753a3` · Cross-chunk drill lost a plank. Atomic placement retained it in five runs with the local mixin below. | Test only |
| Kinetic stress | `b3588fa0` | AeronauticsFabric, SimulatedFabric, OffroadFabric | `943753a3` · Propeller/swivel/wheel impacts 0/4/0 → 4/4/16. Packaged propeller at −256 RPM: 0 → 1,024 SU, matching 1.3.3. | Local |
| Assembly drive | `62b893d8` | create_assembly/SubLevelAssemblyHelperMixin | `943753a3` · Two runs per build: east mounts lost power by tick 3; 40-tick drift/forward 8.354/7.538 → 0/25.372 at 64 RPM, matching 1.3.3. | Local |
| Swivel reload | `9a90851a` | SwivelBearingBlockEntity, SwivelBearingPlateBlockEntity | `943753a3` · Restore terrain plate coordinates without UUID; first-tick link failed then passed. Restart probes `75298605` and `9f893305` cover terrain and moving parents. | Candidate |
| Block identity | `c9737cb2` | DockingConnectorBlock, PairedDockingConnectorBlock, MergingGlueBlockEntity, SimulatedCommonEvents, SimBlockEntityTypes, HotAirScenes | `943753a3` · Holder comparison false vs direct true. Powered/unpowered docking passed; other callers not individually verified. | Candidate |
| Honey glue | `35f5dc05` | HoneyGlueEntity | `943753a3` · Invulnerable glue skipped by explosions; regression failed then passed. No timing claim. | 1.3.3 backport |
| Packet targets | `9472f4df` `0963e3e3` | SimBlockEntityConfigurationPacket and subclasses, linked_typewriter packets, NameplateChangeNamePacket, LevititeCatalystCrystallizationPacket | `943753a3` · Replace sensor with motor: stale settings ignored instead of ClassCastException. Loaded-state guards reviewed; no direct unload trial. | 1.3.3 backports |
| Cockpit Shift | `0124b858` `bb4fc4b0` | LocalPlayerMixin, SteeringWheelHandler, BlockHoldInteraction, HoldInteractionManager, SimulatedFabricClient | `943753a3` · Shift avoids crouch and dismount. Wheel loss and disconnect release controls. | Local |
| Pilot authority | `55df69c1` | SteeringWheelBlockEntity, SteeringWheelPacket, ThrottleLeverSignalPacket | `943753a3` · Mock pilots caught theft, remote steering, NaN and throttle 16. Bounds and valid paired input pass. | Local |
| Typewriter | `341599a5` `e0e32655` `da36586b` | linked_typewriter items, handlers, entries, block entity and packets | `943753a3` · Offhand, swap, malformed key, SDL A, cancellation and placement tested. Re-press, clear, paste and controller merge failed then passed. | Local · update both sides |
| Navigation | `14f8e5e7` `86be7fbd` `cdd2a47f` `73e8c190` | LodestoneTrackingMap, ClientLodestonePositions, UpdateClientLodestonePositionPacket, lodestone_compat, CompassNavigationTarget, NavTableBlockEntity, NavTableRenderer, SimulatedClient | `943753a3` · Named compass survives assembly and return; item submitted on plot and terrain. Stone removal triggers spin and fallback. No second frame observer. | Local |
| Plunger | `8c7b2272` | LaunchedPlungerEntityRenderer | `943753a3` · Constant yaw failed; steady and wrapped yaw, two tethers and collapsed geometry pass. | Local |
| Receivers | `de56c6f8` `df1533e8` | SimulatedClient, ModulatingLinkedReceiverBlockEntity | `943753a3` · Directional slots independently targetable after ten-tick failure. `7af1b400` · VB-01 range 0 → 10 restores signal-seven reduction and powered climb. | Local |
| Diagram anchors | `2d0c423e` `a3d23830` | DiagramEntity | `c71eb959` · Two invalid anchors → two diagrams, 269 blocks, 140 block entities with NBT and six glue regions. Modern and malformed imports also checked. | Local |
| Docking transfer | `f41d12bd` `2a941236` | docking_connector inventories and tank, FabricSimInventoryService, SingleTankStorage, SingleTank, CFluidType, ContainerSlot | `c71eb959` · Rig delivers 16 ingots ashore and two buckets aboard, then isolates. `7af1b400` · Nested abort left 40,000 → zero; dirty on commit, components persist, cached disconnect blocked. No live unload. | Local |
| Plot kinetics (superseded by Wave 2B) | `e91ead5f` `74917a48` `9fc19336` `90bd0d77` | PlotKinetics, VisualizationManagerImplMixin, KineticBlockEntityRendererMixin, SableCreateRenderContext | `d250d9e2` · Vanilla/Sodium: 170 shafts, one environment → both zero after teardown. Missing belt segment → all five show motion. Iris disables instancing. | Local |
| Animated parts | `18a17562` | SmartBlockEntityRenderer, GimbalSensorRenderer | `e80cd745` · Empty torsion casing on plot; terrain and plot coil pixel checks passed. | Local |
| End Sea | `d250d9e2` `c2b26ab1` | EndSeaRenderer | `943753a3` · Configured height −40; pixels above and below passed in three profiles. No submission counter. | Local |
| Levitite panels | `27f2664d` | LevititeBlock, LevititeShaderManager, LevititeSpriteShift, AeroBlocks, AeroSpriteShift | `943753a3` · VisualParityClientTest checks 8×8 connected interior and changed center pixels in motion. | Local |
| Levitite eyes | `e09c8747` `07dd4941` `5e35e13b` | levitite/{EntityMixin,EntityFluidInteractionMixin}, aeronautics.mixins.json | `1edce4be` · Missing-neighbor source now detected without chunk load. `cc9da20e` · Null passenger box and submerged hatch closed/open/closed checked for water and Levitite. | Local |
| Balloon heat | `088c8175` | ClientBalloon, HeatedCulledRenderRegion | `27f2664d` · Show heat inside filled envelopes (source review). | Local |
| Ember lighting | `480a7217` | HotAirEmberParticle | `d250d9e2` · Powered envelope on moving plot: ember checks passed. | Local |
| Burner flames | `f1bf8e0c` | HotAirBurnerRenderer, BurnerFlameAtlas, AeroRenderTypes, AeronauticsFabricClient, shaders and queue removal | `d250d9e2` · Burner captures passed without missing Iris flame override under Complementary. | Local |
| Physics Staff lock | `faa981e3` | SimRenderTypes, PhysicsStaffRenderHandler, fabric/mixin/laser/LevelRendererMixin | `2b4c725b` · [HUD-visible lock](https://mclo.gs/e9JttpF) crashed under Iris (missing normal, mask `0x40`). PhysicsStaffClientGameTest checks the visible shackle, drag and re-lock on vanilla, Sodium/Voxy and Iris/Voxy with Complementary/Euphoria. | Local |
| Rotor lifecycle | `33b7df97` | PropellerBearingBlockEntity | `943753a3` · Destroy rotor: running bearing now releases it. Not a reproduction of the reported crash. | Local |
| Rotating structures | `2c8a8301` | AeroEntityTypes, OffroadEntityTypes, PropellerContraptionRenderer and Visual | `943753a3` · Red wool absent at 125.91° → visible and displaced on terrain. Not general gyro tilt or borehead parity. | Local |
| Offroad suspension | `d88ae2db` `430d48c6` `6440e356` `7efb7326` | TireLike, WheelMountBlockEntity | `943753a3` · Zero grip floor 0.1 vs 0.75; 1.25 unchanged. At 64 RPM and 0.10 gap impulse 1.12 → 0; slab drives. Steered tread, pitch and radius checks pass; [drop differs](parity.md#behavior-matrix). | Local |

## Teto integration & tooling

Local test classes are under `integration-tests/java/`, not upstream extractions.

| Fix / area | Teto commits | Extract | Compared revision · reproduction and evidence | Upstream PR / status |
|---|---|---|---|---|
| Release terms and lock checks | `9caa369c` `8f479577` | aeronautics.yml, PhysicsStaffClientGameTest | `1b068754` · License absent from release notes; verified upstream LICENSE.md. Lock minimum/hole brightness 154/56 on both Iris profiles. | Teto only |
| Patch verification | `cd1019d3` | scripts/dev | `543362ca` · New sources caused a clean patch mismatch. Fresh apply and second prepare passed. | Teto only |
| Restart order | `36085329` | RestartProbe | `041195cb` · Two one-block assemblies before. Wait for entity ticking: one two-block assembly, all three JVM phases passed. | Teto only |
| Skull probe | `1ac46b3a` | gametest/mixin/SkullRenderProbe | `943753a3` · Local probe registration for 26.3 test discovery, not a visual assertion. | Teto only |
| Ponder timing | `d71fa216` | gametest/mixin/DeferPonderPlacement | `f5cf6122` · Wait for GameTest chunks before placement. Drill retained plank in five runs. | Teto only |
| Tracking probe | `f1b506ee` | gametest/mixin/PlotTrackingProbe | `5f84c170` · Replaced missing syncedChunks lookup. One scan on join, none on growth or shrink. | Teto only |
| Burner capture | `31a1b6f8` | gametest/VisualParityClientTest | `9fc19336` · Capture the burner itself in visual parity runs. | Teto only |

## Pack workarounds

| Fix / area | Teto commits | Extract | Compared revision · reproduction and evidence | Upstream PR / status |
|---|---|---|---|---|
| Server displays | `ed54b1c1` `072e6195` `dfc923e5` | Fly MixinPlugin, ReiBrewingDisplayMixin, ReiCookingPotDisplayMixin | Cumcraft `2c7984e9` · Historical REI 26.3.824 + Farmer’s Delight 3.6.30: 281 errors → zero. Current REI 26.3.825: 279 brewing errors per boot → zero with guard. Farmer’s Delight 3.6.31 needs no cooking fix. | [REI #2104](https://github.com/shedaniel/RoughlyEnoughItems/issues/2104) · version gated |
| VMP tracking | `9a20d762` `cfb0a8c1` | Sable fabric.mod.json, scripts/cumcraft.py | VMP beta.7.238 replaced tick hook. Metadata opt-out restored both boots with disk setting true. | [VMP #124](https://github.com/RelativityMC/VMP-fabric/issues/124) · fallback |
| Client staging | `a22e85e7` `18b3dab9` `16935550` `480f7793` `8bed4c73` | scripts/cumcraft.py | Cumcraft `a6f4aef` · 70 shaderless / 69 Iris mods staged; nine Python tests. Sodium shader change `6b2732bcf0`: pin 0.9.3-beta.1 for Iris, omit BBE, MoreCulling and Sodium Extra. Reject mixed pins. | Opt-in only |

## Upstream sharing

Check current upstream commits and PRs first. Start on the recipient branch; use `git cherry-pick -x` for isolated fixes. For mixed commits extract only named files; for ports use the matching `.suite/<name>` diff. Rerun the same reproduction on both builds before claiming improvement. Link the PR or superseding commit here. Keep deployment config, reserved assets and unrelated test wiring out.
