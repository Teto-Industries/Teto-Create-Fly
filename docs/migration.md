# Cumcraft → Create Fly + Sable suite

**Prefer a new world.** Create Fly warns that loading old saves can lose data. This is a staging procedure, not a save converter or a compatibility guarantee.

## Disposable instances

On the isolated Linux host with Java 25, Python and GNU timeout, `scripts/stage-server /path/to/cumcraft/mods.json` builds the jars and runs fresh and restart smoke tests. Review Minecraft's EULA first: it uses the upstream test task's acceptance flag. It prints a temporary directory, keeps it for diagnostics and returns failure on logged errors, including REI display failures (zero on the patched server pack). This exercises an empty staging world, **not** a migration.

From the Create-Fly checkout, use Python 3.9+ and a trusted, flat `$SUITE` directory of standalone Fabric release jars: Sable, Simulated, Aeronautics, Offroad and any unbundled dependencies. No sources, combined bundle, second Create or duplicates of manifest mods. Use matching Create builds on both sides; the server classifier lacks client classes even though its metadata says `*`.

```sh
stage=$(mktemp -d)
base=build/libs/create-fly-26.3-6.0.9-3
python3 scripts/cumcraft.py --side server --create "$base-server.jar" \
  --suite "$SUITE" --output "$stage/server"
python3 scripts/cumcraft.py --side client --profile low --create "$base.jar" \
  --suite "$SUITE" --output "$stage/client"
```

- Default `--manifest ../cumcraft/mods.json`. Both pinned `create-fly-*` variants are skipped. Downloads must match size, SRI SHA-256, SHA-512 and SHA-1. Local jars are trusted; record their hashes and source revisions. Only top-level active Fabric IDs are checked for duplicates, not nested dependencies or version ranges.
- Clients require `low`, `dh-opengl` or `voxy-opengl`; disabled entries retain `.jar.disabled`. Server defaults to all server entries like Nix with BlueMap enabled (both DH and Voxy bridges); `--profile` narrows this for isolated tests. Fresh clients get PresenceFootsteps and Tweakeroo config placeholders. No Nix hooks, managed configs, BlueMap extras, resources or shaders are installed. Supply the verified `client/pack.json` shader zip for DH.
- Each output must be new. Use it as the actual working/game directory with Fabric's default `mods/`, **not** production's `-Dfabric.modsFolder=.cumcraft-mods`. Supply the launcher separately; review the EULA yourself. No world is copied. First server start generates `cumcraft-staging`; whitelist test accounts via console and connect to `127.0.0.1:25575`. Isolate mod ports, credentials, databases and map paths too; loopback properties cover Minecraft only.

## Offline rehearsal

Restore a separate snapshot, verify the files, then use independent writable copies for rollback and upgrade. With the servers stopped, run `python3 scripts/check-world.py ORIGINAL COPY` with nbtlib installed. Do not expect byte-identical player data after players join.

Snapshot `b0ecd595` (23 GB): checksum-verified copies booted and saved in loopback-only namespaces. The rollback ran Cumcraft Create Fly 6.0.9-3.1; the candidate ran the local suite, saved, stopped and restarted. Both retained 111 player files byte-for-byte, two Create data files as NBT and all 2,955,203 occupied region slots in 7,900 nonempty files. The source also had 4,575 zero-byte placeholders. Both logged an expected offline Modrinth access error. The rollback also logged 281 REI failures; neither candidate boot logged one.

A second rehearsal used two fresh verified copies, Cumcraft’s five managed config files and the VMP exception on the candidate. A read-only region survey identified 17 overworld chunks containing Create block entities. Both stacks force-loaded them for 200 ticks, saved, restarted, and ran 200 more ticks. All 503 block entities, including 261 Create machines across 35 types, retained their positions and IDs. Old and new stack payloads matched after accounting for 142 false ConnectedToExtraKinetics flags, nine zero SimVents fields and one reordered packager LastSummary with all 219 entries intact. Alpha 3 repeated the two 200-tick windows on a fresh verified copy with the published, hash-checked server JARs. It retained the same 503 block entities and inventory contents as the old stack (also eight cleared NeedsSpeedUpdate flags). Selected entity checks across all three dimensions retained 41,970 UUIDs including 33,466 carts. The changed mounted contraption lost a transient WorkingPos on both stacks. One rail graph, no saved trains. No authenticated join or live services. Disposable copies were removed; keep the snapshot private.

