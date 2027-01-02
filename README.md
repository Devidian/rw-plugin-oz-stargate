# OZ Stargate

Requires Rising World 0.9.4.5 and OZ Tools 0.42.0. Finished or interrupted sounds are cleaned up per player. Gate operation remains independent of playback. The shortcut starts hidden unless a preference is saved.

The DHD keeps a local address-book fallback from the world database when Stargate network consent is absent or the relay cannot return a current snapshot. Local gate addresses do not depend on the player's optional network permission.

**Build baseline:** JDK 25 (`--release 25`) and the bundled Rising World PluginAPI 0.9.4.5 JAR.

Players can hide the Stargate shortcut in the plugin settings. It remains visible by default.

Rising World Stargate plugin adapted from `rw-plugin-maven-template`. Players travel through local gates or, when administrators enable it, between trusted servers. The Tools UI, JSON settings, DE/EN i18n, Info/Status, optional bridges, and single-listener entry point remain in place.

Three gold figures mark faction grants. Administrators can enable **Show all local gates** in personal settings (off by default). An eye marks extra local destinations. Dialing those gates leaves the address book unchanged until you enter the destination DHD chunk. The entry star is independent of these markers.

The sector DHD opens on the local gate. Drag to pan and use the mouse wheel to zoom.
Choose a world without changing your destination. Cyan marks the source, gold the
target, and a star an entry gate. The dashed square extends the configured number of
sectors on each axis, including its corners, clipped at the world limit.
Toggle the world list or floating legend with the map buttons. Press Escape
to close the DHD. The countdown turns red for the final ten seconds. Question marks reveal nothing about gate occupancy.
The independent fallback can still find a gate beyond that radius. Select gates
without coordinates in the bottom strip. Older relays may leave their world unknown.

Personal names take priority over aliases and addresses. Click the destination heading
to edit its private name. Manual input selects a destination before dialing. The
PluginAPI has no direct client clipboard method. The copy buttons open a prefilled
field for selecting text and pressing Ctrl+C. Edits are discarded. Streamer mode
requires confirmation before revealing the address in this field.

Faction members can share an individually learned address or the learned addresses
of the displayed world, including gates without coordinates. The world button
adds missing shares. Once all eligible addresses are shared it revokes your
shares in that world. Revoking local shares also disables automatic local
sharing. Your book and other members’ shares are preserved.
Remote grants require network consent and stay scoped to the current network and
faction. The legacy automatic share-all setting continues to cover local gates only.
Switch to the legacy DHD or change world-list visibility in personal settings.

## Inventory custody

Admins can use `/sg pack`, `/sg unpack`, and `/sg recover`. Packing serializes inventory **and worn clothes** into world-local SQLite before removing them. Unpacking requires empty inventory and clothes and consumes the stored set once. Interrupted states remain blocked until recovered. Legacy copy-only snapshots cannot be unpacked.

## Gate discovery (phase 2)

The DHD uses the configured success chance while a regular local discovery site is available. If every known local source has run out of sites, the same action can reveal an accessible gate already discovered in this world by another player. The choice is random, with priority for gates that have further sites. The fallback skips the probability roll and keeps the normal cooldown. A failed roll never opens the fallback. Personal discoveries, visible local shares and the current source count as known. The local address book keeps discoveries available offline. Relay-only entries cannot establish prior discovery.

### Local NPC travel

An open local outgoing gate checks the movement reported by NpcEnterAreaEvent immediately. The exact aperture also applies to the last movement on exit. Nearby positions sampled every 100 ms cover movement inside the rectangular area of a rotated gate and missed events. The same guard prevents duplicate transfers from synchronous area callbacks and sampling. Living mobile NPCs, including unmounted horses, move in place. Ridden mounts remain entirely under the existing player travel workflow.

PluginAPI 0.9.4.5 exposes void position and rotation setters. An unconfirmed move is logged and requires a fresh crossing before another attempt. A crossing with no native event and no sampled movement can be missed. The local workflow never creates or deletes an NPC.

Admins can use `/sg registerGate` at their current position and `/sg unregisterGate <ID>`. All players can use `/sg gatelist` and `/sg dial <target ID> [source ID]`. The source ID is optional only when exactly one local gate exists. The relay owns globally visible gate IDs; world-local SQLite keeps coordinates and orientation. An established wormhole has a one-minute travel window.

Remote gate transitions and their animation timestamps are tracked on the game server thread. Relay requests, transfer custody and local gate state keep their existing owners.

