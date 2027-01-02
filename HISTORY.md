# History

## Unreleased

## [0.17.1] - 2027-01-02

- Choosing wilderness after death now returns you to the first available local gate in your personal address book. A green star in the upper left of its DHD map tile marks your destination.
- New arrivals no longer change the world spawn for other players. Bed and tent destinations remain under game control. Without a suitable personal gate, the game chooses the wilderness destination.

Requires OZ Tools 0.42.0 and Rising World 0.9.4.5. No relay update is required. The plugin automatically records discovery order, using the earliest surviving local entries to estimate the order for existing players. Administrators should check previously affected world spawn coordinates. This update leaves them unchanged.

## [0.17.0] - 2027-01-02

- Three gold figures mark destinations shared by your faction. The entry star remains visible independently.
- Administrators can turn on **Show all local gates** in personal settings. An eye marks extra destinations on this server. The setting is off by default.
- Dialing a gate marked with the eye leaves your address book unchanged. Enter its DHD chunk to discover it and remove the eye.

Requires OZ Tools 0.42.0 and Rising World 0.9.4.5. No relay update or database migration is needed for this change.

## [0.16.0] - 2027-01-01

- Browse known gates by world on a pannable sector map with localized region and biome details. Toggle the legend and network list, or select the previous DHD in player settings.
- Explore the corners of the square discovery area. The countdown turns red for the last ten seconds.
- Share missing addresses with your faction by world. When all eligible addresses are shared, revoke your own shares without removing personal entries or other members’ shares.
- Select an address in the copy dialog and press Ctrl+C. Streamer mode requires confirmation before revealing it and disables manual address entry.

