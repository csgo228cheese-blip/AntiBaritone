# QA harnesses

These Node.js scripts drive mineflayer bots against a local Paper test server with AntiBaritone,
PacketEvents and RCON enabled. They are development and validation tools; none of them is packaged in
the plugin jar.

## Setup

```
cd tools
npm install
```

Connection defaults match the reference test setup (`127.0.0.1`, game port `25612`, RCON port `25613`,
RCON password `abtest`, Minecraft `1.21.11`). Override them with `AB_HOST`, `AB_PORT`, `AB_RCON_PORT`,
`AB_RCON_PASS` and `AB_VERSION`. The bots assume a superflat grass world whose surface is at `y = -60`.

## Scripts

| Script | Purpose |
|---|---|
| `ab_legit_suite.js` | Legitimate-player negative suite: long straight walking, mouse-look walking, face-centre mining and placing, strafing, sprint-jumping and digging down. Exits non-zero if any strike or non-zero score appears. |
| `ab_bot_baritone.js` | Synthetic Baritone invariants (block-centre mining, 26° traverse mining while sprinting, placement at local `y = 0.25`) for end-to-end packet-to-alert checks. Not a real client; real Baritone captures live in `src/test/resources/records`. |
| `ab_load_bots.js N seconds` | Spawns N walking bots without Baritone to generate server load. |
| `ab_profile.js N seconds` | Same load plus `/antibaritone status` sampling every 5 s into CSV columns `elapsed_s,sessions,evaluated,alerts,avg_us,tps,mspt`. |
