# Changelog

## Unreleased

- Initialize named SDK and tools instance fields in constructors, and enforce the convention through shared Checkstyle without changing the Java 7 contract.

- Rename UDP convey selection to `setUdpRoutingId`, and the tools command to `udp-routing-id`. Example 14 returns `routing`; the transport envelope keeps its integer `u` field and nested `d` payload.

- Fence UDP events, registration results and worker shutdown by exact socket generation; keep heartbeat cancellation and stale callback diagnostics isolated from replacement transports.
- Enforce WebSocket provider message size before queue admission and bound queued decoded payload bytes.
- Reuse immutable codecs and per-socket buffers; preserve Common wire compatibility with strict Unicode, unique map keys and checked integer conversions.
- Add Java 7-compatible loopback and codec regression suites, source conventions, license packaging and branch-limited CI.

- Permit a native UDP companion on both TCP/TLS and WS/WSS when the current server listener is eligible. Keep fresh authenticated registration and per-connection ownership on replacement. Cover same- and cross-transport recovery in the showcase matrix.

- Align the server compatibility guide and executable Example 14 verification matrix with TenIO Core 2.0.0, including named listeners, authenticated UDP association, recovery, reliable connection heartbeat and outbound backpressure. The showcase verifies Datagram eligibility on its named listeners and fresh association after recovery. The SDK retains its independent artifact version and standalone Java 7+ API.

## 1.0.1 â€” 2026-12-08

### Serialization fixes

- Reconcile the Java 7 data port with the supplied TenIO Common 1.1.0 source snapshot, preserving Zero type IDs, numeric widths and public method signatures.
- Strengthen Zero validation for invalid collection roots/elements and encode string arrays incrementally within the payload bound; preserve explicit UTF-8 string and map-key encoding.
- Count MessagePack nesting consistently in the encoder and decoder.
- Normalize untyped decoded empty arrays in all native `MsgPackMap` typed-array getters.
- Let all eight `DataMap` typed-array getters convert compatible received `DataArray` values, including empty arrays, while preserving `getArray()` and existing typed-array identity.
- Preserve integral range checks and reject floating-point truncation during typed-array conversion.
- Validate MessagePack map-key lengths before reading their content, and validate bounded serialization output limits explicitly.

### Explicit SDK error handling

- Surface packet, serializer and configured compression/encryption failures through `IOException` at codec/send boundaries, retaining the cause when wrapping a failure.
- Keep synchronous send failures explicit to the caller; a `false` send result continues to mean queue rejection only.
- Record standalone asynchronous UDP receive/decode/write failures in `getLastError()` and emit `ERROR` before `UDP_CLOSED`, carrying the original failure and transport reason.
- Preserve stream failure reporting through `ERROR` and `DISCONNECTED`, connection failures through `CONNECT_FAILED`, and avoid a duplicate `ERROR` when stream failure also closes UDP.
- Document direct native utility runtime exceptions and explicit synchronous/asynchronous application handling in the README and data-port guide.

### Release and compatibility

- Bump `tenio-client` and `tenio-client-tools` together to 1.0.1; the tools dependency follows the matching SDK version.
- Update active Maven coordinates, artifact names and launch commands in the README.
- Retain Java 7 source/API targeting and bundled MessagePack 0.8.24; build the SDK and tools with JDK 17.
- Keep the paired older-client core's silent-discard policy separate from the SDK's explicit error contract. Core/Common corrections are applied in their respective source projects.

## 1.0.0

- Reuse TenIO Common Zero/MessagePack data sources through a Java 7 port; remove independent SDK serializers.
- Bundle and relocate Java 7-compatible MessagePack, retaining standalone deployment.
- Support native Common-derived containers alongside existing SDK maps and arrays.
- Target Core/examples 1.1.0 while retaining the standalone Java 7 API and manual events.
- Fragment WebSocket requests into frames up to 64 KiB and enforce Core's 1 MiB outgoing message bound.
- Extend the showcase and WebSocket regression coverage for large requests and framing boundaries.
- Add a standalone pure-Java 7 SDK with explicit listener registration and application-thread event pumping.
- Add bounded TCP/TLS, WS/WSS binary transports and peer-filtered UDP with explicit registration/convey handling.
- Reuse Common Zero and MessagePack serialization, Core framing and configurable bounded transforms.
- Add independent, connection-owned TCP heartbeat and UDP NAT keepalive tasks with generation-safe cancellation.
- Add synchronous bounded HTTP, scalar replicated-state mirrors and application-defined recovery helpers.
- Add console/native-style Swing tools, typed command input, redacted diagnostics and command recall.
- Verify the desktop tool on Java 7; improve initial pane proportions, wrap long output and focus command input.
- Synchronize the event-overflow test fixture so the expected disconnect cannot race its send burst.
- Add a complete example-14 client walkthrough and matching Core server integration.
- Document all public SDK/tool APIs; attach source/JavaDoc artifacts and fail builds on JavaDoc warnings.
- Add protocol, concurrency, lifecycle, TLS, WebSocket, keepalive, command grammar and real-Core compatibility tests.
