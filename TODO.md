# TODO

- [x] Essentials: only `/mute`, `/unmute`, `/invsee`, `/fly` and `/vanish`
- [x] Skript
- [x] DeluxeMenus
- [x] TAB
- [x] PlaceholderAPI
- [x] NewLogin
- [x] Multiverse-Core
- [x] Multiverse-Inventories

## Join flow

```
Bedrock (verified by floodgate) ───────────────┐
Java, /premium on (verified by Mojang) ────────┼─→ lobby ─→ compass menu ─→ survival
Java, everyone else ─→ limbo: register/login ──┘
```

- [x] Limbo world where unauthenticated players wait; nothing works there except `/register`, `/login` and `/premium`
- [x] `/register` and `/login` send the player to the lobby
- [x] `/premium`: opt-in from the limbo for unregistered names, or after `/login`. The next join must pass Mojang
      verification before it is saved
- [x] Premium players skip the limbo; a client that fails Mojang verification cannot use their name
- [ ] Bedrock players go straight to the lobby (written, not yet tested with a real Bedrock client)
- [x] Lobby compass that opens the game mode menu; it cannot be dropped or moved
- [x] Menu entry for survival: last survival location, or the world spawn on the first visit
- [x] `/lobby` with a 5 second wait that moving or taking damage cancels, and `/volver` back to survival
- [x] Falling off the lobby returns the player to its spawn
- [x] Survival ends 20000 blocks from 0 0 in every direction (2500 in the nether)
- [x] Items on the ground in survival are removed every 10 minutes, with warnings 60 and 10 seconds before
- [x] The plugin loads the lobby, applies the rules of each world, and keeps lobby and survival inventories apart

Constraints: a single Paper server, no proxy, and no changes to the launcher. Premium verification runs inside
the plugin with Paper internals, isolated in `PremiumGate`. If an update breaks it, premium players use their
password until it is fixed.