`settings.<world>.json` contains `relay.url`, the required `relay.advertisedHost` (reachable IPv4 or DNS name), optional `networkCode.override`, `networkCode.trusted`, and `forbiddenActions.ChangeGameMode` (default `true`). The trusted code is written by the relay response and shown read-only in the admin workflow. The computed network code includes the forbidden-action flags; it is a routing value, not a secret. The default relay URL is `wss://rw-sgn.omega-zirkel.de/ws`. Use the relay only with a controlled group of trusted servers behind TLS.

### Automatic compatibility profile V2

Legacy automatic grouping remains the default. Enable `networkCode.automaticV2`
in the Stargate admin settings once the relay supports V2. A nonempty
`networkCode.override` has precedence. Before switching, use the admin command
`/sg compatibility` to see the normalized fields, any unavailable values,
and the prospective V2 code.

V2 uses the game mode, Stargate's game-mode change restriction,
blueprint resource requirement, loaded-world ore availability and crafting
progression. The dedicated server's mode and the saved world mode must agree.
The plugin reads only the saved mode from the game-owned world metadata
database, using a read-only connection. The `World_GameMode` property sets the
mode when a world is created. For ore, the loaded-world API supplies the
effective availability. The dedicated runtime supplies the default game mode
and boolean settings when they are omitted from `server.properties`. An
unavailable required value or an unsupported relay prevents automatic V2
registration. Local gates remain usable.

Plugin names and versions, smelting, shared crafting progression, item
durability and server identity are outside the profile. Grouping by the V2
code leaves transfer protocol checks and inventory serialization in the
transfer workflow.

Upgrade the relay first. Pause travel and settle both relay transfer records
and local pending or held inventories before switching profiles. The plugin
can reconnect to its last trusted membership for recovery when custody is
unresolved. Once reconciled, reconnect the plugin to the relay to apply the
selected profile. Gate IDs and Entry Gate selection follow a successful switch.
Discovery rows follow the gates they describe, including when those gate
owners switch at different times. To roll back, first return the participating
servers to their previous routing settings with the upgraded binaries.
Verify membership, Entry Gates and discoveries before downgrading either
binary. Keep consistent backups of the relay database and participating game
and plugin data for the change.

Phase 3A records a player's UID, name, world play time, and permission group per server when the player connects, spawns, or changes group. Admins can inspect available observations with `/sg trust [UID]`. It does not calculate a trust score or move inventory. With `forbiddenActions.ChangeGameMode=true`, attempted game-mode changes are cancelled and show a localized native error dialog.

Phase 3B adds `/sg warp <target gate>` after a successful dial; phase 4 makes it available to all players. Inventory and clothes are secured in a durable SQLite journal, removed and saved before the server-change prompt. The target must claim the transfer before applying it at spawn. Declined or expired unclaimed travel restores source custody; ambiguous partial application requires review. The target's previous inventory/clothes are kept separately and restored on its next ordinary login after return travel. Health, hunger, thirst, and stamina travel within target-supported bounds; permissions and game mode remain local. Basic travel and controlled source-restart recovery passed player acceptance. Phase-4 non-admin travel, cancellation restoration and management/debug access denial also passed player acceptance.

### Password-protected destinations

Set `travel.serverPassword` in the destination's world settings to the
password configured by the Rising World server. The default is empty.
Keep that file private. The password is managed in the file and omitted
from the in-game settings editor. Emptying it removes the relay's copy after
the next successful synchronization. If the game server still requires a
password, native arrivals are then rejected before inventory custody.

Use the upgraded relay over WSS. Supply each trusted participant's own
64-character lowercase hex key through `STARGATE_SERVER_KEY` and register it
on the relay under the server's UUID. The UUID is the Java name UUID of UTF-8
`<advertised host>:<game port>/<world name>`. Keep the advertised host stable
and provision the relay's separate encryption key before enabling credentials.
Sync passwords again if the game's server password changes. A protected transfer
requires an authenticated source and a synchronized destination. Through legacy
relays or peers, ordinary unprotected travel keeps its existing protocol.

The relay shares the password with the authenticated source only for an
accepted player transfer. The plugin resolves the endpoint before clearing
inventory and retains the password in memory only until native redirection or
abort. The source server, relay and native game redirection are part of the trust
boundary. An authorized source operator can obtain the destination password.
Treat every authenticated same-network participant as trusted for that purpose.
The redirection callback reports the player's decision. Arrival and claim still
determine whether the transfer completed.

