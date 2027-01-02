# TenIO Java Client SDK

A standalone Java client for TenIO Core. The SDK runs on Java 7 and newer, registers events explicitly, and lets the application choose the thread that receives callbacks. Use it in a console application, Swing tool, LibGDX game or another Java framework.

The SDK and tools source version is **1.0.1**, independent of the server version. The SDK includes a Java 7-compatible Common data port and exposes explicit codec and transport failures. See [the changelog](CHANGELOG.md) for release history.

| Module | Purpose | Runtime |
| --- | --- | --- |
| `sdk` → `tenio-client` | TCP, TLS, WebSocket, UDP, Zero/MessagePack, HTTP, state and recovery helpers | Java 7+, bundled MessagePack |
| `tools` → `tenio-client-tools` | Console, native-style Swing window and executable example-14 walkthrough | Java 7+, SDK |

## TenIO repositories

The SDK connects Java applications to TenIO servers. These repositories provide the framework, server modules, examples and a complete application using the SDK:

| Repository | Purpose |
| --- | --- |
| [TenIO](https://github.com/congcoi123/tenio) | Main framework repository and entry point for the TenIO ecosystem. |
| [TenIO Core](https://github.com/congcoi123/tenio-core) | Multiplayer server runtime: networking, players, rooms, events, client commands, scheduling and profiles. The current server integration targets Core **2.0.0**. |
| [TenIO Common](https://github.com/congcoi123/tenio-common) | Shared utilities and Zero/MessagePack data serialization. The SDK includes a Java 7 port of its data layer. |
| [TenIO Engine](https://github.com/congcoi123/tenio-engine) | Game development utilities, including entity/component systems, state machines and steering behaviors. |
| [TenIO Java Client SDK](https://github.com/congcoi123/tenio-java-client-sdk) | This repository: the standalone Java 7+ SDK and its console/Swing client tools. |
| [TenIO Examples](https://github.com/congcoi123/tenio-examples) | Runnable server examples. Example 14 demonstrates SDK integration, commands, rooms, discovery, state and recovery. |
| [TenIO Draw](https://github.com/tengames/tenio-draw) | Collaborative drawing application with a TenIO server, a LibGDX desktop client using the SDK, and a TeaVM browser client using the SDK Zero codec over WebSocket. |

Server modules are separate from the client SDK; Java client applications do not need to depend on Core or Engine.

## Build and install

Build the SDK with JDK 17 and Maven 3.9+. `--release 7` checks both Java syntax and standard-library API compatibility. Applications running the resulting JARs need Java 7+, not the build JDK. The separate server examples and external compatibility checks require Java 21. The compatibility walkthrough runs against the packaged server example and the standalone SDK tools JAR. Switch JAVA_HOME when moving between the SDK build and server verification.

```sh
mvn -f sdk/pom.xml -Dgpg.skip=true clean install
mvn -f tools/pom.xml -Dgpg.skip=true clean install
```

This creates the SDK binary, source and JavaDoc JARs under `sdk/target/`. There is no root POM. `sdk/pom.xml` and `tools/pom.xml` are independent Maven projects. Build the SDK first because tools depend on it. Tools artifacts, including the executable `jar-with-dependencies`, are created under `tools/target/`. The SDK JAR bundles and relocates its Java 7-compatible MessagePack library. No extra runtime JAR
is needed alongside `tenio-client-1.0.1.jar`. The source build resolves that library through Maven.

After installing locally, add:

```xml
<dependency>
  <groupId>io.github.congcoi123</groupId>
  <artifactId>tenio-client</artifactId>
  <version>1.0.1</version>
</dependency>
```

To publish using the same `central` credentials and GPG setup as TenIO Core, run with JDK 17:

```sh
mvn -f sdk/pom.xml clean deploy
mvn -f tools/pom.xml clean deploy
```

Both artifacts publish self-contained POMs without a parent. In IntelliJ, link `sdk/pom.xml` and `tools/pom.xml` as Maven projects; remove the old root Maven project if it was previously linked.

## Shared Common data layer

Zero and MessagePack serialization now reuse the supplied TenIO Common data sources, ported to
Java 7 under SDK packages. The SDK no longer maintains independent wire codecs. Existing
`DataMap`/`DataArray` calls remain supported, and native `ZeroMap`, `ZeroArray` and `MsgPackMap`
roots can be sent directly. Events are still registered manually.

See the [Common data port guide](docs/common-data-port.md) for native-container examples, package
mapping, source provenance, bounds and Java 7 adaptations. Third-party licensing is described in
[notices](sdk/src/main/resources/META-INF/NOTICE).

## Connect and register events

The SDK does not scan classes or use event annotations. Register each listener explicitly, then pump events from one application thread. A successful transport connection does not automatically log a player in: login is an application protocol.

```java
final TenioClient client = new TenioClient();

client.addEventListener(ClientEvent.Type.CONNECTED, new ClientListener() {
  @Override
  public void onEvent(ClientEvent event) {
    try {
      // The example-14 server accepts this demonstration login field.
      boolean queued = client.send(new DataMap().putString("name", "Alice"));
      if (!queued) {
        System.err.println("Login request was not queued; retry through the application flow.");
      }
    } catch (IOException exception) {
      System.err.println("Login request could not be encoded: " + exception.getMessage());
      exception.printStackTrace(System.err);
    } catch (IllegalStateException exception) {
      System.err.println("The connection is no longer available: " + exception.getMessage());
    }
  }
});

Subscription messages = client.addEventListener(ClientEvent.Type.MESSAGE,
    new ClientListener() {
      @Override
      public void onEvent(ClientEvent event) {
        System.out.println(DebugText.format(event.getMessage().getData()));
      }
    });

ClientListener failures = new ClientListener() {
  @Override
  public void onEvent(ClientEvent event) {
    // Decide whether to reconnect or show an error; there is no automatic retry.
    System.err.println(event.getType() + " on " + event.getTransport()
        + ": " + event.getReason());
    Throwable failure = event.getError();
    if (failure != null) {
      failure.printStackTrace(System.err);
    }
  }
};
client.addEventListener(ClientEvent.Type.ERROR, failures);
client.addEventListener(ClientEvent.Type.CONNECT_FAILED, failures);

client.connect(ClientOptions.Builder.newInstance("tcp://localhost:8032")
    .setWireFormat(WireFormat.ZERO)
    .build());

// Call repeatedly from the application loop, Swing timer or game render thread.
client.pollEvents(100);

// Later, during application teardown:
messages.remove();
client.close();
```

Imports are in `com.tenio.client`, `com.tenio.client.data`, `com.tenio.client.codec` and `com.tenio.client.util`, with `java.io.IOException`. The last two statements belong in teardown, not immediately after the first pump in a running application.

Callbacks run only inside `pollEvents`; keep them short. `disconnect()` closes the current connection and permits another `connect()`. `close()` permanently disposes the client. Neither method waits for a server acknowledgement. Workers are daemon threads; console applications must keep their own event loop alive.

## Handle failures explicitly

SDK failures are reported through the calling API or the application's event listeners. Register failure listeners before connecting and keep pumping events, including after a transport closes.

| Failure or result | SDK contract | Application handling |
| --- | --- | --- |
| Serialization, packet validation or configured transform failure during `send`, `sendCommand` or a UDP send | Synchronous `IOException`; wrapped serializer/transform failures retain their cause | Catch the exception at the call site and decide whether to correct or discard the request. The SDK does not also queue the same synchronous failure as `ERROR`. |
| Writer queue cannot admit the packet | Send returns `false`; the packet was not queued | Apply an explicit retry, replacement or discard policy. Rejection can result from capacity/byte limits or a queue closed by a concurrent disconnect. |
| Send attempted without the required connection/UDP registration state | `IllegalStateException` | Correct the application's lifecycle or wait for the required state. |
| Connection or stream handshake fails | `CONNECT_FAILED`, then `DISCONNECTED`, with the failure available through `getError()` | Handle the failed attempt and choose whether to reconnect. |
| Asynchronous TCP/TLS or WebSocket read/write/codec failure | `ERROR`, then `DISCONNECTED` | Inspect the exception and update connection state. A read/codec failure uses reason `IO_ERROR`. |
| Asynchronous UDP receive/decode/write failure while the stream remains open | `ERROR`, then `UDP_CLOSED`, with the same failure and reason | Inspect `getError()` on `ERROR`; use `UDP_CLOSED` to update UDP state. Read/decode and write failures use `UDP_READ_ERROR` and `UDP_WRITE_ERROR`. |
| Direct native serializer or collection utility rejects invalid data | Its documented runtime exception | Handle that direct utility call explicitly, or use `ZeroCodec`, `MessagePackCodec` or `PacketCodec` for the checked codec boundary. |

`getLastError()` retains the most recent asynchronous failure. A UDP shutdown caused by an already-reported stream failure does not generate another `ERROR` for that same failure. `UDP_CLOSED` remains a lifecycle event and may also occur during a normal close, so its `getError()` can be null. Keep error reporting in the failure handler to avoid displaying the same exception again in each lifecycle handler.

If the callback queue count or byte budget overflows, the SDK closes the affected connection and replaces queued events with `EVENT_OVERFLOW` diagnostics. The byte budget counts serialized payload bytes after reversing transforms, not exact Java heap occupancy. A diagnostic from a retired generation cannot abort its replacement. That overflow policy supersedes the normal event sequences above.

## LibGDX integration

Keep the SDK in the shared game module; the Swing tools are a separate optional artifact. Register listeners in `create()`, call `client.pollEvents(100)` from `render()`, and call `client.close()` from `dispose()`. This keeps Scene2D and game state changes on the render thread without an SDK dependency on LibGDX. If another thread owns event pumping, marshal game changes through the framework dispatcher yourself. Android/iOS packaging and TLS providers remain the responsibility of that platform's build; JVM compatibility tests do not replace device testing.

## Payloads and commands

```java
DataMap request = new DataMap()
    .putString("text", "Hello TenIO")
    .putInteger("score", 42);
try {
  boolean queued = client.sendCommand((short) 1, request);
  if (!queued) {
    System.err.println("Command was not queued; apply the application's retry policy.");
  }
} catch (IOException exception) {
  System.err.println("Command could not be encoded: " + exception.getMessage());
  exception.printStackTrace(System.err);
} catch (IllegalStateException exception) {
  System.err.println("Cannot send in the current connection state: " + exception.getMessage());
}
```

`queued` means admitted to the local writer queue. It is not a delivery acknowledgement. A false result means local queue rejection, including capacity limits or a queue closed by a concurrent disconnect; the application decides whether to retry, replace or discard the request. A WebSocket message above its provider limit throws IOException before admission and does not close the connection.

`sendCommand` copies the top-level fields and adds short `op`. This matches the example policy. A server using another `ClientCommandPolicy` should use `send()` with its own envelope. Command codes, login fields, heartbeat operations and recovery credentials belong to the application, not the transport protocol.

`DataMap` and `DataArray` support null, booleans, byte/short/int/long, float/double, strings, nested maps/arrays and typed primitive/string arrays. Zero preserves explicit numeric widths; MessagePack may normalize integer widths. Integral getters check range and reject floating-point truncation. MessagePack requests require a map root to match Core. Collections are mutable and should not be changed concurrently with serialization. Treat received payloads as read-only when several listeners share them.

Received non-binary MessagePack arrays are represented as `DataArray`. Typed getters such as `getIntegerArray()` also accept that representation and convert compatible elements, including empty arrays. `getArray()` continues returning the stored container. Direct typed Java arrays retain their existing identity and behavior.

## Default behavior and extension points

| API / behavior | Default | How to change it |
| --- | --- | --- |
| `ClientOptions.Builder` | Zero format | `setWireFormat(WireFormat.MESSAGE_PACK)` |
| Reliable endpoint | Explicit URI | `tcp://host:port`, `tls://host:port`, `ws://host/path`, `wss://host/path` |
| TCP/TLS port | Required | Supply the port in the URI |
| WS/WSS port | 80/443 | Supply a different URI port |
| Connect and handshake timeout | 5,000 ms | `setConnectTimeoutMillis()`; OS DNS and socket writes have separate lifecycle behavior |
| Packet bound | 1 MiB; maximum configurable 16 MiB; nesting depth 64 | `setMaximumPacketBytes()` |
| Outbound admission | 128 queued messages and 4 MiB per transport; byte bound includes the active write | `setOutboundLimits()`; byte limit must accommodate the packet bound plus framing |
| Callback queue | 512 events and 16 MiB decoded serialized payload bytes; no worker dispatches callbacks | `new TenioClient(capacity, maximumEventBytes)` and regular `pollEvents(maximum)` |
| Event overflow | Closes the affected connection; preserves bounded terminal diagnostics | Pump more often or increase the queue; inspect statistics |
| Reconnect | Explicit, after disconnect/failure | Application retry policy using a fresh `connect()` |
| Subscription | Explicit registration; duplicate listener registration is idempotent | `Subscription.remove()` or `removeEventListener()` |
| Listener failure | Isolated; retained by `getLastError()` and queued once as `ERROR` | Handle diagnostics and keep callbacks short |
| Login, room, chat and application command schema | No automatic requests | Application-owned messages and command handlers |
| Reliable connection heartbeat | Disabled | `startHeartbeat(intervalMillis, payloadFactory)` after login |
| UDP NAT keepalive | Disabled | `startUdpKeepAlive(intervalMillis, payloadFactory)` after registration |
| UDP registration | Default Core `d` body; subsequent packets contain integer `u` plus `d` | `sendUdpRaw()` for an application-specific datagram policy |
| UDP delivery | Unreliable, unordered, peer-filtered socket | Add application sequence/acknowledgement logic where required |
| Datagram companion | Optional for both TCP/TLS and WS/WSS | Use an eligible named reliable server listener, an application-advertised UDP port and fresh authenticated registration |
| Compression | No automatic outgoing compression | `setCompression(new ZlibCompression(), thresholdBytes)` matching the server; threshold 0 disables outgoing compression |
| Packet encryption | No built-in algorithm or keys | `setEncryption(PayloadTransform)` matching the server |
| TLS/WSS | Platform trust store, hostname checks, TLS 1.2+ | `setSslSocketFactory()` with the intended trust store |
| WebSocket | Binary messages; masked frames up to 64 KiB; outbound messages up to 1 MiB including the TenIO header; bounded inbound fragments/control frames | No negotiated extensions/subprotocols; close/disconnect tears down the socket |
| HTTP | Explicit synchronous GET/POST, bounded body, no redirect following | `HttpClient.request()` with timeout and size bounds; run off UI/render thread |
| State mirror | Explicit snapshot, consecutive deltas, gap/reset requests snapshot | Application routes responses to `ReplicatedStateView` |
| Recovery | In-memory credentials and applied cursor; no automatic login/replay/persistence | Application adapter through `RecoveryState.Protocol` |
| Debug formatting | Credential-like fields redacted; strings, depth and output bounded | `DebugText.format()`; custom displays must preserve credential privacy |

## Server compatibility

The SDK retains its independent `1.0.1` artifact version. Server integration examples target
`tenio-runtime:2.0.0` and `tenio-examples:2.0.0`; client applications do not depend on those server artifacts.
Existing listener registration and event pumping remain explicit, with no annotation scanning. The SDK selects the configured server endpoint by URI, not by server-side listener name. A player has one primary reliable connection (TCP/TLS or WS/WSS); a UDP association is available only if the current Stream or Message listener is configured as a dependency of the Datagram listener. The example uses named listeners `game` (TCP 8032), `web` (WebSocket 8033) and `motion` (UDP 20004, depends on `game` or `web`). Native JVM clients can use an authenticated UDP companion with either reliable transport. Browser WebSocket clients cannot open raw UDP sockets and use the reliable connection alone. The application advertises the eligible companion port rather than assuming a global UDP port.

| Core rule | Client behavior |
| --- | --- |
| Automatic commands require an application `ClientCommandPolicy` | Send the envelope expected by that policy. Example 14 uses a short `op` field; the SDK does not reserve application command fields. |
| WebSocket frames are limited to 64 KiB and messages to 1 MiB | The SDK splits outgoing binary messages into masked binary/continuation frames. The message bound includes the TenIO header; increasing the local packet option does not raise Core's limit. |
| The default Datagram policy rejects at 90% packet occupancy or a hard packet/byte limit | UDP responses can be lost under congestion. Use application sequence/retry logic or TCP when appropriate. |
| Delivery modes control queued replacement and expiry without overriding admission or reordering packets | No extra SDK wire field or end-to-end acknowledgement is implied. The showcase exercises the three modes. |
| Optional primary-connection receive timeout uses reliable application messages | Configure a heartbeat over the current TCP/TLS or WS/WSS connection independently of UDP NAT maintenance. Provider control frames, UDP activity and server writes are not substitutes. Neither timer starts until requested by the application. |
| Recovery, directory and state payloads are application-defined | Example 14 supplies adapters and serialization; the SDK does not assume a universal server application protocol. |

### Datagram registration ownership

Capture both generations before sending an authenticated application registration. Validate the response
and apply the returned routing identifier to the captured owner. Example 14 returns the
application field `routing`, while ordinary associated UDP packets retain the integer `u`
and nested payload `d` fields:

```java
final long connectionId = client.getConnectionId();
final long udpId = client.getUdpId();
boolean queued = client.sendUdpRegistration(registration);
// Later, after the application validates the registration response:
client.setUdpRoutingId(connectionId, udpId, routingId);
```

Check the send result before waiting for a response. The generation-aware setter refuses a closed
or replaced socket. UDP messages and lifecycle events expose their originating socket through
`ClientEvent.getUdpId()`. The older single-argument setter remains available for immediate,
current-owner use; asynchronous or retained responses must use the exact initiating generations.

## Reliable connection heartbeat and UDP keepalive

These are independent clocks. An application heartbeat over TCP/TLS or WS/WSS keeps the primary reliable connection active when the server enables the receive timeout; UDP keepalive refreshes the NAT mapping. UDP traffic, WebSocket control frames and server writes do not refresh the primary application-receive deadline.

Start reliable connection heartbeats **after successful application login**, and UDP keepalive **after authenticated registration**:

```java
client.startHeartbeat(5000, new KeepAlivePayload() {
  @Override
  public Object create() {
    return new DataMap().putShort("op", (short) 12);
  }
});

// After opening UDP, validating the registration reply and setting its routing ID:
client.startUdpKeepAlive(10000, new KeepAlivePayload() {
  @Override
  public Object create() {
    return new DataMap().putShort("op", (short) 12);
  }
});
```

Operation 12 is specific to example 14. The SDK never assumes a server heartbeat opcode. Factories run on daemon scheduler threads and must be fast and thread-safe. A null result skips one attempt. Stream attempts start after one interval; UDP attempts start immediately. Closing/replacing a connection cancels its tasks, and late factory results cannot be sent into a replacement connection. A reliable connection heartbeat factory failure closes that connection; a UDP factory failure reports an error and allows later UDP attempts. Restart the reliable connection heartbeat after successful recovery. The server may configure a new listener without a UDP companion. Obtain the UDP port from the application response for the recovered connection, then register with its fresh token/routing ID if offered. The previous UDP association cannot be reused.

The example uses separate 5-second reliable and 10-second UDP heartbeats with a 30-second server-side primary-connection receive timeout. The server controls the timeout independently of the SDK.

## Build verification

Use JDK 17 for both independent Maven projects. The SDK's Maven test phase runs Java 7-compatible
JUnit regressions for wire validation, exact UDP ownership, keepalive cancellation, callback overflow,
WebSocket limits, byte budgets and state recovery. Checkstyle enforces explicit imports, braces,
documented constants and constructor-based instance initialization in named classes. Javadoc warnings fail the package build.

```sh
mvn -f sdk/pom.xml -Dgpg.skip=true clean install
mvn -f tools/pom.xml -Dgpg.skip=true clean verify
python verification/check-showcase.py --artifact-only
```

Start Example 14 on a current TenIO server before running the eight real-server walkthroughs.
The local unit tests do not require a separate server.

## Test clients

```sh
# Native operating-system look and feel, statistics table, command input and output.
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar

# Console client; enter help for commands.
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar --console
```

The window supports Up/Down command recall and `clear`. Connection and HTTP actions run away from Swing's event thread. Diagnostic output is bounded; credential-bearing commands are excluded from window history. The generic tools do not assume an application's login/heartbeat schema.

```text
connect tcp://localhost:8032 zero
login Alice
command 1 text:string="Hello SDK"
command 6
command 7
command 8
stats
http http://localhost:9999/ping
clear
```

Typed fields use `key:type=value`; supported types are `string`, `boolean`, `byte`, `short`, `int`, `long`, `float`, `double`, `null`, and `hex`. `help` lists UDP setup and raw send commands. The finite walkthrough below handles credential-based registration and recovery programmatically without printing tokens.

Server admission is independent of the SDK. With default built-in Stream and Message listeners, TenIO sizes the listener-local physical cap from the configured Player target plus effective concurrent admissions (capped at 65,535). The shared Player and per-IP limits are separate. A physical or pre-registration IP refusal can close before an application reply; a registered connection may receive a final application-defined refusal. Treat early closure as a connection failure, not a successful login or a specific Player-capacity error; apply bounded reconnect backoff. No new client fields or wire-format changes are required.

**Verified interoperability:** the SDK and tools passed 15 and 3 tests respectively, Java 7 bytecode and bundled SDK checks, and all eight Example 14 TCP/WebSocket recovery and Zero/MessagePack walkthroughs with authenticated Datagram delivery against the verified Core candidate.

## Example 14: one end-to-end application

Build the SDK and tools as above. Use the same isolated Maven repository for the Core reactor and its consumers when verifying local candidate artifacts. Follow the [examples build instructions](https://github.com/congcoi123/tenio-examples) to package the examples with Java 21 against those artifacts. From the examples directory:

```sh
java -Dlog4j.configurationFile=log4j2.sdk-showcase.xml -cp target/tenio-examples-2.0.0-jar-with-dependencies.jar com.tenio.examples.example14.TestServerSdkShowcase configuration.example14.xml
```

The dedicated INFO logger avoids dumping the demonstration's authentication payloads. Start the SDK walkthrough from this SDK repository in another terminal; this client can run under Java 7:

```sh
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar --showcase tcp://localhost:8032 http://localhost:9999/ping zero
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar --showcase tcp://localhost:8032 http://localhost:9999/ping msgpack
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar --showcase ws://localhost:8033/websocket http://localhost:9999/ping zero
java -jar tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar --showcase ws://localhost:8033/websocket http://localhost:9999/ping msgpack
```

Run the complete matrix from this SDK repository after starting the packaged Example 14 server:

```sh
python verification/check-showcase.py
```

For a single cross-transport walkthrough, append a recovery URI to the showcase command (e.g. `ws://localhost:8033/websocket` after the TCP command).

The verification checks every packaged class for Java 7-compatible bytecode, confirms that the tools bundle the exact SDK class contents without server classes, then executes eight walkthroughs: each initial reliable listener, each recovery listener (including cross-transport recovery), and both wire formats. Each walkthrough checks authenticated UDP on initial login and fresh registration after replacement. Use `--artifact-only` for the offline artifact checks, `--java` to select the client JVM, or `--tcp`, `--websocket` and `--http` for alternative fixture endpoints.

| Example capability | What the walkthrough checks |
| --- | --- |
| Explicit events and login | Two independently registered SDK clients connect and log in |
| Client commands and execution | Application policy, named commands, player/room/inline/concurrent handlers |
| Rooms and channels | Create/join/leave, room chat and channel chat |
| Command protection | Burst rejection and accepted/rejected counters |
| Discovery | Bounded public room directory and short-lived subscription lifecycle |
| Replicated state | Snapshot, owner-writable ready flag, revision delta and stale-write handling |
| Delivery | Important, replaceable and best-effort response paths; not a congestion benchmark |
| Recovery | Disconnect, credential-based reconnect, rotated token and restored state |
| Reliable and Datagram transports | TCP+UDP and WebSocket+UDP, token-authenticated registration, UDP-only echo, new socket generation and fresh registration after same- or cross-transport recovery |
| HTTP | Core `/ping` endpoint |
| Scheduler | Counter advanced by an annotated server job |
| Server diagnostics | Configuration enables metrics, monitor, history and performance profiles; monitor opens only on graphical desktops |

The server accepts a local demonstration name rather than real account authentication. Its room/channel/ready protocol is an example, not a mandatory SDK command vocabulary. Recovery snapshots are application-defined; this demo does not claim durable replay or automatic recovery of arbitrary game state.

## License

[MIT](LICENSE).
