# ParadoxAuth

Two jars: `velocity` (premium check, stable UUIDs) goes on the proxy; `paper` (dialogs, passwords, sessions) goes on BOTH Folia servers.
Not yet compiled or run. Test on a copy before going live.

## Build
1. Create a private GitHub repo and upload this folder's contents, including `.github`.
2. Actions > build > Run workflow. Download the `jars` artifact. If it fails, send the log back to Claude.

## Install
1. Back up both worlds and player data. Turn the whitelist ON.
2. Database: create one MariaDB/MySQL database both servers can reach (HuskSync needs MySQL and Redis anyway).
3. Velocity: put the velocity jar in `plugins/`. In velocity.toml:
   `online-mode = false`, `player-info-forwarding-mode = "modern"`, and list both servers under [servers].
4. DNS: point `play.` and `cracked.play.` (cracked.play.paradoxdomain.com) at the proxy.
5. Each Folia server: server.properties `online-mode=false`; config/paper-global.yml `proxies.velocity.enabled: true`,
   `online-mode: false`, `secret:` = contents of the proxy's forwarding.secret. Keep that secret private.
6. Remove AuthMe and AuthMeUI. Put the paper jar in each `plugins/`, start once, stop.
7. In plugins/ParadoxAuth/config.yml set `database.type: mariadb` and the SAME credentials on both. Start both.
8. Join via play.paradoxdomain.com. Test: premium first join, cracked register, wrong password x5, Cancel, border transfer.
9. Turn the whitelist off only after existing players have set passwords.

Bedrock: install Geyser + Floodgate on the proxy.

## Known flaws, edge cases and trade-offs
- AuthMe accounts are NOT imported. Until each old player registers, anyone using their name could claim it: keep the whitelist on.
- Passwords are visible while typed; vanilla dialogs have no masked field. /changepassword arguments may be logged by the server.
- Dialog timeout is 90s. Clients without dialog support (pre-1.21.6) are disconnected, never let in.
- Premium names on play. require Microsoft login. A cracked user of such a name gets an "invalid session" error and must use cracked.play.
  A non-owner whose cracked name matches someone's premium name cannot register unless an admin runs changepass.
- If Mojang's API is down, new Java logins are refused (fail closed).
- Offline UUIDs keep inventories and ender chests the same either way. A Microsoft name change = new UUID = new data.
  Existing data under Mojang UUIDs (if a server ever ran online mode) needs migrating.
- The first verified premium owner of a name takes over any existing cracked account with that name.
- Recovery: lost Microsoft account > join via cracked.play with backup password. Hacked: /authadmin changepass, then unlink.
  Unlink does not stop the Microsoft account logging in again (it re-links and sets a new password). Ban or whitelist-remove if stolen.
- Every new cracked join asks for the password. Only switching servers on the same connection is silent.
- Shared IPs (school, dorm): raise with /authadmin setiplimit. Lockouts are temporary but can affect everyone on that IP.
  Anyone can lock a name for 15 minutes by guessing wrong (premium owners are unaffected).
- IPv6 is grouped by /64. The IP limit can race slightly if two servers register at once.
- Permission-based limit bypass isn't possible pre-world, so it is a name list in config.yml.
- Server switching shows Minecraft's short loading screen; only the password prompt is removed.
- SQLite and database outages: players are refused, not let in.