## Development: local sector ownership

Every registered gate owns its world-local `(sectorX, sectorZ)` address. As an
admin, stand at the intended ring position and look away from its intended
front (toward the back of the gate), then run
`/sg placegate` without an ID. With `network.enabled=true`, the relay reserves
a globally unique ID. In solo/offline mode (`network.enabled=false`), the
plugin creates a 16-character `LOCAL` address usable only within this world.
The plugin commits the ID, sector, lowered model, aligned passage and
an arrival point about 1.2 m in front of the ring together. Arrival faces away
from the ring. `/sg placedhd <ID>` remains a separate optional step. The
existing `/sg registerGate` and `/sg placegate <ID>` commands still support
manual setup and moving an unaligned model. New model placements put the ring
about 1.2 m deeper in the ground; stored older models are unchanged. A second
gate in the same sector is refused. `network.enabled` is off by default, so
local gates and local travel work without a relay. Existing global gates are
kept locally, but require the network to be enabled before removal. `LOCAL`
addresses stay local if the network is enabled later.

## Installation

Requires OZ Tools 0.42.0 and PluginAPI 0.9.4.5. Build with Java 25 and `mvn -B clean package`. Deploy `dist/OZStargate/` to `Plugins/OZStargate/`, preserving `settings.<world>.json` and `<world>.db`.

### Sound themes

The package contains only `audio/silent/` with 17 silent Ogg Vorbis files. Their
durations match the privately supplied reference list; the reference recordings
are not part of the repository or release. Admins can add `audio/<theme>/` with
the same filenames and choose the folder name in PluginSettings. Reopen the
admin settings to see newly added folders. Missing files in a selected theme
fall back to `silent`. Avoid symbolic links and use letters, digits, `_` or `-`
for folder names. `audio.volume` accepts 0–100% (default 70%), and each player
can switch Stargate sounds off in personal plugin settings. Added theme files
survive normal plugin updates when their names do not collide with packaged files.

Required filenames: `dhd_1.ogg`, `dhd_2.ogg`, `gate_roll_b.ogg`,
`gate_roll_c.ogg`, `chevron_out_1.ogg`, `gate_open.ogg`, `open_loop.ogg`,
`shutdown_b.ogg`, `go_trough.ogg`, `dial_fail.ogg`, and `chevron_1.ogg`
through `chevron_7.ogg`. Use Ogg Vorbis mono files. Custom sounds are
administrator supplied content; verify rights before distribution.

## Installation and compatibility

Requires OZ Tools 0.42.0 and the Rising World Unity API 0.9.4.5 baseline. Extract the release ZIP into Plugins, preserving world settings and SQLite databases during updates. Configure OZ Stargate Network 0.7.1 and a reachable advertised game-server address for alias synchronization, network addresses and server-scoped network-code migration. Upgrade the relay before the plugin. Network codes group servers but do not authenticate them. Administrators can use an unpredictable `networkCode.override` to isolate a network. Back up both player and plugin databases before rollback; never restore only one side of an in-flight transfer.

The legacy DHD shows gate aliases by default. Players may choose local or network addresses in personal plugin settings; a known local address is the fallback. The DHD network-gate filter is enabled by default and remembers each player's choice in their plugin settings. Admins can set an alias with the DHD pencil button and mark a gate as a start gate with the confirmed I/O switch. Start-gate flags remain in the world's plugin database and are not sent to the relay.

The DHD star lets an administrator designate one server Entry Gate. Without a
valid selection, the gate in sector 0.0 is selected when available. Deleting the
chosen gate restores that fallback. Players who have allowed network travel
see current network Entry Gates alongside their discovered addresses. A former
Entry Gate remains listed if it was discovered. The star reflects the current
designation. Entry Gate selection is independent of the start-gate switch.

### First spawn and Streamer Mode

New characters arrive at the configured gate exit. A first incoming transfer records its destination only after claim and inventory application. Neither route writes the global spawn.

Choosing wilderness after death redirects that respawn to the first personally learned local gate that still has a placement inside the sector limit. The DHD sector map marks it with a green star at top left and a tooltip. The gold entry star remains independent. Faction grants and admin visibility alone do not count. Without an eligible gate the native destination applies. Beds and tents keep their own destinations.

