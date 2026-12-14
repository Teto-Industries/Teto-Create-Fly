# Fixes and upstream status

This is the list of differences we maintain, not a claim that every upstream release has these bugs. Compare the same reproduction on both builds before describing a player-visible improvement. [Test matrix](parity.md) · [Desktop results](../GOAL.md#desktop-handoff--first-integration)

## Create Fly

Base: [ZurrTum/Create-Fly `580caaa4`](https://github.com/ZurrTum/Create-Fly/commit/580caaa4), 26.3-6.0.9-3. Compared through [`c9881703`](https://github.com/ZurrTum/Create-Fly/commit/c9881703) on `26.3`. The first three fixes came from Cumcraft. PR status is a snapshot, not evidence of acceptance.

| Teto commit | Difference and reproduction | Evidence / upstream status |
|---|---|---|
| `bfe24c4a` | With minecart improvements enabled, disassemble a moving cart on a Cart Assembler. It should stop at the assembler instead of overshooting. | [#417 open](https://github.com/ZurrTum/Create-Fly/pull/417). Retest both minecart modes. |
| `6245ca70` | Right-click an assembled deployer empty-handed. Its held tool should return once instead of disappearing when the fake player is replaced. | [#418 open](https://github.com/ZurrTum/Create-Fly/pull/418). Retest with a damaged, enchanted tool. |
| `05ec48a0` | Leave tracking range and return to a moving contraption on straight rail. Keep spawn yaw instead of turning back to assembly direction. | [#421 open](https://github.com/ZurrTum/Create-Fly/pull/421). Retest with a late observer. |
| `1ac46b3a` · `ItemDrainBlock.java` only | A bucket dropped onto a moving drain reaches the drain at the contact block, not the item's world coordinates. | `itemDrainAcceptsThrownBucketOnSubLevel` failed before and passed after. Candidate: check ordinary drains for double insertion and test without Sable before submitting. |
| `253e12a0` | Clear a smart chute holding seven ingots and a filter. Previously the cargo remained. | `smartChuteClearsCargoAndFilter` failed before, passed after. Fly candidate; restores the 6.0.10 parent clear call. |
| `cb7d2588` | Open a white postbox, replace it with an open red one, close the old menu. The stale callback overwrote the replacement. | `closingRemovedPostboxDoesNotChangeReplacement` failed before, passed after. Fly candidate related to #8759; this tests replacement, not duplication. |
| `bb14fa73` | Open a distant empty clipboard. The screen stayed active and crashed on the next save. | `ClipboardClientGameTest` reproduced the null content crash, passed after. Fly candidate (#10185); extract the two production paths separately from the suite test. |
| `127268c8` | Create 6.0.10 reach: place a threshold switch 26.5 blocks away and change base reach from 4 to 8. | `blockConfigurationRespectsPlayerReach` rejects the first update and accepts the second, standalone and integrated. Train relocation and curved track interactions still need in-game checks. No PR. |
| `90781c7f` | Create 6.0.10 Ctrl, Shift and Alt bindings. Observe Shift and sneak together, then unbind Shift. | `ModifierClientGameTest` passed in the rendered suite. Check physical keyboard and mouse remaps separately. No PR. |

## Aeronautics and Sable

Compared against [LyXith/create-aeronautics-fly `943753a3`](https://github.com/LyXith/create-aeronautics-fly/commit/943753a3) and [LyXith/sable-port `113035f3`](https://github.com/LyXith/sable-port/commit/113035f3). Unnumbered rows originate in the mixed integration commit `1ac46b3a`. Extract the named source changes from the corresponding [port patch](../ports), not the entire commit.

| Target and source | Difference | Evidence / upstream status |
|---|---|---|
| Aeronautics · `SimArmInteractions`, `AeroArmInteractionPoints` | Adapt portable engine and mounted cannon inputs to Fly's separate capacity query and count-limited insert API. | Compiles against our Fly; test partial stacks and non-mutating capacity queries before proposing. Check the recipient's arm API first. |
| Aeronautics · `WorldSectionElementImplMixin`, `PonderUIMixin` | Target Fly's combined rotation and pose-level scale calls. Stale hooks crashed the client. | Packaged client reached the render loop after both fixes. Check multi-axis Ponder rotation and shadows visually; candidate for matching Fly versions. |
| Aeronautics · `src/gametest`, `SkullRenderProbe` | Restore 26.3 fixture decoding, batch isolation, entity and client test APIs. Remove references to missing probes and tests. | 77 server tests discovered. Two fixtures varied on repeat; see slope fix below. Test infrastructure, not restored coverage of absent cases. |
| Sable · `SubLevelAssemblyHelper` | Prevent pending sand support checks from detaching supported sand or uprooting an assembled cane base. | Both preservation cases failed before and passed after; unsupported pillar still falls. Candidate for **Sable**, not Create Fly. |
| Sable · `5063a69b` · `MassData` | Reject positive mass without a center, as in official 2.0.6. | `positiveMassRequiresACenter` failed before, passed after. Sable port candidate. |
| Simulated · `9a90851a` · swivel base and plate | Restore the parent link when the stationary plate has coordinates but no UUID. Match actual blocks, not deferred registry holders. | `swivelRestoresTerrainPlate` failed before, passed after. LyXith candidate. Tests first tick with restored fields, not a full restart. |
| Simulated / Aeronautics · `c9737cb2` | Apply the same block identity fix to docking, merging glue, spring adjustments, auger inventory and the hot-air scene. | Logged holder=false, direct=true on the swivel. Powered/unpowered docking test passed; other callers need individual checks. LyXith candidate. |
| Aeronautics tests · `2fae07e7` / `22b53465` | Reset inherited client velocity between scenes and close the dedicated connection before singleplayer. | Slope went from 0.024995 blocks to zero; both belt scenarios passed. LyXith test fixes, not gameplay changes. |
| Offroad · `d88ae2db` · TireLike / WheelMountBlockEntity | 1.3.3 minimum tire friction. Decode a legacy tire and a tire with a 0.75 minimum. | `minimumFrictionFloorsWheelDamping`: 0.1 vs 0.75 on zero grip, 1.25 unchanged. No road trial or PR. |
| Sable · `c98d2da4` · SubLevelHoldingChunkMap | Disassemble a saved assembly, then stop the server. | `scripts/restart` reproduced “Body has been removed” on shutdown. Three JVMs passed after the fix, including cargo, glue and no orphan body. No PR. |
| Both ports · `41f3b9de` · AllHandleMixin | The old distance injections no longer match Fly after `127268c8`. Sable already projects player reach. | Integrated startup and reach regression pass. Teto integration only; depends on the Fly change. |
| Simulated · `9472f4df` · SimBlockEntityConfigurationPacket and both subclasses | Replace a configured sensor with a motor and send pending settings. | `staleAltitudeSettingsIgnoreReplacement`: ClassCastException before, ignored after. Receiver shares the check. 1.3.3 backport, no PR. |
| Simulated / Aeronautics · `0963e3e3` · linked_typewriter, NameplateChangeNamePacket, LevititeCatalystCrystallizationPacket | Unload the target before the update arrives. Check loaded state before lookup and key-save range. | 1.3.3 source backport; integrated suite passed. No direct unload test or PR. |
| Simulated · `35f5dc05` · HoneyGlueEntity | 1.3.3 excludes invulnerable honey glue from explosion processing. | `honeyGlueSkipsExplosionProcessing` failed before and passed after. No timing claim or PR. |
| Aeronautics tests · `d71fa216` · PonderStructureGameTest / DeferPonderPlacement | Snapshot a drill across a chunk boundary. Block entities could tick before GameTest tick zero. | `air3.log` lost an oak plank. Atomic placement and inspection passed 94/94 five times with unchanged expected states. Test-only, no PR. |
| Aeronautics / Offroad / Simulated · `b3588fa0` · Fabric initializers | Configs captured empty stress defaults before block registration. Drive an andesite propeller at −256 RPM. | `addonsRegisterKineticStress`: propeller/swivel/wheel impacts 0/4/0 → 4/4/16. Packaged propeller stress 0 → 1,024 SU, same as NeoForge 1.3.3. `96/96` suite passed. No PR. |
| Sable · `b47662af` · SubLevelPhysicsSystem | Remove an assembled shaft while physics is paused. The buoyancy map kept the body until another simulation step. | `pausedRemovalReleasesBuoyancyState` failed on tick 5 before and passed after lifecycle cleanup. Avoids a guard map sweep per substep. No PR. |
| Sable · `371de10a` · SubLevelTrackingSystem | Track an unchanged plot for ten client ticks, then simulate an extra synchronization key. | `LateJoinClientGameTest` measured 10 redundant reconciliations before, zero after, and one cleanup for the stale key. No claim about overall TPS. No PR. |

**Pack compatibility, not Create mechanics:** Cumcraft `2c7984e9` on dedicated servers only. REI 26.3.824 called a client tooltip method in 279 brewing displays ([REI #2104](https://github.com/shedaniel/RoughlyEnoughItems/issues/2104), workaround `ed54b1c1`). Farmer’s Delight Refabricated 26.3-3.6.30+refabricated passed a missing container for cabbage rolls and dumplings (`072e6195`). No PRs. Staging and restored-world control: 281 display failures vs zero on the patched stack. Retest without each workaround before updating these pins.

**Test coverage:** `86a88746` checks assembled propeller lift; `29bd76ab` and `bdc10e3d` check motor reversal and both airflow directions against [reference observations](parity.md); `8b182d94` extends the restart test to a terrain bearing with a moving plate. `9f893305` adds a moving parent and plate. `fd5f82a6` checks late join, targeting and disassembly; `c743342a` measures repeated cargo assembly. `f5cf6122` compares stopped saves. These are Teto checks, not fixes.

**Client staging:** `a22e85e7` handles multiline descriptions and fresh PresenceFootsteps / Tweakeroo defaults in the same manifest. Stock Voxy pins fail Loader resolution; `--voxy-without-shaders` passed the production client smoke test. Six Python tests passed. Pack experiment only, no upstream PR.

**Local integration, not gameplay fixes:** `e953b937` runs shared Create regression tests with and without the ports; `c02c2d4d` / `4d0655d0` split releases; `1ac46b3a` pins source builds, wires our jars and adds the glued barrel/shaft test; `6c9e783e` adds isolated restart checks. Disabling VMP optimized tracking is a [pack workaround](migration.md), not a Sable fix.

## Incoming changes and sharing

- **Fly:** review `ed28c303` (GUI fire), `0bd8817c` and `e3618e9d` (IME), `b38eedc0` (Ponder belt casing), `c9881703` (RRV). These are not in our baseline. RRV and the outstanding REI brewing errors are different integrations.
- **Ports:** check new commits since the two pins in `scripts/dev`. Compare with the matching patch before moving a pin. Mark superseded rows with the upstream commit and remove redundant code after retesting.
- **Outbound:** start from the recipient's branch. For standalone fixes use `git cherry-pick -x <sha>` when history is available. For the mixed drain fix, extract `git diff 1ac46b3a^ 1ac46b3a -- '*/ItemDrainBlock.java'` and apply it in a clean Fly checkout. For ports, use the patched `.suite/<name>` diff for just the relevant upstream paths. Review dependencies, rerun the reproduction and link the public PR here. Never send our deployment config, reserved assets or unrelated patches.