For network maps, upgrade [OZ Stargate Network](https://github.com/Devidian/rw-stargate-network/releases/latest) first. Back up world settings and databases before updating.

## [0.15.0] - 2026-12-31

Animals and other mobile NPCs can travel through active local gates on their own. When all known local exploration routes are exhausted, discovery guarantees a previously discovered address you do not know if an eligible target exists. Gates with further exploration opportunities take priority.

## [0.14.0] - 2026-12-31

Admins can turn off “Spawn new players at Stargates” under New Player Arrival. Rising World then handles initial spawns without the Stargate loading video.

The setting defaults to on. Returning players, local travel and incoming transfers retain their existing behavior. No relay update is required.

## [0.13.0] - 2026-12-22

OZ Map shows only local gates from your own address book. Hover to see the network and local addresses, alias and personal name. Streamer mode masks addresses and disables manual address entry.

First arrivals can set the personal default spawn at a gate exit. Fullscreen loading media are available for first entry and incoming transfers. Existing bed spawns and the world spawn are preserved.

Requires Rising World 0.9.4.5 and OZ Tools 0.42.0 or later. OZ Map is optional.

## [0.12.3] - 2026-12-18

- Finished or interrupted sounds are cleaned up per player. Gate operation remains independent of playback. The shortcut starts hidden unless a preference is saved.
- Requires Rising World 0.9.4.5 and OZ Tools 0.37.0.

## [0.12.2] - 2026-12-14

- Connect directly to `wss://rw-sgn.omega-zirkel.de/ws` by default so an outage of the legacy proxy no longer interrupts new connections using the default settings.
- Existing world settings are preserved. To switch an existing world, update relay.url in its settings file.
- Requires OZ Tools 0.31.3 or later.

## [0.12.1] - 2026-12-04 | Localized tooltips

- Requires OZ Tools 0.31.3 or later.

- DHD buttons now display German and English tooltips for setting an entry gate, setting or clearing the start gate, editing names and refreshing the address book.

## [0.12.0] - 2026-12-03 | Wormhole travel video

- Bundle a ten-second wormhole video with sound and serve it from Rising World's dedicated-server webserver.
- Add administrator settings for the bundled clip, an override URL, and an optional public webserver base URL.
- Load the local destination beneath the travel video. Show the still-image fallback if playback fails.

## [0.11.0] - 2026-12-02 | Protected travel and Compatibility V2

- Support native transfers to password-protected destinations in trusted Stargate networks.
- Add an Entry Gate per server with a starred address book entry and a sector 0.0 default.
- Offer opt-in Compatibility V2 with administrator diagnostics and transfer custody checks during network changes.

## [0.10.1] - 2026-12-01 | Rising World 0.9.4

- Build for Rising World Plugin API 0.9.4.
- Allow unmounted NPCs to travel through open outgoing local Stargates.
- Let players choose a video, still image or no travel screen. The bundled image remains the fallback when video playback fails.
- Provide the admin command /sg testvideo [url] to test client video playback without gate travel.

## [0.10.0] - 2026-11-28 | OZ Events integration

- Travel, discovery and network events are available through OZ Events with per-event controls. Previous Discord event channel settings are ignored.
- Requires OZ Tools 0.31.0 or later. OZ Events is optional.

## [0.9.2] - 2026-11-27 | OZ Stargate travel reliability

- Arriving players receive their destination gate and platform before they are moved. Discovery and travel respect the world's sector limit, and known local gates beyond it are marked in red.
- Remote gate activity handles timeout and redial without stale state from earlier attempts. The relay protocol remains compatible.
- Coordinate installation with the validated Stargate Network 0.5.3 peer. Keep both game peers' journals and the relay registry for recovery or rollback.

## [0.9.1] - 2026-11-19 | Expanded discovery search

- Check the 16 central chunks and 64 chunks at quadrant centres before searching the remaining chunks in randomized order.
- Persist terrain scan progress and available sites in world SQLite. Resume from that progress after a reload and discard the sector's scan state when a gate is placed.
- Disable discovery while the source gate has no available sites and re-enable it without reopening the DHD when a site becomes available. An empty pool does not start a cooldown.

## [0.9.0] - 2026-11-18 | External data controls

- Keep locally known gate addresses visible in the DHD without network consent or an available relay snapshot.

## [0.8.3] - 2026-11-12 | Gate model spawn stability

- Prevent the server from suspending Stargate rendering when the gate model cache changes while a player spawns.

## [0.8.2] - 2026-11-08 | Persistent DHD network filter

- Remember each player's DHD network-gate filter choice in their plugin settings and restore it whenever the DHD opens. Network gates remain visible by default until a player changes the filter.

## [0.8.1] - 2026-11-06 | Gate rendering diagnostics

- Log the full exception stack trace when Stargate model rendering is suspended, so the cause of a recurring missing gate can be diagnosed from server logs.

## [0.8.0] - 2026-10-15 | DHD network filter and search

- The DHD address list now has a session-local network-gate switch and a native search for address, alias, and personal name. Network gates are visible when the DHD opens.

## [0.7.3] - 2026-10-15 | Discord event threads

- feat: Route travel, discovery, and network Discord events into configurable threads.

## 0.7.2 — 2026-10-13 | Coordinated menu icons

- ui: replace all Stargate menu icons with coordinated portal, DHD, platform and action artwork in modern and classic styles.

## 0.7.1 — 2026-10-12

- Use only the accepted AssetBundles for gate, DHD and event horizon; ignore the former `gate.assetMode` world setting.
- Show the bundle gate prefab in `/sg previewgate` without collision or lights and at the same placement depth as a permanent gate.
- Remove OBJ models and build reports from the release package while retaining their reproducible sources in the repository.

## 0.7.0 — 2026-10-12

- Use the accepted three-platform AssetBundles for the Milky Way gate, DHD and wormhole on new installations, with the existing OBJ renderer available through `gate.assetMode=obj`.
- Add four administrator placement actions under **Plattformen**: circular, curved Milky Way, curved Pegasus and Grace of God. Each places a gate on the aimed floor point with aligned passage and arrival.
- Give the platforms unreduced original LOD0 geometry, distant LODs, walkable collision and individually mapped materials; Grace of God has four subtle bollard lights.
- Persist the optional platform variant with the gate visual and lift existing platform arrivals onto their decks. Existing gates without a platform remain valid.
- Include the accepted DHD lighting and animated event horizon/Kawoosh in the bundle renderer. Preserve the previous runtime fallback for missing bundles.

## 0.6.0 — 2026-10-08

- Let faction members share local gate addresses individually or through an all-address switch; personal gate names stay private to their owner.
- Migrate world-local address book entries for this server's gates when its network code changes, preserving other servers' entries under the old code.
- Keep locally known gates during relay snapshots after a code override, and resend migrated entries. Arrange DHD share controls in the action row and use stateful styles for their active state.
- Refresh the DHD from the current relay address-book snapshot before showing remote destinations.
- Keep DHD address-row frames separate from the hover-sensitive click surfaces so their border and background survive pointer movement and page changes.
- Restore a player's original visibility after a local Stargate trip even if its travel-screen callback is missed or interrupted by a disconnect or plugin reload; block overlapping passages until the trip finishes.

## 0.5.2 — 2026-10-08

- Allow the DHD to reopen after Escape closes its client window without reporting that close to the server.
- Place the DHD on the aimed floor point with overhead clearance checks in the command and radial menu.
- Orient the combined gate-and-DHD placement so the gate faces the DHD and the DHD's back faces the gate; align the arrival point with the gate's front.
- Build the plugin with Java 25 and the current PluginAPI 0.9.3.2 JAR.

## 0.5.1 — 2026-10-05

- Refill each gate's Discovery candidate pool from suitable free sites already found by other gates after a successful discovery, so an empty source pool can recover without waiting for its own scan.
- Skip occupied sectors during candidate scans, retry previously exhausted free sectors after a delay, and remove sites that fail revalidation from all pools. Discovery chance, cooldown, placement checks and persisted gate data are unchanged.

## 0.5.0 — 2026-10-04

- Let admins set gate aliases in the DHD. Players choose alias, local address or network address labels in personal settings; the local address is the fallback when known.
- Reposition DHD controls and prevent repeated interactions with one gate from closing its visible menu. Add a confirmed admin start-gate toggle backed by local SQLite state.
- Let administrators configure Discovery cooldown and an admin exemption, plus random or marked-start-gate first arrival. Sector 0,0 remains the fallback; cross-server arrivals are excluded.
- Add optional Discord channels for internal/external travel, successful Discovery and network status. Status messages explain network-code changes without disclosing the code.
- Synchronize aliases and legacy local-address metadata through OZ Stargate Network 0.5.0 while retaining existing gate IDs, world settings and protocol v1 compatibility.

## 0.4.1 — 2026-10-03

- Allow a Discovery started at a local gate to complete its seven-chevron dial and create a local destination while the relay network is disabled.

## 0.4.0 — 2026-10-03

- Show the travel tunnel for ten seconds during local travel and for a fresh ten seconds after arrival on another server. Players can disable it personally; arrival sound and visibility wait until travel ends.
- Bring first-time regular visitors through a local gate when one is available; transfers and later logins keep their existing arrival behavior.
- Discover gate addresses by entering a DHD chunk, synchronize the personal address book through the relay and allow manual dialing. Known local and remote destinations have distinct DHD button borders; local known destinations remain usable during relay outages.
- Add bounded background Discovery site scans, configurable chance and radius, five-minute persistent per-player cooldown and seven-chevron dialing before a successful discovery becomes known.
- Place a first gate and DHD in the global spawn sector on fresh installations when a safe site is found. Existing installations remain unchanged.

## 0.3.0 — 2026-10-01

- Add selectable spatial sound themes, a personal sound switch and live administrator volume control. Package only a reproducible `silent` theme with 17 Ogg files; administrators can install their own themes under `audio/<theme>/`.
- Align DHD lights, ring movement, chevron locks, opening, open loop, passage and shutdown cues with gate state. Local and network targets activate seven incoming chevrons at 400 ms intervals.
- Open the source gate visually as soon as the target accepts, while preventing passage until the target's 2.8-second activation completes. Local dials check the target at the seventh lock and preempt unfinished outgoing dials there.
- Play the passage cue for arrivals at the target gate. Hide travelers before teleport or inventory clearing and reveal them after successful arrival and clothing restoration; restore prior visibility after a failed outgoing transfer.
- Update the plugin's test-only SQLite JDBC dependency to a patched release.

## 0.2.0 — 2026-09-30

- Add one persistent gate per sector, local sector addresses and local travel; gate and DHD placement, repositioning and removal are available to administrators in the radial menu.
- Add a placed DHD with direct interaction, paged destination selection and seven-chevron dialing. Ordinary players enter an open gate to travel; chat travel commands remain administrator debug tools.
- Add persistent, colliding Milky Way gate and DHD models with animated chevrons, ring, water surface, opening surge, shutdown effect and night lighting. Include model source and license notices.
- Make cross-server travel opt-in with `network.enabled=false` by default. The relay still reserves globally unique gate addresses.
- Reject a new incoming transfer before source inventory clearing while its target holds an earlier visitor inventory. Preserve blocked inventory for review instead of overwriting it.
- Skip the held visitor-base snapshot for an empty target inventory and empty clothing, so returning gear to an otherwise empty home server does not leave a pointless inventory lock.
- Apply admin changes to `network.enabled` to the relay immediately and show PluginSettings labels and descriptions in the player's selected language.
- Add a per-player Stargate shortcut visibility setting.
- Announce incoming wormholes only in the gate's sector and make other Stargate chat messages opt-in through a per-player debug setting.

## 0.1.0 — 2026-09-26

- First command-based Stargate release, based on the OZ Maven template, Java 20, PluginAPI 0.9.3.2 and OZ Tools 0.26.2.
- Register durable gate addresses with local arrival position and orientation; discover and dial online remote gates through protocol v1.
- Let all players list gates, dial and travel; restrict registration, removal, trust inspection and inventory debug commands to administrators.
- Transfer inventory, worn clothing and supported vital values using SQLite custody and a MongoDB release/claim journal. Preserve prior destination inventory for ordinary login after return.
- Recover declined/expired unclaimed transfers without repeated inventory application; leave uncertain claimed transfers blocked for review.
- Persist player observations and optionally prevent game-mode changes. Deterministic network grouping is not authentication.
- Validate native travel, return, cancellation, source restart recovery and non-admin permissions on two designated test servers.