Existing books use their earliest surviving SQLite row per player and gate as an approximation. The plugin persists discovery order across network changes. A deleted gate yields to the next eligible one. The initial arrival setting only controls first entry. Existing world spawn coordinates are left untouched.

In the Stargate player settings, enable **Streamer Mode** to replace addresses with personal names, aliases or numbered unnamed entries. It starts disabled. DHD selection still uses the original destination. Enable it before broadcasting because earlier chat messages and external recordings cannot be recalled.

Automatic entry and incoming travel use the native loading screen with the selected video, image or off setting. Loading ends with the native spawn event, independently of clip duration. Local travel retains its HUD.

Admin PluginSettings control Discovery cooldown in minutes (default 5), an admin cooldown exemption (off), and first arrival. **Spawn new players at Stargates** is enabled by default. Turn it off to use the native initial spawn for ordinary new players without the Stargate loading video. With Stargate spawning enabled, turn off random arrival to use marked start gates, with the sector 0,0 gate as a fallback. Incoming cross-server travelers still arrive at their transfer destination. OZ Events can record external travel, internal travel, discoveries and network status. Status messages omit the network code. Reopen the settings after changing values to refresh displayed options.

On a fresh installation with no gates, the plugin searches the sector of the
server's global default spawn for one suitable site and creates a gate with a
DHD. It uses the same terrain and clearance checks as Discovery, and retries
in bounded background batches if no site or relay connection is available.
Existing installations are never seeded later after their gates are removed.
The new address is learned only when a player reaches its DHD.

## Gate travel

The gate, DHD and wormhole use their Windows/Linux/macOS AssetBundle visuals.
A saved `gate.assetMode` value from 0.7.0 is ignored; no world-data migration is
needed. If a required bundle is missing or fails to load, rendering is suspended
and the render service logs the error.
The four optional platforms are placed with a gate from the
administrator's **Plattformen** radial submenu at the aimed floor point.
Their original source files remain outside the plugin; the package contains
derived runtime bundles, textures and source notices only.

One gate per sector supports local travel by default. An administrator can
place or move a gate with its DHD, place either separately, or remove both from
the radial menu. A networked gate receives a globally unique address, aligned
passage and outward-facing arrival point in one step. Players choose destinations
on the DHD and enter an open wormhole to travel. The models, collision, lighting
and wormhole animation are included in the plugin package.

Cross-server travel requires OZ Stargate Network 0.4.0 or newer and an explicit
`network.enabled=true` setting on each participating server. With the default
`false`, the plugin does not contact the relay and creates local addresses.
If the advertised host is empty, the plugin asks the relay for the public IPv4
observed at its WebSocket proxy and saves it after registration. A DNS name
or a different reachable address can be set manually in the world settings.
If no public IP is available, gate placement reports this in chat.
When a target still holds an earlier visitor inventory, a new cross-server
arrival is rejected before the source inventory is cleared. Back up native
Player.db and plugin SQLite databases together before upgrades. Do not change
plugin or relay versions while a transfer is active.
An empty target inventory and empty clothing are not kept as a visitor base.
If a player manually switches servers while a nonempty visitor inventory is
still present on the previous server, a later arrival there remains blocked
until that visit is resolved through gate travel. Do not clear visitor-base
rows manually; they protect the previous local inventory.
Only incoming wormholes are announced in chat by default, and only to players
in the gate's sector. Players can enable other Stargate chat messages in their
personal plugin settings for debugging.

## Development: phase 5A dialing

Dialing encodes seven chevrons (default 49 seconds) before contacting the target. After target approval, the source gate opens immediately while the target lights seven chevrons at 400 ms intervals (2.8 seconds total). Travel becomes available only after the target activation ends. A local target is checked only at the seventh source lock; an incoming connection interrupts an unfinished outgoing sequence and resets its lights. Once final connection negotiation or a wormhole is active, both gates are reserved. The wormhole closes 60 seconds after travel becomes available or on disconnect; travel remains outgoing-only. No inventory is removed during dialing. Upgrade plugin and relay together: both require dialSequenceVersion=1 for new dials; legacy transfer recovery stays compatible.

## Development: phase 5B DHD console

As admin, run /sg binddhd <local gate ID>, then interact within 60 seconds with a placed usable object (for example an empty chest). The console must be within 16 metres of the gate. Interact again to open its DHD as any player; choose a remote address and press Dial. Gate status and seven chevrons update during dialing. Existing /sg warp remains available until the event horizon milestone.