## Compatibility gates

Pin Minecraft **26.3**, Fabric Loader **0.20.1**, Java **25**. Cumcraft provides Fabric API **0.168.0+26.3** and Forge Config API Port **26.3.1**. The suite targets Create ≥6.0.9-1 and Sable 3.x; Simulated needs Team Reborn Energy ≥5.0.0 (normally nested). Check packaged metadata and Loader logs. Matching `create` IDs and versions do not prove mixin/API compatibility; Cumcraft currently pins different client/server revisions (3.2/3.1).

**VMP compatibility:** Leave the managed `config/vmp.properties` unchanged. Optimized tracking replaces Sable’s entity tick hook. VMP beta.7.238 now reads Sable’s incompatibility declaration and disables this option at runtime. Confirm the VMP warning naming Sable on both boots; the stored setting remains true. Measure the cost before rollout. The staging world must be fresh after a failed first boot. Do not retry on a half-written save.

**Voxy:** Stage the Iris trial with `--side client --profile voxy-opengl --voxy-with-iris`: Voxy 0.2.20-beta, Sodium 0.9.3-beta.1, Iris 1.11.7 and EuphoriaPatcher 1.11.7. Supply the verified Complementary zip and pack defaults. The trial replaces either the legacy Sodium 0.9.2 or the current beta.3 manifest stack. It omits Sodium Extra, BBE and More Culling. The shaderless trial still expects the legacy manifest. Stable Sodium 0.9.4 rejects Iris ≤1.12.0 and Voxy rejects ≥1.12. Never bypass Loader. Test `low` and `dh-opengl` separately. Test dedicated join/rejoin, two observers, minecart rotation, train travel, assembly/disassembly, physics across chunk unload, save/stop/restart and recovery. Reject missing registries, mixin failures, desync, lost blocks or inventory. Rehearse production config and integration differences separately before rollout.

## Existing world: clone only, then cut over

1. Record launcher flags, exact mod/config hashes and deployment generation. Resolve the real save from server working directory, `level-name` and any launcher overrides. Inventory dimensions, players, train networks, contraptions and known coordinates. Park trains and disassemble moving builds where feasible under the **old** stack.
2. Close access, disable automatic restarts, issue `save-all flush`, then `stop`; wait for process exit. Take an immutable, checksummed snapshot of the **entire** save (including all dimensions, datapacks, player and mod data), server state/config, external mod stores and old binaries. Verify a separate restore boots with the old stack; never boot the snapshot itself.
3. After fresh-world tests pass, generate another unused server instance. Before first launch restore a writable **independent copy** of the snapshot save at `server/cumcraft-staging/` with `level.dat` directly inside. No hard links, links back to production, shared databases or merging with a generated save. Restore isolated copies of required config/state. Keep the same authentication and UUID mapping.
4. Repeat the gates above on the clone. Compare inventories, dimensions, machines, storage, schedules and train graphs against baseline before and after restart. Stop on discrepancies or missing-data prompts; never force-load. If production resumed during rehearsal, freeze again and repeat from a fresh snapshot.
5. Promote only a validated independent instance with matching deployment mods/config and intended save path. Keep ingress closed through smoke checks. Retain the stopped original and snapshot. **Rollback:** close access, stop the candidate, quarantine its entire state, switch back to the untouched old instance or restore the complete matching snapshot and old deployment into empty paths. Verify hashes, UUIDs, builds and logs before reopening. Never downgrade an upgraded save or just remove the suite. Post-cutover progress will be lost on rollback.
