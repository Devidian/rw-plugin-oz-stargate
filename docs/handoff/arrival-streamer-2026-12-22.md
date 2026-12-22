# First arrival, stream privacy and loading

Profile C. Keep relay messages, custody transitions, gate selection, permissions and native non-default spawns unchanged. No schema migration. Use the existing configured gate exit and player settings.

- [x] Resolve first entry at connect. Verify placement at spawn. Bind first incoming default to successful transfer only. Check interrupted visits and no gate.
- [x] Mask UI per viewer. Check duplicates, unnamed gates, settings persistence, stale UI and routing.
- [x] Attach loading media during connect and release at spawn, cancellation or disconnect. Keep native status visible and tolerate unavailable media.
- [x] Run Maven package, regression and CodeMap checks. Verify Development activation and record native checks separately.

Risks include early native position writes being ignored, abandoned claims, stale callbacks and address leaks through secondary surfaces. Roll back the plugin only with transfers settled. Preserve settings and databases.

## Lifecycle and native test scenarios

[PlayerConnectEvent](https://javadoc.rising-world.net/latest/net/risingworld/api/events/player/PlayerConnectEvent.html) runs during loading. The bundled PluginAPI 0.9.4.5 exposes no destination setter on PlayerSpawnEvent. The plugin sets the personal Default with the double overload and requests the ordinary initial position at connect. The saved gate transform itself uses Vector3f, so the overload cannot recover precision already lost. An unexpected displacement greater than 10 cm triggers a logged correction at spawn. For incoming connections the server must first claim and apply the transfer. Positioning remains in the transfer workflow to avoid granting an unclaimed arrival. The visit marker includes the original transfer ID. No subsequent transfer can fulfill that marker.

- Join with a fresh character. Check the first rendered position and facing at the selected exit and the log for fallback. Die and choose wilderness before and after reconnect and server restart. Verify bed respawn, other players and the world spawn remain unchanged.
- Repeat with no eligible gate and with start gates only. Expect native placement for no gate and the existing start/origin priority otherwise. Interrupt a connection and check visibility on reconnect.
- Join first via incoming transfer. Verify destination, inventory and default. Abort before claim and verify no new default. Travel again locally and remotely and verify the original default.
- Compare two viewers with opposite settings. Toggle with DHD, input and map open. Inspect header, numbered duplicate/unnamed rows, dial state, tooltips, discovery, chat and deletion prompt. Check manual entry is disabled and no new addresses appear. Verify the selected destination, reconnect persistence and normal presentation after disabling. Already delivered chat cannot be recalled.
- Check video, image, off and an unreachable video for first entry and transfer. Native progress must stay readable. Check no remaining playback or overlay after spawn, disconnect or aborted transfer. Ordinary reconnect gets native loading only. Local travel retains HUD timing.

## Technical verification

Java 25 clean package passed with 123 Stargate tests. All 384 localization keys match across languages. CodeMap validation and diff whitespace checks passed. Git impact hints reviewed for gate, transfer and presentation changes. The relay protocol and claim integration are unchanged. Development upload matched the packaged files and preserved world configuration. After plugin reload the registration marker, map layer and network readiness were confirmed. The user accepted all three features on 2026-12-22 after the fullscreen loading fix. The scenarios above are retained for regression testing.