/sg unbinddhd arms the next object interaction to remove its link; /sg canceldhd cancels selection. Using/clicking a console requires distance <=4 metres and a matching object identity. Links are stored in the world plugin SQLite database; deleting a gate removes its links. Rollback can leave the additive stargate_dhds table intact.

## Development: persistent DHD model

As admin, stand within 16m of a local gate, aim at a floor point within 10m, and run
`/sg placedhd <gate ID>`. The radial menu's separate DHD action and combined gate-with-DHD
action use the same aimed floor point. Wall and ceiling hits, insufficient overhead space,
and an aimed point too close to a new gate are rejected before saving. Players within 2m interact directly with its console
to open the existing DHD destination menu; the model does not bypass dialing or travel
checks. `/sg removedhd <gate ID>` removes only that model. Existing `/sg binddhd` world-object
consoles continue to work. Positions live in the additive `stargate_dhd_models` SQLite
table and are removed when their gate is deleted. The model's simple collision is independent
of its asynchronously imported mesh. The supplied Blend Swap DHD archive is not packaged;
the first implementation used original parametric geometry. The archive labels the creator's
model CC0 and its Stargate design as noncommercial Fan Art. Noncommercial use is not ruled out
by that warning, while rights in the underlying design remain separate.

### Supplied DHD visual candidate

The active Development/Demo DHD visual is now a reduced derivative of the user-supplied
`Stargate DHD.zip` model by blenderjunky. It preserves the authored symbols, keys and
activation dome. The previous parametric mesh remains in the asset folder for rollback.
`assets/models/dhd/supplied-dhd-SOURCE-NOTICE.txt` and
`supplied-dhd-LICENSE.html` describe the original CC0/Fan Art notice and changes.
This plugin is used noncommercially; rights in the underlying Stargate design are separate.
The direct interaction, collision and persisted placement workflow are unchanged.

## Development: phase 5C passage zone

As admin, stand at the centre of the intended passage, within 16m of the local gate, and run `/sg sethorizon <local gate ID>`. This stores a world-axis box, default X width 3m, Y height 3m and Z depth 1m, extending up from your feet with 0.2m floor tolerance. For another size use `/sg sethorizon <gate> <X> <Y> <Z>` (each 0.5–8m); for an east/west passage swap X and Z. This is not relative to your look direction. Other gate zones cannot touch or overlap.

`/sg showhorizon <gate>` shows a blue preview to the admin for 30 seconds; setup shows it too. `/sg removehorizon <gate>` removes only the zone. These commands are admin-only; passage works for all players. Permanent gate art is a later milestone.

Leave the zone, dial through its DHD, close the UI, then walk into the zone after the outgoing wormhole opens. The existing travel confirmation and inventory custody workflow starts. Incoming/idle/dialing/expired/offline gates do not initiate travel. After declining, leave and re-enter to try again. Standing inside while a wormhole opens, spawning or arriving there does not initiate travel. Movement uses actual positions sampled after movement events; jumping/teleporting completely across a zone between samples intentionally does not count as entering it.

Bounds persist in the additive `stargate_horizons` table and are removed when the gate is deleted. Existing DHD links and arrival positions stay as registered. Rollback artifacts may leave this table intact; do not roll inventory databases back over later gameplay. Player chat travel remains available through horizon acceptance.

## Development: travel command access after phase 5C

`/sg gatelist` shows each player's discovered addresses. `/sg dial` and `/sg warp` remain admin debug commands. Ordinary players use the linked DHD and passage zone. `/sg help` explains the relevant workflow for the player's role; admins additionally see debug and zone-management commands.

## Development: discovered address book

Each player's address book starts empty and is scoped to the relay network code.
Entering a chunk with a valid linked DHD or placed DHD model discovers its gate
and announces the address in chat. The DHD lists known addresses and offers a
native dialog for a 16-character gate ID. A manually entered address is learned
only when its dial opens a connection. `/sg gatelist` shows the same known IDs.
SQLite caches addresses by network and UID; locally known gates remain dialable
if the relay disconnects. Pending local discoveries synchronize on reconnect.
The relay removes deleted gates from all books and broadcasts the removal;
reconnecting servers replace their cache with the authoritative book. Existing
books are not populated from the old unrestricted gate list.

## Development: static Milky Way preview (5D.1)

