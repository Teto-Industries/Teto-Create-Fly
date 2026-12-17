Run heavy builds, tests, and Minecraft launches on the `desktop` SSH host, not on the local machine. For GPU rendering/shader tests or FPS benchmarks on `desktop`, use the RX 7700 XT via headless `sway` on `/dev/dri/renderD128` (do not set `DRI_PRIME=1`, which selects the iGPU) rather than software `llvmpipe`.

Spend about 70% of verification and bug discovery on gameplay (multi-ship multiplayer soaks, working machines and piloted flight, full Cumcraft client/server packs, copied-world migration and rollback) and 30% on focused static review. Only confirmed HIGH defects block review: crashes, item or data loss, duplication, broken or invisible mechanics, leaks, threading corruption or hidden workarounds. Don’t spend fix cycles on unreproduced MEDIUM/LOW hypotheticals.

Test at realistic multiplayer scale, not just toy fixtures. Small contraptions without lights, fluids, or active machinery at low render distance do not validate server TPS, bandwidth, or client FPS; benchmark real-sized moving structures (500–1,000+ blocks with lighting, Create kinetics, blockstate updates, and fluids) under Sodium + Iris.

Never assume a port feature works because it compiles or Ponder/unit tests pass. Before claiming parity or debugging symptoms in `.suite/sable` or `.suite/aeronautics`, check Gradle `exclude` lists, mixin configs, and stubbed classes to verify the code is actually compiled and active.

Do not ship per-block CPU fallbacks or leave high-severity findings from review agents unresolved. Fix root causes at the owning layer (e.g., incremental sync instead of full-chunk resends, GPU section meshes instead of per-block moving-block rendering).

Keep [docs/fixes.md](docs/fixes.md) current for every fix, backport or upstream sync involving Teto Create Fly, LyXith's Aeronautics or Sable. Record the compared revision, reproduction, test evidence, owning repo, Teto commit and upstream PR/status. Separate pack workarounds from fixes. Only claim an improvement after comparing the same case on both builds.

Keep each shareable fix in its own commit with its regression test. Keep unrelated integration changes and ledger updates separate so fixes can be cherry-picked. For external ports, export the patch per GOAL.md and identify the upstream files to extract. Check for an existing upstream fix or PR first.
