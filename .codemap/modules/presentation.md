# Gate UI and presentation
<!-- codemap-id: rw-plugin-oz-stargate/presentation -->

## Responsibility

Drive DHD interaction, horizon passage, visuals and audio.

The DHD sector map marks the personal wilderness spawn with a green upper-left star and tooltip. The DHD marks server entry gates with a star and lets administrators designate the local entry gate.
[Visibility](../../src/de/omegazirkel/risingworld/stargate/dhd/GateVisibility.java) prioritizes personal discoveries over faction grants and the optional local admin view. Admin-only dials skip discovery on open in both connection paths. [Tests](../../src-test/de/omegazirkel/risingworld/stargate/dhd/GateVisibilityTest.java) cover permission loss and discovery priority.
The default [sector overlay](../../src/de/omegazirkel/risingworld/stargate/dhd/SectorOverlay.java) and legacy overlay share one session. Only visible gate data reaches the [native zoom map](../../src/de/omegazirkel/risingworld/stargate/dhd/SectorMap.java). Its [viewport and discovery geometry](../../src/de/omegazirkel/risingworld/stargate/dhd/SectorLayout.java) are independent of undiscovered occupancy. [Layout tests](../../src-test/de/omegazirkel/risingworld/stargate/dhd/SectorLayoutTest.java) check limits, axes, colors, countdown and world-sharing state. [Address book tests](../../src-test/de/omegazirkel/risingworld/stargate/addressbook/AddressBookStoreTest.java) cover atomic grant changes and rollback.

## Source and tests

- [`DhdService`](../../src/de/omegazirkel/risingworld/stargate/dhd/DhdService.java) — DHD interaction.
- [`GatePresentation`](../../src/de/omegazirkel/risingworld/stargate/ui/GatePresentation.java) — safe player-facing names in Streamer Mode. DHD row numbers distinguish matching labels while selection and dialing use the original addresses.
- [`HorizonService`](../../src/de/omegazirkel/risingworld/stargate/horizon/HorizonService.java) — player horizon passage.
- [`NpcHorizonService`](../../src/de/omegazirkel/risingworld/stargate/horizon/NpcHorizonService.java) — native NPC area entry and exit at open local sources with supplementary sampling. Mounted arrivals belong to the unchanged player workflow. [`NpcPassage`](../../src/de/omegazirkel/risingworld/stargate/horizon/NpcPassage.java) checks motion between samples against the exact aperture. [Tests](../../src-test/de/omegazirkel/risingworld/stargate/horizon/NpcPassageTest.java) cover fast crossings and frame misses.
- [`TravelScreenService`](../../src/de/omegazirkel/risingworld/stargate/ui/TravelScreenService.java) — player-selected travel video, still image or no media. HUD travel keeps its server-side deadline. Native loading displays share the image fallback and are owned by the connection lifecycle.
- [`TravelVideoRoute`](../../src/de/omegazirkel/risingworld/stargate/web/TravelVideoRoute.java) — native dedicated-server delivery of the fixed bundled clip under the native plugin exposure and Stargate clip settings, with administrator URL selection.
- [`VideoProbe`](../../src/de/omegazirkel/risingworld/stargate/runtime/VideoProbe.java) — administrator HUD video diagnostics without a gate transit.
- [`GateVisualService`](../../src/de/omegazirkel/risingworld/stargate/visual/GateVisualService.java) — gate presentation, including destination model registration before a network arrival.
- [`GateAudioService`](../../src/de/omegazirkel/risingworld/stargate/audio/GateAudioService.java) — gate audio.
- [Tests](../../src-test/de/omegazirkel/risingworld/stargate/) cover repository behavior. Verify relevant scenarios before implementing changes.
- [Repository index](../README.md) and [settings defaults](../../src/settings.default.json).