Admins can run `/sg previewgate` on level ground while looking horizontally. A temporary, non-colliding and unlit gate prefab uses the same feet anchor, depth and horizontal facing as `/sg placegate`. Walk backwards to inspect its front. The model is visible only to that admin, lasts two minutes, and is replaced by another preview command. `/sg clearpreview` removes it immediately; disconnect and plugin unload also remove it.

This is a static shape/scale/import test with a neutral material. It has no travel function and does not move registered gates, DHDs, zones or arrival points. Permanent placement, materials and animation follow visual acceptance. Source model by David Gian-Cursio (CC0); notice and build report ship beside the optimized asset. The offline build script is documented in `scripts/assets/README.md`.

### Persistent static gate models (admin setup)

- `/sg placegate <ID>` saves/replaces the Milky Way model for a local registered gate at your horizontal position, about 1.2 m below your feet, upright in your horizontal viewing direction. Step backwards to see the front. Height is about 6.1 m.
- `/sg removegatemodel <ID>` removes only its visible model. It retains the gate registration and existing travel configuration.
- Placements survive reconnects and plugin/server reloads. Nearby players see them automatically; each client receives at most the nearest 16 models. Models appear within 128 world units (about 64 m) and disappear beyond 160 (about 80 m).
- This static placement milestone has no collision or animation. Arrival points, DHD bindings and passage zones keep their existing positions. Use the explicit alignment setup below to bind travel geometry to the model.

### Align passage and arrival with the model

1. Place the gate model while idle. Provide a walkable platform through the opening and in front of the ring.
2. Stand at the desired arrival point, centred 1–4m in front of the model, then `/sg aligngate <ID>`. Your standing height is preserved; arrivals face outward from the gate front.
3. The old passage is replaced by a thin circular zone rotated with the model. Entry checks the player's body centre. `/sg showhorizon <ID>` shows its bounding frame for 30 seconds; frame corners are outside the circular trigger.
4. Setup changes require an online idle gate without active transfers. To move an aligned model, explicitly `/sg removehorizon <ID>`, move the model, then align again. Removing a zone retains the previous arrival until it is deliberately replaced.

Alignment is opt-in and saved atomically. Existing gates retain their earlier placement until configured. Final collision and wormhole effects are separate work.

### Visual dialing (development milestone 5D.4)

Persisted gate models now show network state automatically: the inner ring turns during
outgoing dialing, seven chevrons change to amber with confirmed progress (top last),
and an open connection uses a brighter amber. Incoming connections stop any outgoing
visual sequence. Idle, closed and disconnected gates return to their neutral appearance.
The two bottom chevrons remain unused by seven-symbol dialing. Ring angles are cosmetic;
relay gate IDs are not encoded as model glyph addresses. The temporary `previewgate`
remains static. Event horizon effects are a later milestone.

The next development refinement uses a slower ring sweep (60 degrees over 2.8 seconds)
and separate moving chevron blocks. Confirmed locks move each block radially inward;
closure/offline releases it again over 0.65 seconds. The companion relay defaults to
3.5 seconds per step (nominally 24.5 seconds for seven steps). Existing relay cadence
overrides remain supported; they do not change transfer authorization.

**Correction to the preceding development refinement:** native movement parameters are
speed values, not seconds. The current implementation uses timed eased poses: ring
acceleration/deceleration, stop, V inward and back, then confirmed strip lighting. Fixed
blocks and V housings remain neutral. The authored V strip surfaces are separate meshes.
Default relay cadence is now 5 seconds per symbol (35 seconds nominal for seven symbols).

The authored inner light surface of the fixed chevron now lights together with the V
strips. Both use brighter amber once the network reports OPEN; housings remain neutral.

### Wormhole visuals (development milestone 5E.1)

An established connection displays a blue/silver water surface inside the gate and a short
forward opening surge. The supplied reference video provides an 11.67-second water loop with bright central caustics and a dark blue rim.
Both sides render the surface. Normal closure dissolves irregularly from the rim inward, with a maximum 80% white blend at 0.3 seconds (0.6 seconds total); network loss hides
it immediately. The forward opening surge reaches 3.78 source metres, holds for 0.4 seconds, then retracts with a brief smaller rear vortex. Later proximity viewers see the current phase, without replaying a
completed opening surge. Effects are cosmetic and use no collision/damage/travel logic.

### Fixed gate collision (development)

Placed gates use overlapping fixed collision segments around the ring, preserving the open aperture.
Decorative protrusions have no separate collision; water/opening effects remain cosmetic.
Chevron strips and fixed inner lights illuminate at the inward stop before the V returns home.

