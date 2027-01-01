# Network and transfers
<!-- codemap-id: rw-plugin-oz-stargate/network -->

## Responsibility

Coordinate remote gate dialing and player transfer with the Stargate relay. Own local transfer and inventory custody data.

## Source and tests

- [Queued state dispatch test](../../src-test/de/omegazirkel/risingworld/stargate/network/GateNetworkStateDispatchTest.java) covers relay state, disconnect and observer order.

- [`GateNetworkClient`](../../src/de/omegazirkel/risingworld/stargate/network/GateNetworkClient.java) — relay WebSocket client.
- [`GateMetadataProtocol`](../../src/de/omegazirkel/risingworld/stargate/network/GateMetadataProtocol.java) handles optional v1 map fields for opted-in peers. Gate registration and owner updates replay after reconnect. The [network-scoped gate cache](../../src/de/omegazirkel/risingworld/stargate/network/GateMetadataStore.java) retains last-known worlds as offline across reloads. Remote map projection requires consent and an address visible through the player’s book, a live entry gate or an authorized faction share.
- [`NetworkCompatibilityProfile`](../../src/de/omegazirkel/risingworld/stargate/network/NetworkCompatibilityProfile.java) — V2 field normalization and prospective routing code. Registration negotiates the relay capability and preserves the previous membership for outstanding custody.
- [`RemoteGateState`](../../src/de/omegazirkel/risingworld/stargate/network/RemoteGateState.java) owns relay gate lifetimes and animation timestamps on the server thread. [Tests](../../src-test/de/omegazirkel/risingworld/stargate/network/RemoteGateStateTest.java) cover transition identity and reset.
- [`TransferService`](../../src/de/omegazirkel/risingworld/stargate/transfer/TransferService.java) — transfer orchestration, inventory custody and arrival gate validation against the active world sector limit. A secure endpoint is resolved before source clearing. Passwords are transient and consumed by the native redirection. Incoming loading uses the saved transfer mode or legacy flag at connection. The matching initial transfer sets the personal default after claim and application. Media no longer delays completion.
- [`TransferStore`](../../src/de/omegazirkel/risingworld/stargate/transfer/TransferStore.java) — local transfer state and visitor inventory custody used to guard membership changes.
- [`InventorySnapshotStore`](../../src/de/omegazirkel/risingworld/stargate/inventory/InventorySnapshotStore.java) — inventory custody state.
- [Tests](../../src-test/de/omegazirkel/risingworld/stargate/) cover repository behavior. Verify relevant scenarios before implementing changes.
- [Repository index](../README.md) and [settings defaults](../../src/settings.default.json).

## Dependencies

- `rw-stargate-network/protocol` — WebSocket protocol for gate routing and transfer coordination. [Integration source](../../src/de/omegazirkel/risingworld/stargate/network/GateNetworkClient.java)
- `rw-plugin-oz-tools/shared-api` — optional travel, discovery and network events through EventBridge. [Call site](../../src/de/omegazirkel/risingworld/stargate/DiscordEvents.java)
