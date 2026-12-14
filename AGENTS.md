Run heavy tests and launch Minecraft for inspection on the `desktop` SSH host, not on the local machine.

Keep [docs/fixes.md](docs/fixes.md) current for every fix, backport or upstream sync involving Create Fly, LyXith's Aeronautics or Sable. Record the compared revision, reproduction, test evidence, owning repo, Teto commit and upstream PR/status. Separate pack workarounds from fixes. Only claim an improvement after comparing the same case on both builds.

Keep each shareable fix in its own commit with its regression test. Keep unrelated integration changes and ledger updates separate so fixes can be cherry-picked. For external ports, export the patch per GOAL.md and identify the upstream files to extract. Check for an existing upstream fix or PR first.
