# Local gates and discovery
<!-- codemap-id: rw-plugin-oz-stargate/gates -->

## Responsibility

Own local sector gate placement, discovery, addressing and dialing. The entry gate is a single persisted explicit selection with an origin-sector fallback. Relay entry visibility is transient and independent of player discovery.

## Source and tests

- [SpawnProbe](../../src/de/omegazirkel/risingworld/stargate/runtime/SpawnProbe.java) reports the personal target and watches the next native respawn on Development. [Tests](../../src-test/de/omegazirkel/risingworld/stargate/runtime/SpawnProbeTest.java) cover the respawn type guard. See [runtime checks](../../RUNTIME_TESTING.md).

- [FirstArrivalService](../../src/de/omegazirkel/risingworld/stargate/arrival/FirstArrivalService.java) selects the initial gate on connect and checks placement at spawn. Turning off `arrival.spawnAtStargates` leaves ordinary new players to native spawn without the Stargate loading video. First transfers learn the destination after claim. [AddressBookService](../../src/de/omegazirkel/risingworld/stargate/addressbook/AddressBookService.java) resolves the first accessible personal local gate in persisted discovery order for the DHD and uncancelled Default respawns. The plugin never writes the world spawn. [Tests](../../src-test/de/omegazirkel/risingworld/stargate/arrival/FirstArrivalServiceTest.java) cover priority and interrupted transfers.

- [`DiscoveryService`](../../src/de/omegazirkel/risingworld/stargate/discovery/DiscoveryService.java) — discovery workflow. Candidate scans, cached site reuse and DHD rendering use the same [square search area](../../src/de/omegazirkel/risingworld/stargate/discovery/DiscoveryArea.java), clipped to the active sector limit. When every known local source lacks a regular opportunity, the DHD can award a previously discovered local gate. [Fallback tests](../../src-test/de/omegazirkel/risingworld/stargate/discovery/DiscoveryFallbackTest.java) cover priority and exclusions.
- [`GatePlacementService`](../../src/de/omegazirkel/risingworld/stargate/sector/GatePlacementService.java) — gate placement.
- [`GateMetadataStore`](../../src/de/omegazirkel/risingworld/stargate/network/GateMetadataStore.java) joins the existing local sector index with optional gate-owned region and biome. Placement, relocation and [DHD chunk checks](../../src/de/omegazirkel/risingworld/stargate/addressbook/AddressBookService.java) sample available world data at the physical gate. [Migration and cache tests](../../src-test/de/omegazirkel/risingworld/stargate/network/GateMetadataTest.java) cover missing fields, unchanged samples and removal.
- [`LocalDialService`](../../src/de/omegazirkel/risingworld/stargate/sector/LocalDialService.java) — local dialing.
- [StargateMapProvider](../../src/de/omegazirkel/risingworld/stargate/addressbook/StargateMapProvider.java) projects a viewer-scoped query from [AddressBookStore](../../src/de/omegazirkel/risingworld/stargate/addressbook/AddressBookStore.java). [Tests](../../src-test/de/omegazirkel/risingworld/stargate/addressbook/StargateMapProviderTest.java) check personal visibility, gate positions and tooltip fields.
- [`AddressBookService`](../../src/de/omegazirkel/risingworld/stargate/addressbook/AddressBookService.java) — address book.
- [Tests](../../src-test/de/omegazirkel/risingworld/stargate/) cover repository behavior. Verify relevant scenarios before implementing changes.
- [Repository index](../README.md) and [settings defaults](../../src/settings.default.json).
