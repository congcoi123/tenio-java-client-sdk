# SDK design

The SDK reuses Common data serialization through its Java 7 source port. Its standalone artifact does not depend on Core, Guava, Netty, Jetty, a separately installed MessagePack JAR, LibGDX or annotation scanning. Server examples retain the server's Java 21 requirement while all SDK and tool production classes target Java 7.

## Connection ownership

Each connection owns a generation, raw socket, reader, bounded stream writer and optional heartbeat. UDP owns separate socket/read/write workers and a separate generation. Shutdown closes the socket to interrupt blocked I/O and cancels owned tasks. A worker or keepalive factory from an old generation cannot send through or shut down a replacement. Final keepalive queue admission checks the originating task identity.

Readers decode into an event queue bounded by item count and total decoded serialized payload bytes, after packet transformations. Only the application event pump invokes listeners. Late payload and open events from superseded connections or UDP sockets are discarded; messages already decoded before EOF on the current generation remain ordered before disconnect. Event overflow aborts the affected connection and retains terminal diagnostics instead of allowing unbounded memory growth.

Encoding occurs on the caller before queue admission so later mutation of the original container does not change an admitted packet. Writes occur on dedicated daemon workers. Queue rejection is distinct from server acknowledgement and UDP delivery. The SDK never silently retries an application mutation.

## Protocol compatibility

TCP uses the Core header plus unsigned-short or integer length prefix. UDP and WebSocket carry a header and payload without the TCP length prefix. Header flags and payload bounds are validated before decoding. Zero retains all Core type identifiers and primitive/string array encodings. MessagePack supports the Core map/scalar/array/binary subset, with explicit rejection of unsupported extension values and unsigned integers beyond Java's signed long range.

Transforms are selected explicitly to match the application server. Packet encryption is applied before compression, then reversed during decoding. TLS remains independent and uses hostname verification. WS/WSS validate the RFC 6455 upgrade, mask client frames, fragment outgoing messages at 64 KiB, reassemble bounded server binary fragments and handle control frames. No WebSocket extensions are negotiated.

Server admission is independent of the SDK. With default built-in Stream and Message listeners, TenIO sizes the listener-local physical cap from the configured Player target plus effective concurrent admissions (capped at 65,535). The shared Player and per-IP limits are separate. A physical or pre-registration IP refusal can close before an application reply; a registered connection may receive a final application-defined refusal. Treat early closure as a connection failure, not a successful login or a specific Player-capacity error; apply bounded reconnect backoff. No new client fields or wire-format changes are required.

## Named listeners and recovery

Server listeners are configured independently of the SDK: Stream carries ordered TCP/TLS bytes, Message carries discrete WS/WSS messages, and Datagram carries unreliable UDP packets. The client selects an endpoint URI; policy and listener names stay server-side. The current player has one primary reliable connection, potentially accompanied by a Datagram association linked to an eligible named Stream or Message listener. Native JVM clients can open UDP alongside either; browser clients cannot open raw UDP sockets. The application supplies the companion port and authentication material. Use both the initiating reliable and UDP generations when accepting a routing ID. On recovery, a replacement reliable connection owns a new generation and any prior UDP registration is invalid; repeat registration only when the replacement offers a companion. The SDK does not assume a globally fixed UDP port.

## Application boundary

Authentication, command codes, event names, heartbeat bodies, room requests and recovery payloads are application-owned. The `op`, `u` and `d` helpers are convenience adapters for the supplied server policies; raw payload APIs remain available. Recovery credentials stay in memory and debug output redacts credential-like fields. The scalar state mirror detects revision gaps but never authorizes writes or replaces server visibility rules.

The example-14 protocol intentionally exercises framework capabilities through public SDK methods. Server scheduling and monitoring remain server-owned features. The local SDK window is a client test tool, not a remote administration service.

WebSocket sends enforce the current provider's 1 MiB message limit before queue admission, without closing the healthy connection on an oversized request. The TenIO header counts toward that limit. Each fragment has its own mask and continuation framing, and a message write remains serialized with other data/control writes.

The codec facade delegates to the source port described in [Common data reuse](common-data-port.md). DataMap/DataArray are convenience adapters; wire serialization is owned by the reused Common utilities.