### Authored gate surface (development visual test)

Frame, ring and Chevron housings use a shade-readable derivative of the supplied author's mottled color reference with
UV coordinates and separate metallic/smoothness values. Light strips retain accepted colors.
This is an approximation of the source procedural material; fine bump mapping is not included.

## Backlog update (2026-10-15)

The DHD address list now has a session-local network-gate switch and a native search for address, alias, and personal name. Network gates are visible when the DHD opens.

## OZ Events integration

Event reports use the optional OZ Events provider. Install OZ Tools 0.42.0 or later before installing this plugin.
Gameplay continues when OZ Events is absent. Existing Discord event channel and thread
settings no longer route these reports. Configure the event language, retention and
optional Discord forwarding in OZ Events. Forwarding is disabled by default and
legacy settings do not enable it. Discord Connect 0.25.2 or later provides the optional threaded transport.
Per-event switches in this plugin's admin settings are enabled by default. Disabling a switch stops that event report while preserving gameplay.

### Travel screen

Players choose **Video**, **Still image**, or **Off** in their Stargate settings.
Existing enabled players default to Video and existing disabled players keep Off.
Video defaults to `assets/media/wormhole-v1.mp4`, included in the release ZIP.
The dedicated server serves the clip at `/plugins/oz---stargate/media/wormhole-v1.mp4`
when `Server_WebserverEnabled=true` and `Server_WebserverExposePlugins=true` in
`server.properties` and `travel.bundledVideoEnabled=true` in Stargate. These
settings make this single clip public. The clip can be served with the OZ Tools
setting `web.allowRoutes=false`.

Edit these options in **Plugin Settings → OZ Stargate → Travel video** as a
server admin, or in Stargate's `settings.<world>.json`.

| Setting | Behavior |
| --- | --- |
| `travel.videoUrl` | An absolute HTTP(S) video URL overrides the bundled clip, even with the native webserver or bundled clip disabled. Leave empty to use the bundled clip. |
| `travel.bundledVideoEnabled` | Defaults to `true`. Set to `false` to disable both the bundled default and its HTTP route. Clear the override as well to use only the still image in Video mode. |
| `travel.videoPublicBaseUrl` | Optional public HTTP(S) base, for example `https://game.example.org/rw`. Stargate appends the full plugin path. Use this when NAT, Docker port mappings or a reverse proxy expose the webserver at a different address, port or path. |

With no public base configured, Rising World resolves the plugin path using the
client's existing game-server connection. For direct access, publish or forward
the native webserver TCP query port (normally the game port minus one, e.g.
4254 for game port 4255). With the example proxy base, forward
`/rw/plugins/oz---stargate/media/wormhole-v1.mp4` to
`/plugins/oz---stargate/media/wormhole-v1.mp4` on that native port. Preserve
`GET`, `HEAD` and the `Range` request header. Verify the resulting URL from the
player network.

The bundled still image is used when the clip is unavailable, the configured
URL is invalid, or the client reports a loading or decoding error. Travel
keeps its existing ten-second deadline. In Video mode, local travel opens the
video display first and teleports shortly afterward so the client can load
the destination under the clip. The still image appears when selected or when
video is unavailable. The departure selection also
applies on the destination server when it supports all three choices.

The clip was verified as 1280 × 720 H.264/YUV420p with AAC audio and Faststart.
On an isolated Rising World 0.9.4 Dedicated Server (build 202612011), a host-side
GET returned `200` with `video/mp4` and bytes identical to the release asset.
`Range: bytes=0-1023` returned `206` with the correct 1024-byte slice. The
Windows 11 Development client played the clip with audio during a local
travel test. An HTTP 404 playback test showed the fallback still image.
Server-side byte ranges were verified with a separate HTTP client.

Administrators can run `/sg testvideo [url]` to test the game's video player
without traveling. Omit the URL to try the reference WebM clip, or pass a direct
public HTTP or HTTPS video URL. Each probe logs playback events, closes after
12 seconds at most, and leaves the travel settings unchanged.

## Optional OZ Map integration

Enable Stargates on the map to see gates in this world that appear in your personal address book. Hover for network address, local address, alias and your personal name. Missing values appear as a dash. Faction shares alone and remote entry points do not grant map visibility, even for admins. The layer does not dial or contact the relay. Administrators can disable stargate:gates under Registered map layers or limit it to explored terrain in OZ Map.
