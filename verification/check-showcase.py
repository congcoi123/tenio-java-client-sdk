#!/usr/bin/env python3
"""Verify the standalone SDK artifacts and the packaged Example 14 server."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[1]
SDK = ROOT / "sdk/target/tenio-client-1.0.1.jar"
TOOLS = ROOT / "tools/target/tenio-client-tools-1.0.1-jar-with-dependencies.jar"
JAVA_7_MAJOR = 51
SHOWCASE_TIMEOUT_SECONDS = 120
SERVER_PACKAGE = "com/tenio/core/"


def inspect_artifact(path):
    """Reject newer bytecode or bundled server classes; identify exact artifact contents."""
    with zipfile.ZipFile(path) as archive:
        license_bytes = archive.read("META-INF/LICENSE").decode("utf-8").replace("\r\n", "\n")
        expected_license = (ROOT / "LICENSE").read_text(encoding="utf-8").replace("\r\n", "\n")
        if license_bytes.strip() != expected_license.strip():
            raise ValueError(f"{path.name} has an incorrect first-party MIT license")
        for notice in ("META-INF/NOTICE", "META-INF/licenses/msgpack-LICENSE.txt"):
            if not archive.read(notice).strip():
                raise ValueError(f"{path.name} lacks {notice}")
        classes = {}
        for name in archive.namelist():
            if not name.endswith(".class"):
                continue
            if name.startswith(SERVER_PACKAGE):
                raise ValueError(f"{path.name} bundles server class {name}")
            data = archive.read(name)
            magic, _, major = struct.unpack(">IHH", data[:8])
            if magic != 0xCAFEBABE or major > JAVA_7_MAJOR:
                raise ValueError(f"{path.name}: incompatible class {name} (major {major})")
            if name in classes:
                raise ValueError(f"{path.name}: duplicate class {name}")
            classes[name] = hashlib.sha256(data).hexdigest()
        if not classes or "com/tenio/client/TenioClient.class" not in classes:
            raise ValueError(f"{path.name} does not contain the SDK")
        return classes


def check_artifacts(sdk, tools):
    """Check that the tool really bundles the candidate SDK rather than a stale dependency."""
    sdk_classes = inspect_artifact(sdk)
    tool_classes = inspect_artifact(tools)
    for name, digest in sdk_classes.items():
        if tool_classes.get(name) != digest:
            raise ValueError(f"Tool contains a missing or different SDK class: {name}")
    if "com/tenio/client/tools/Launcher.class" not in tool_classes:
        raise ValueError("Missing executable tools entry point")
    return {
        "sdkClasses": len(sdk_classes),
        "toolClasses": len(tool_classes),
        "sdkSha256": hashlib.sha256(sdk.read_bytes()).hexdigest(),
        "toolsSha256": hashlib.sha256(tools.read_bytes()).hexdigest(),
        "java7BytecodeVerified": True,
        "bundledSdkVerified": True,
        "licenseVerified": True,
    }


def check_endpoint(java, tools, endpoint, recovery_endpoint, http, wire_format):
    """Run a bounded walkthrough; never echo credential-bearing server payloads."""
    result = subprocess.run(
        [java, "-jar", str(tools), "--showcase", endpoint, http, wire_format, recovery_endpoint],
        capture_output=True, text=True, timeout=SHOWCASE_TIMEOUT_SECONDS, check=False,
    )
    expected_format = {"zero": "ZERO", "msgpack": "MESSAGE_PACK"}[wire_format]
    scheme = endpoint.split(":", 1)[0]
    recovery_scheme = recovery_endpoint.split(":", 1)[0]
    marker = f"PASS: {expected_format} {scheme} -> {recovery_scheme} SDK showcase (no credentials printed)"
    if result.returncode or marker not in result.stdout.splitlines():
        # The walkthrough's exception class/message describes a failed check without printing
        # captured application payloads or credentials.
        raise RuntimeError(f"{scheme}->{recovery_scheme}/{wire_format} walkthrough failed (exit {result.returncode})")
    return {"transport": scheme, "recoveryTransport": recovery_scheme,
            "format": wire_format, "datagramVerified": True, "passed": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java", help="Path to the client JVM executable")
    parser.add_argument("--sdk-jar", type=Path, default=SDK)
    parser.add_argument("--tools-jar", type=Path, default=TOOLS)
    parser.add_argument("--tcp", default="tcp://localhost:8032")
    parser.add_argument("--websocket", default="ws://localhost:8033/websocket")
    parser.add_argument("--http", default="http://localhost:9999/ping")
    parser.add_argument("--artifact-only", action="store_true")
    args = parser.parse_args()
    try:
        report = check_artifacts(args.sdk_jar, args.tools_jar)
        checks = []
        if not args.artifact_only:
            for endpoint in (args.tcp, args.websocket):
                for recovery_endpoint in (args.tcp, args.websocket):
                    for wire_format in ("zero", "msgpack"):
                        checks.append(check_endpoint(args.java, args.tools_jar, endpoint, recovery_endpoint,
                                                     args.http, wire_format))
        report.update(status="passed", serverWalkthroughs=checks)
        print(json.dumps(report, indent=2))
    except (OSError, KeyError, ValueError, RuntimeError, subprocess.TimeoutExpired, zipfile.BadZipFile) as error:
        print(f"SDK verification failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
