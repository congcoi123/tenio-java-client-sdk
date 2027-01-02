# TenIO Common data source reuse

The SDK includes a Java 7 source port of the TenIO Common data layer. The serialization code
has been reconciled against the source archive supplied as TenIO Common 1.1.0 on 8 December 2026.
`ZeroCodec` and `MessagePackCodec` delegate to the ported `ZeroUtility` and `MsgPackUtility`
implementations. The SDK keeps its independent Maven artifact version, 1.0.1.

## Included code

| Common package | SDK package | Purpose |
| --- | --- | --- |
| `com.tenio.common.data.zero` | `com.tenio.client.data.zero` | Zero types and collection contracts |
| `com.tenio.common.data.zero.implement` | `com.tenio.client.data.zero.implement` | Mutable and readonly collection implementations |
| `com.tenio.common.data.zero.utility` | `com.tenio.client.data.zero.utility` | Common Zero serializer/deserializer |
| `com.tenio.common.data.msgpack` | `com.tenio.client.data.msgpack` | Common MessagePack conversion |
| `com.tenio.common.data.msgpack.element` | `com.tenio.client.data.msgpack.element` | Common MessagePack map |
| `com.tenio.common.data` and `.common` | `com.tenio.client.data` and `.common` | Data contracts, factories, snapshots and generic containers |

Associated MessagePack exceptions are ported under `com.tenio.client.exception`. No Common
configuration, logger, server, scheduler or pool implementation is included. Packages are relocated
to prevent clashes when a desktop application also loads the Java 21 server libraries.

The source snapshot for this compatibility pass is `tenio-common(4).zip`, SHA-256
`4616fd0a49d509fdb5beac862aa16d0b64cec7b8fd9356c2ae01607b5e16d9f7`.
Its archive contains sources without a POM; 1.1.0 is the supplied version designation.
The MIT headers are retained. The SDK uses adapted source rather than a binary dependency
on the Java 21 Common JAR.

## Java 7 adaptations

- Replace inferred locals, pattern matching, switch expressions and newer resource syntax with
  equivalent explicit Java 7 code.
- Remove `java.io.Serial` annotations and replace newer immutable-collection factories and numeric
  byte-width constants. Readonly snapshots remain detached and unmodifiable.
- Use MessagePack's Java 7-compatible `msgpack-core:0.8.24`. Its shipped classes target version 51.
  Maven shades it into the SDK as `com.tenio.client.internal.msgpack`, retaining its Apache 2.0 license.
- Bound MessagePack library value-tree construction before allocation/recursion, then reuse Common's
  conversion and typed-array normalization. Bounded packing uses the same Common conversion logic.
  These adaptations retain the SDK's network-input safeguards without another wire parser.

The SDK pins MessagePack 0.8.24 for its Java 7 runtime requirement. The supplied Common archive
does not include its dependency declaration. Dependency-version compatibility is checked
separately from source compatibility; see the accompanying serialization-fix report for the
versions and checks actually run. Do not replace the bundled version with a Java 8-targeted
JAR in a Java 7 application.

## Existing and native containers

The existing `DataMap`/`DataArray` convenience API remains supported. Its codecs adapt containers
to Common's model, delegate serialization, and adapt received values back to the existing SDK API.
This conversion creates intermediate containers; using native Zero/MessagePack roots for sending
avoids that convenience-container conversion. It does not avoid serialization itself.

Native Zero example:

```java
import com.tenio.client.data.DataUtility;
import com.tenio.client.data.zero.ZeroMap;
import java.io.IOException;

ZeroMap request = DataUtility.newZeroMap();
request.putShort("op", (short) 1);
request.putString("text", "Hello");
try {
  if (!client.send(request)) { // The connection must use WireFormat.ZERO.
    System.err.println("Zero request was not queued.");
  }
} catch (IOException exception) {
  exception.printStackTrace(System.err);
} catch (IllegalStateException exception) {
  System.err.println("The connection is not available: " + exception.getMessage());
}
```

Native MessagePack example:

