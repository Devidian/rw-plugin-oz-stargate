# Wormhole video V1

Bundle the supplied Flow asset for the existing travel HUD. The fixed native
route uses Rising World’s native plugin exposure and the Stargate clip switch.
The HUD's still-image fallback and travel deadline remain independent of media delivery.

- [x] Copy the supplied MP4 and inspect its streams and container layout.
- [x] Keep the administrator override and support a public base for proxy or port translation.
- [x] Verify the release ZIP, native GET and Range on an isolated dedicated server.
- [x] Verify delivery with OZ Tools web routes disabled before and after reload, and confirm that either exposure switch can block delivery.
- [x] On Development, verify a real local journey with the bundled video. The earlier journey also confirmed that the configured override takes precedence.
- [x] Verify that the still-image fallback appears on a real journey with a video URL returning HTTP 404.
- [x] Record player acceptance of the bundled clip's audio and playback.
- [ ] Capture the exact failed-playback arrival timing and the game's own Range request pattern if more diagnostics are needed. Server-side Range responses were verified independently.
- [x] Record the user’s permission to distribute the supplied asset publicly.

## Local validation

Java 25 Maven package passed all 115 tests. The ZIP passed its archive check and
its clip matches the source SHA-256. FFmpeg decoded both streams successfully.

Rising World Dedicated Server 0.9.4 (build 202612011) and OZ Tools 0.31.0 ran in
an isolated local container. With both `web.allowRoutes=false` and
`web.allowUnsecureRequests=false`, requests
to `http://oz-stargate-wormhole.test:46554/plugins/oz---stargate/media/wormhole-v1.mp4`
from the host returned GET 200 with `video/mp4` and
the ZIP asset's SHA-256. Range `bytes=0-1023` returned 206 with a matching
1024-byte slice, and HEAD returned 200. POST with an empty body returned 405,
and both the media directory and a different filename returned 404. The native
server log recorded one unregistration and one new registration during
`reloadplugins`. GET, Range and the negative method and path checks passed
again after reload. Turning off `travel.bundledVideoEnabled` returned 404
and restoring it returned 200. Starting with `Server_WebserverExposePlugins=False`
also returned 404.
An earlier run with `Server_WebserverEnabled=False` reached readiness without
starting the webserver or registering the clip route, and the host received no
HTTP response.

## Development activation

The checked Stargate JAR, defaults and MP4 were staged on `rw-development` on
2026-12-03. The deployed SHA-256 values matched the local package. OZ Tools
0.31.2 reloaded the plugins automatically at 14:39:30 UTC. Stargate 0.11.0
registered the media route and reported the Stargate network ready. The
container reported healthy.

The publicly reachable Development query port 5254 returned GET 200 with
`video/mp4` and the package's exact bytes. `Range: bytes=0-1023` returned 206
and the matching slice. The user confirmed the game client played the clip
through `/sg testvideo` before the local-journey acceptance below.

The Stargate administrator settings gained a bilingual Travel video group for
the override, bundled clip switch and public webserver base. The settings editor
round-trip verified clearing a populated URL and saving the other travel options.
The updated JAR and both catalogs matched the package on Development and
reloaded at 15:25:49 UTC. The existing override remained in the world settings
for the administrator to clear in game.

The first local journey showed the still image before and after the video.
The follow-up build uses the still image for the selected image mode or video
fallback and performs the local Video-mode teleport at the server's existing
ten-second deadline. Plugin shutdown restores visibility without completing a
local Video-mode teleport early. Maven passed all 115 tests. Development
reloaded the matching JAR at 21:02:22 UTC and reported the Stargate network
ready. Player verification of the corrected local sequence is pending.

The player confirmed that the still-image flash was gone and that the transition
into video was smooth. The destination was still visibly loading after the
video, because the local teleport had moved to the end of the display.
The next build queues the video HUD, prepares the destination gate/platform
and teleports after 250 ms, leaving the rest of the same ten-second window
for client loading. The documented API has no dedicated client-ready event
for local teleports. Development reloaded the matching JAR at 21:08:19 UTC
after all 115 Maven tests passed. The player accepted the revised local
journey on Development.

The Windows 11 / Direct3D 11 client log shows the plugin-relative clip URL
resolving to the Development query port on server build 202612011. It records
a timestamp correction warning for the H.264 High-profile clip. Playback and
transition and audio were accepted by the player. The client's choice of HTTP
request headers is not established by this log.

The negative player test showed a black screen. The Development override
was syntactically invalid and the client did not request a video on that
path. The follow-up renders a dedicated still-image element above the
black overlay and prepares it before attaching the HUD when the URL is
already known to be unavailable. All 115 Maven tests passed, and Development
reloaded the matching JAR at 21:59:36 UTC. On the follow-up journey the
Windows client logged a video playback error for the verified HTTP 404 URL
and the player confirmed the still image appeared. The player did not
report a separate timing or audio measurement for that run.

## Asset provenance

The supplied source is `local.res/stargate/wormhole-v1.mp4`, identified in the
task as the final Google Flow clip. SHA-256
`3990483dcdb769b7d29961ef8bb147f370dba9f802cabe5cfd0c767e58ac3de9`.
The plugin copy is byte-for-byte identical. The video stream lasts 10.000 s
and the AAC stream 10.027 s. The MP4 metadata precedes the media data.

Google states that it does not claim ownership of original content generated
with eligible tools. The user expressly authorized public redistribution of
the supplied clip on 2026-12-03. No project export record or separate license
file was supplied.
[Google Flow usage terms guidance](https://support.google.com/flow/answer/16353333).
