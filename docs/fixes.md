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

**Local integration, not gameplay fixes:** `e953b937` runs shared Create regression tests with and without the ports; `c02c2d4d` / `4d0655d0` split releases; `1ac46b3a` pins source builds, wires our jars and adds the glued barrel/shaft test; `6c9e783e` adds isolated restart checks. Disabling VMP optimized tracking is a [pack workaround](migration.md), not a Sable fix.

## Incoming changes and sharing

- **Fly:** review `ed28c303` (GUI fire), `0bd8817c` and `e3618e9d` (IME), `b38eedc0` (Ponder belt casing), `c9881703` (RRV). These are not in our baseline. RRV and the outstanding REI brewing errors are different integrations.
- **Ports:** check new commits since the two pins in `scripts/dev`. Compare with the matching patch before moving a pin. Mark superseded rows with the upstream commit and remove redundant code after retesting.
- **Outbound:** start from the recipient's branch. For standalone fixes use `git cherry-pick -x <sha>` when history is available. For the mixed drain fix, extract `git diff 1ac46b3a^ 1ac46b3a -- '*/ItemDrainBlock.java'` and apply it in a clean Fly checkout. For ports, use the patched `.suite/<name>` diff for just the relevant upstream paths. Review dependencies, rerun the reproduction and link the public PR here. Never send our deployment config, reserved assets or unrelated patches.