```java
import com.tenio.client.data.DataUtility;
import com.tenio.client.data.msgpack.element.MsgPackMap;
import java.io.IOException;

MsgPackMap request = DataUtility.newMsgMap();
request.put("op", Short.valueOf((short) 1));
request.put("text", "Hello");
try {
  if (!client.send(request)) { // The connection must use WireFormat.MESSAGE_PACK.
    System.err.println("MessagePack request was not queued.");
  }
} catch (IOException exception) {
  exception.printStackTrace(System.err);
} catch (IllegalStateException exception) {
  System.err.println("The connection is not available: " + exception.getMessage());
}
```

The same roots can be used inside the standard UDP envelope. Received SDK messages still expose
`DataMap`/`DataArray`; applications needing native decoding can call the ported utilities directly.
Use `DebugText.format` for diagnostics: native Common collections are summarized without contents.
Native Common `toString()` methods retain their original Common behavior.

Received MessagePack arrays other than binary data are stored as `DataArray` in the convenience
API. `getArray()` continues to return that container. Typed array getters also accept it and
convert compatible elements to the requested Java array, with range checks for integral values.
They leave the stored container unchanged. Already-typed Java arrays retain their existing behavior.
Native `MsgPackMap` getters normalize an untyped decoded empty array to the requested empty type. Scalar integers normalize to Integer or Long by signed range, and narrowing integral getters reject fractional, non-finite or out-of-range values.
MessagePack does not preserve the original numeric width or element type of an empty array.

## Bounds and semantics

Common's limits apply in addition to the configured SDK packet bound: Zero lengths backed by signed
shorts are at most 32,767, a binary value is at most 8 MiB, a whole Zero payload is at most 16 MiB,
and nesting is bounded to 64 levels beyond the root. MessagePack input is limited to 16 MiB,
collections to 1,000,000 entries/elements, and value depth to 64 with the root at depth zero.
Map keys, string/binary payloads and nested collection lengths are checked before their reads
and allocations. Duplicate keys, malformed UTF-8 and malformed Unicode on encoding are rejected. Encoder and decoder depth accounting use the same value levels.
SDK codec adapters report malformed/unsupported values as `IOException`; direct utility APIs
use runtime exceptions for invalid data. Wrapped serializer and configured-transform failures
retain their cause. Synchronous send failures are thrown to the caller, while asynchronous
transport failures are reported through client events. See the [README error contract](../README.md#handle-failures-explicitly)
for `ERROR`, `CONNECT_FAILED`, `DISCONNECTED` and `UDP_CLOSED` handling. The separately maintained
older game client core uses its own silent-discard behavior; this SDK retains explicit failures.
Zero encoding uses a bounded buffer that honors the configured SDK output limit during serialization. MessagePack output is bounded while packing.

## Updating the port

Compare changed Common data files against the supplied source snapshot, apply the Java 7
adaptations, then run the SDK Maven build and bidirectional Common/SDK compatibility checks.
Compile with `--release 7` and test on the intended runtime; a release-target compilation does
not replace a Java 7 or mobile-runtime execution test. Do not edit
Zero wire tags or MessagePack byte markers in the SDK codecs; those codecs are adapters only.

## Frozen independent wire fixtures

The byte-identical native payloads produced by the pre-audit Common 1.1.0 checkout
(dadbe7c) and Java Client SDK 1.0.1 checkout (6dd32cb) on JDK 17 are retained under
`sdk/src/test/resources/wire-golden/`. Both fixtures are synthetic and contain no user data.

| Format | Size | SHA-256 |
| --- | ---: | --- |
| Zero | 124 bytes | `bb495f13c3205f2765c49dfa51976610fba77435b575c5fda5384455b19b1001` |
| MessagePack | 101 bytes | `5300183f5dd0b06ea10ed283149769da7fb75b931510d6ad98f9deefc2697ea2` |

The tests validate each hash, decode its original values, then construct the same native map
independently and compare its encoded bytes. The exact-byte witness uses the supported JDK 17
build environment; map key order itself is not a requirement for other interoperable peers.
