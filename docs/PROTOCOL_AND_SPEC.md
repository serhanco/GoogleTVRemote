# Google TV Remote — Protocol v2 & Product Specification

> **Target Devices:** Poco X6 Pro (Android 14 / HyperOS, 6.67" AMOLED, X-axis haptics, built-in IR blaster) controlling a **Dijitsu Google TV** (and any Android TV / Google TV device supporting Android TV Remote Service v2).  
> **Stack:** Native Android (Kotlin + Jetpack Compose + Coroutines + NsdManager + Protobuf / Wire).

---

## Table of Contents

1. [Android TV Remote Protocol v2 Specification](#1-android-tv-remote-protocol-v2-specification)
   - [1.1 mDNS Service Discovery](#11-mdns-service-discovery)
   - [1.2 Wire Framing (Varint Length-Prefixed Protobuf)](#12-wire-framing-varint-length-prefixed-protobuf)
   - [1.3 TLS & Client Certificate Management](#13-tls--client-certificate-management)
   - [1.4 Pairing Flow (TCP Port 6467)](#14-pairing-flow-tcp-port-6467)
   - [1.5 SHA-256 Pairing Secret Algorithm](#15-sha-256-pairing-secret-algorithm)
   - [1.6 Remote Control Flow (TCP Port 6466)](#16-remote-control-flow-tcp-port-6466)
   - [1.7 Key Injection, Long-Press, Volume & Power](#17-key-injection-long-press-volume--power)
   - [1.8 IME / Keyboard Text Input](#18-ime--keyboard-text-input)
   - [1.9 App Launching (`RemoteAppLinkLaunchRequest`)](#19-app-launching-remoteapplinklaunchrequest)
2. [Exact Protobuf Definitions](#2-exact-protobuf-definitions)
   - [2.1 `pairingmessage.proto`](#21-pairingmessageproto)
   - [2.2 `remotemessage.proto`](#22-remotemessageproto)
   - [2.3 Essential `RemoteKeyCode` Reference Table](#23-essential-remotekeycode-reference-table)
3. [Product & UX Specification](#3-product--ux-specification)
   - [3.1 Competitor Landscape & Design Principles](#31-competitor-landscape--design-principles)
   - [3.2 Core Features](#32-core-features)
   - [3.3 Smart Extras for Poco X6 Pro + Dijitsu Google TV](#33-smart-extras-for-poco-x6-pro--dijitsu-google-tv)
   - [3.4 Quick-Launch App Grid (Global + Turkish Streaming)](#34-quick-launch-app-grid-global--turkish-streaming)
   - [3.5 Screen Architecture & Layout](#35-screen-architecture--layout)
   - [3.6 Connection Lifecycle & Auto-Reconnect](#36-connection-lifecycle--auto-reconnect)
   - [3.7 Required Android Permissions & Manifest Entries](#37-required-android-permissions--manifest-entries)

---

## 1. Android TV Remote Protocol v2 Specification

Android TV / Google TV devices running **Android TV Remote Service** expose two Mutual TLS (mTLS) TCP endpoints on the local LAN:

| Port | Purpose | Framing | TLS Auth |
|------|---------|---------|----------|
| **6467** | Pairing (Polo v2) | Varint length-prefixed `PairingMessage` | Client sends self-signed RSA cert; accepts TV self-signed cert |
| **6466** | Remote Control | Varint length-prefixed `RemoteMessage` | Client sends **paired** RSA cert; TV rejects unpaired certs |

---

### 1.1 mDNS Service Discovery

- **Service Type:** `_androidtvremote2._tcp.`
- **Default Advertised Port:** `6466` (pairing port is `remotePort + 1`, i.e., `6467`).
- **Service Name:** Human-readable TV name (e.g., `Dijitsu Google TV`, `Living Room TV`).
- **TXT Records (optional):**
  - `bt`: TV Bluetooth MAC address (if present).
  - `fn`: Friendly name (fallback to `NsdServiceInfo.serviceName`).

#### Android `NsdManager` Implementation Notes
1. **MulticastLock:** Acquire `WifiManager.MulticastLock` (`setReferenceCounted(false)`) while actively scanning and release it immediately when scanning stops to save battery.
2. **API 34+ vs Legacy Resolution:**
   - On Android 14+ (API 34+, including Poco X6 Pro / HyperOS), prefer `NsdManager.registerServiceInfoCallback(...)` which resolves IPv4/IPv6 addresses cleanly without concurrency limits.
   - On API < 34, `NsdManager.resolveService(...)` **cannot run concurrently** (throws `FAILURE_ALREADY_ACTIVE`). Queue discovered services and resolve them one at a time.
3. **IPv4 Preference:** Filter resolved `InetAddress` entries to prefer `Inet4Address` (avoiding link-local IPv6 scope issues on local routers).
4. **Manual IP Fallback:** Always allow the user to enter an IP address manually (defaulting to remote port `6466`, pairing port `6467`) in case the Wi-Fi router blocks mDNS / multicast packets.

---

### 1.2 Wire Framing (Varint Length-Prefixed Protobuf)

Both port `6467` (pairing) and port `6466` (remote) use **unsigned base-128 Protobuf Varint** length prefixes before every serialized Protobuf message.

> **Important:** Do NOT use the legacy v1 4-byte big-endian length prefix. Protocol v2 uses **varint** framing on both ports.

#### Writing a Frame
```kotlin
fun writeVarintMessage(out: OutputStream, payload: ByteArray) {
    var value = payload.size
    val header = ByteArrayOutputStream(5)
    while ((value and 0x7F.inv()) != 0) {
        header.write((value and 0x7F) or 0x80)
        value = value ushr 7
    }
    header.write(value and 0x7F)
    out.write(header.toByteArray())
    out.write(payload)
    out.flush()
}
```

#### Reading a Frame
```kotlin
fun readVarintMessage(input: InputStream, maxSize: Int = 1_048_576): ByteArray {
    var length = 0
    var shift = 0
    while (true) {
        val b = input.read()
        if (b == -1) throw EOFException("Stream closed while reading varint length")
        length = length or ((b and 0x7F) shl shift)
        if ((b and 0x80) == 0) break
        shift += 7
        if (shift > 35) throw IOException("Malformed varint length")
    }
    if (length < 0 || length > maxSize) {
        throw IOException("Invalid frame length: $length")
    }
    val buffer = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val read = input.read(buffer, offset, length - offset)
        if (read == -1) throw EOFException("Unexpected EOF reading frame payload")
        offset += read
    }
    return buffer
}
```

---

### 1.3 TLS & Client Certificate Management

1. **Key Algorithm MUST be RSA (2048-bit):**
   - Do **not** use ECDSA. The pairing secret hash explicitly extracts the RSA **modulus** and **public exponent** from both client and server X.509 certificates.
2. **Self-Signed Client Certificate:**
   - Generate once on first app launch and persist in app-private storage (`context.filesDir`, e.g., PKCS#12 keystore `client_cert.p12` with a randomly generated password stored in `EncryptedSharedPreferences` / Android KeyStore, or PEM+PKCS8 files with `0600` permissions).
   - Subject DN: `CN=GoogleTvRemote, O=Personal, C=TR`
   - Validity: 25 years (e.g., `now - 1 day` to `now + 25 years`) to avoid clock-skew issues.
   - Signature algorithm: `SHA256withRSA`.
   - Use **BouncyCastle** (`org.bouncycastle:bcpkix-jdk18on`) to generate the self-signed X.509 v3 certificate cleanly on Android without relying on internal JDK APIs.
3. **TrustManager for TV Certificate:**
   - The TV presents a self-signed X.509 certificate.
   - Configure `SSLContext.getInstance("TLSv1.2")` (or `"TLS"`) with:
     - `KeyManagerFactory` loaded with the client PKCS#12 keystore.
     - A custom `X509TrustManager` that accepts the TV's self-signed certificate during pairing (and optionally verifies the pinned SHA-256 certificate fingerprint on subsequent remote connections to that TV).
4. **Extracting Certificates after Handshake:**
   - Call `sslSocket.startHandshake()`.
   - Server (TV) cert: `val serverCert = sslSocket.session.peerCertificates[0] as X509Certificate`
   - Client cert: `clientCert` (loaded from local keystore).

---

### 1.4 Pairing Flow (TCP Port 6467)

All messages on port `6467` are `PairingMessage` frames with `protocol_version = 2` and `status = STATUS_OK (200)`.

```
Client (Poco X6 Pro)                              TV (Dijitsu Google TV :6467)
  │                                                         │
  │──── TLS Handshake (mTLS, client sends RSA cert) ───────▶│
  │                                                         │
  │ 1. PairingRequest(service_name, client_name) ──────────▶│
  │◀─────────────────── 2. PairingRequestAck(server_name) ──│
  │                                                         │
  │ 3. PairingOption(HEX/6, preferred_role=INPUT) ─────────▶│
  │◀─────────────────── 4. PairingOption(output=HEX/6) ─────│
  │                                                         │
  │ 5. PairingConfiguration(HEX/6, client_role=INPUT) ─────▶│
  │◀─────────────────── 6. PairingConfigurationAck ─────────│
  │                                                         │
  │                  [TV displays 6-char hex PIN on screen] │
  │                  [User types PIN into phone app]        │
  │                  [Client verifies checksum & SHA-256]   │
  │                                                         │
  │ 7. PairingSecret(secret = 32-byte SHA-256 digest) ─────▶│
  │◀─────────────────── 8. PairingSecretAck(secret) ────────│
  │                                                         │
  │──── Close :6467, save TV, connect to :6466 ────────────▶│
```

#### Step-by-Step Message Details
1. **Client -> TV (`pairing_request`):**
   - `protocol_version = 2`
   - `status = STATUS_OK` (`200`)
   - `pairing_request = PairingRequest(service_name = "androidtvremote2", client_name = "Poco X6 Pro")`
2. **TV -> Client (`pairing_request_ack`):**
   - Verify `status == STATUS_OK (200)` and `pairing_request_ack` is present.
3. **Client -> TV (`pairing_option`):**
   - `protocol_version = 2`
   - `status = STATUS_OK` (`200`)
   - `pairing_option = PairingOption(`
     - `input_encodings = [PairingEncoding(type = ENCODING_TYPE_HEXADECIMAL (3), symbol_length = 6)]`
     - `preferred_role = ROLE_TYPE_INPUT (1)`
   - `)`
4. **TV -> Client (`pairing_option`):**
   - Verify `status == STATUS_OK (200)`.
5. **Client -> TV (`pairing_configuration`):**
   - `protocol_version = 2`
   - `status = STATUS_OK` (`200`)
   - `pairing_configuration = PairingConfiguration(`
     - `encoding = PairingEncoding(type = ENCODING_TYPE_HEXADECIMAL (3), symbol_length = 6)`
     - `client_role = ROLE_TYPE_INPUT (1)`
   - `)`
6. **TV -> Client (`pairing_configuration_ack`):**
   - Verify `status == STATUS_OK (200)`. At this moment, the TV displays a **6-character hexadecimal PIN** (e.g. `3A7F1C`) on screen.
   - Keep the TLS socket open while waiting for user PIN input (TV typically times out after ~60 seconds).
7. **Client -> TV (`pairing_secret`):**
   - Compute the 32-byte SHA-256 secret (see [Section 1.5](#15-sha-256-pairing-secret-algorithm)).
   - Send `PairingMessage(protocol_version = 2, status = STATUS_OK, pairing_secret = PairingSecret(secret = digest))`.
8. **TV -> Client (`pairing_secret_ack`):**
   - If `status == STATUS_OK (200)`: Pairing succeeded! The TV has permanently trusted the client certificate. Close port `6467` and open port `6466`.
   - If `status == STATUS_BAD_SECRET (402)`: Wrong PIN; TV will close the socket and pairing must restart from step 1.

---

### 1.5 SHA-256 Pairing Secret Algorithm

> **CRITICAL IMPLEMENTATION DETAIL:** Java/Kotlin `BigInteger.toByteArray()` emits signed two's-complement big-endian bytes, which prepends a leading `0x00` byte whenever the most significant bit is `1` (`>= 0x80`). **You MUST strip all leading `0x00` bytes** from every modulus and exponent before feeding them into SHA-256, otherwise pairing will fail with `STATUS_BAD_SECRET (402)`.

#### Exact Input Order & Checksum Verification
Given:
- `clientPub = clientCert.publicKey as RSAPublicKey`
- `serverPub = serverCert.publicKey as RSAPublicKey`
- `pinHex`: 6-character hex string entered by user (e.g., `"3A7F1C"`), normalized by trimming whitespace and uppercasing.

1. Convert `pinHex` (6 hex chars) into **3 raw bytes**: `codeBytes = hexToBytes(pinHex)`.
   - `expectedFirstByte = codeBytes[0]` (first 2 hex characters — acts as a checksum byte).
   - `nonce = codeBytes.copyOfRange(1, 3)` (last 4 hex characters = 2 bytes).
2. Hash the 5 byte arrays in this **exact order**:
   1. `clientPub.modulus` (unsigned big-endian, leading `0x00` stripped)
   2. `clientPub.publicExponent` (unsigned big-endian, leading `0x00` stripped)
   3. `serverPub.modulus` (unsigned big-endian, leading `0x00` stripped)
   4. `serverPub.publicExponent` (unsigned big-endian, leading `0x00` stripped)
   5. `nonce` (`codeBytes[1..2]`, 2 bytes)
3. **Client-Side Verification (before sending to TV):**
   - Check `digest[0] == codeBytes[0]`.
   - If unequal, the user mistyped the PIN! Reject locally and let the user re-enter immediately without killing the pairing session on the TV.

#### Reference Kotlin Implementation
```kotlin
fun BigInteger.toUnsignedMinimalBytes(): ByteArray {
    val raw = this.toByteArray()
    var start = 0
    while (start < raw.size - 1 && raw[start] == 0.toByte()) {
        start++
    }
    return if (start == 0) raw else raw.copyOfRange(start, raw.size)
}

fun computePairingSecret(
    clientCert: X509Certificate,
    serverCert: X509Certificate,
    pinHex: String
): Result<ByteArray> {
    val cleanPin = pinHex.trim().uppercase()
    if (!cleanPin.matches(Regex("^[0-9A-F]{6}$"))) {
        return Result.failure(IllegalArgumentException("PIN must be 6 hex characters"))
    }
    val codeBytes = ByteArray(3) { i ->
        cleanPin.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    val nonce = codeBytes.copyOfRange(1, 3)

    val clientKey = clientCert.publicKey as RSAPublicKey
    val serverKey = serverCert.publicKey as RSAPublicKey

    val digest = MessageDigest.getInstance("SHA-256").apply {
        update(clientKey.modulus.toUnsignedMinimalBytes())
        update(clientKey.publicExponent.toUnsignedMinimalBytes())
        update(serverKey.modulus.toUnsignedMinimalBytes())
        update(serverKey.publicExponent.toUnsignedMinimalBytes())
        update(nonce)
    }.digest()

    if (digest[0] != codeBytes[0]) {
        return Result.failure(IllegalArgumentException("PIN checksum mismatch — check TV screen"))
    }
    return Result.success(digest)
}
```

---

### 1.6 Remote Control Flow (TCP Port 6466)

Once paired, connect to `tvIp:6466` over TLS using the **same client RSA certificate**.

```
Client (Poco X6 Pro)                              TV (Dijitsu Google TV :6466)
  │                                                         │
  │──── TLS Handshake (mTLS with paired client cert) ──────▶│
  │                                                         │
  │◀─────────────────── 1. RemoteConfigure(code1, info) ────│
  │ 2. RemoteConfigure(code1=622, device_info) ────────────▶│
  │                                                         │
  │◀─────────────────── 3. RemoteSetActive(active) ─────────│
  │ 4. RemoteSetActive(active=622) ────────────────────────▶│
  │                                                         │
  │◀─────────────────── 5. RemoteStart(started=true) ───────│
  │◀─────────────────── 6. RemoteSetVolumeLevel(...) ───────│
  │◀─────────────────── 7. RemoteImeKeyInject(app_info) ────│
  │                                                         │
  │  ═══════════════ Active Session Loop ═════════════════  │
  │◀─────────────────── RemotePingRequest(val1=N) ──────────│ (every ~5s)
  │ RemotePingResponse(val1=N) ────────────────────────────▶│ (reply ASAP!)
  │                                                         │
  │ RemoteKeyInject(key_code, direction) ──────────────────▶│
  │ RemoteAppLinkLaunchRequest(app_link) ──────────────────▶│
  │ RemoteImeBatchEdit(ime_counter, field_counter, edit) ──▶│
```

#### Handshake & Feature Bitmask (`code1 = 622`)
- When the TV sends `RemoteConfigure`, reply with:
  ```protobuf
  remote_configure {
    code1: 622
    device_info {
      model: "<Build.MODEL>"        // e.g. "2311DRK48G" or "POCO X6 Pro"
      vendor: "<Build.MANUFACTURER>" // e.g. "Xiaomi"
      unknown1: 1
      unknown2: "1"
      package_name: "com.serhan.googletvremote"
      app_version: "1.0.0"
    }
  }
  ```
- Why `622`? It is the standard capability bitmask used by `androidtvremote2` (enabling Key Injection, Power, Volume status, IME text input, and App Link launching). If the TV advertises a subset in its `RemoteConfigure.code1`, using `622` (or `622 and tvCode1` if non-zero, defaulting to `622`) ensures full compatibility.
- When the TV sends `RemoteSetActive`, immediately reply with `RemoteSetActive(active = 622)`.
- **Session Ready:** Once `RemoteStart` is received (or after sending `RemoteSetActive`), the session is live!
  - `RemoteStart.started == true` means the TV screen is awake/powered on; `false` means standby/screen off.
  - `RemoteSetVolumeLevel` provides `volume_level`, `volume_max`, and `volume_muted` for live UI display.
  - `RemoteImeKeyInject` provides `app_info.app_package` (the currently foregrounded app on the TV!) and `text_field_status` (for IME sync).

#### Keepalive (`RemotePingRequest` / `RemotePingResponse`)
- The TV sends `RemotePingRequest(val1 = X)` approximately every **5 seconds**.
- The client **must** reply immediately with `RemotePingResponse(val1 = X)` echoing the exact `val1`.
- If the client fails to respond within ~10–15 seconds, the TV terminates the socket.
- **Client Watchdog:** Track `lastReceivedTimestampMs`. If no message (ping or state update) arrives for **15 seconds**, treat the connection as dead, close the socket, and trigger auto-reconnect.

---

### 1.7 Key Injection, Long-Press, Volume & Power

All button presses use `RemoteKeyInject`:
```protobuf
remote_key_inject {
  key_code: KEYCODE_DPAD_UP
  direction: SHORT // or START_LONG / END_LONG
}
```

- **Standard Tap:** Send `direction = SHORT (3)`.
- **Long-Press / Press-and-Hold:**
  - On finger down (after ~250ms hold threshold, or immediately for volume/D-pad hold): send `direction = START_LONG (1)`.
  - On finger up / cancel: send `direction = END_LONG (2)`.
  - Always guarantee `END_LONG` is sent on pointer cancel / composition disposal so keys never get stuck!
  - Useful long-press behaviors on Google TV:
    - Long-press `KEYCODE_HOME (3)` -> Recent apps / app switcher.
    - Long-press `KEYCODE_POWER (26)` -> Power / Restart / Sleep menu.
    - Long-press `KEYCODE_DPAD_CENTER (23)` -> Context menu on tiles.
    - Long-press `KEYCODE_VOLUME_UP (24)` / `KEYCODE_VOLUME_DOWN (25)` -> Smooth continuous volume change.
- **Volume & Mute:**
  - Use `KEYCODE_VOLUME_UP (24)`, `KEYCODE_VOLUME_DOWN (25)`, `KEYCODE_VOLUME_MUTE (164)` (or `KEYCODE_MUTE (91)`).
  - Note: `RemoteAdjustVolumeLevel` is rarely supported directly by TVs; `RemoteKeyInject` with `KEYCODE_VOLUME_UP/DOWN/MUTE` is universally supported (including over HDMI-CEC soundbars!).
- **Power:**
  - `KEYCODE_POWER (26)` toggles power/standby. `KEYCODE_WAKEUP (224)` and `KEYCODE_SLEEP (223)` are also available.

---

### 1.8 IME / Keyboard Text Input

Google TV supports direct text injection when a text field is focused (e.g., YouTube search, Play Store search, Wi-Fi/login forms):

1. **Tracking TV IME State:**
   - Whenever the TV sends `RemoteImeKeyInject`:
     - Save `currentImeCounter = msg.app_info.counter`
     - Save `currentFieldCounter = msg.text_field_status.counter_field`
     - Save `currentFieldText = msg.text_field_status.value`
     - Save `currentAppPackage = msg.app_info.app_package`
   - Whenever the TV sends `RemoteImeShowRequest`:
     - Update `currentFieldCounter` and `currentFieldText` from `msg.remote_text_field_status`.
     - Optionally show a subtle "Keyboard ready" indicator or auto-open the phone's keyboard sheet if enabled.
2. **Sending Text via `RemoteImeBatchEdit`:**
   ```protobuf
   remote_ime_batch_edit {
     ime_counter: <currentImeCounter>
     field_counter: <currentFieldCounter>
     edit_info {
       insert: 0
       text_field_status {
         start: 0
         end: <previousText.length> // replace range, or cursor position for append
         value: "<newText>"
       }
     }
   }
   ```
   - For simple "Type & Send" input (most reliable across YouTube / Netflix / Dijitsu Google TV):
     - Send `RemoteImeBatchEdit` with `insert = 0`, `start = 0`, `end = currentTextLength` (or `0` to insert at cursor), `value = text`.
     - Provide explicit **Backspace** (`KEYCODE_DEL = 67`), **Clear**, and **Enter / Search** (`KEYCODE_ENTER = 66` / `KEYCODE_SEARCH = 84`) buttons in the keyboard sheet.
   - **Fallback:** Some apps (like Netflix's custom on-screen keyboard) ignore IME batch edits. Always show a hint or offer quick D-pad access alongside the keyboard sheet.

---

### 1.9 App Launching (`RemoteAppLinkLaunchRequest`)

Send `RemoteMessage(remote_app_link_launch_request = RemoteAppLinkLaunchRequest(app_link = uri))`.

- **How it works:** Android TV resolves `app_link` as an `ACTION_VIEW` intent.
  - Standard HTTPS App Links (e.g., `https://www.youtube.com`) open the registered app directly.
  - **Universal Package-Name Fallback:** For apps without registered HTTPS app links (especially regional Turkish streaming apps), use Google Play's launch URI:
    ```
    market://launch?id=<package_name>
    ```
    If installed, Android TV launches the app directly; if not installed, it opens the app's Play Store page!

---

## 2. Exact Protobuf Definitions

Both files use `syntax = "proto3";` and match `tronikos/androidtvremote2` (verified against Google TV / Android TV Remote Service v2).

### 2.1 `pairingmessage.proto`

```protobuf
syntax = "proto3";

package pairing;

option java_package = "com.serhan.googletvremote.proto.pairing";
option java_multiple_files = true;

message PairingRequest {
  string service_name = 1;
  string client_name = 2;
}

message PairingRequestAck {
  string server_name = 1;
}

message PairingEncoding {
  enum EncodingType {
    ENCODING_TYPE_UNKNOWN = 0;
    ENCODING_TYPE_ALPHANUMERIC = 1;
    ENCODING_TYPE_NUMERIC = 2;
    ENCODING_TYPE_HEXADECIMAL = 3;
    ENCODING_TYPE_QRCODE = 4;
  }

  EncodingType type = 1;
  uint32 symbol_length = 2;
}

enum RoleType {
  ROLE_TYPE_UNKNOWN = 0;
  ROLE_TYPE_INPUT = 1;
  ROLE_TYPE_OUTPUT = 2;
}

message PairingOption {
  repeated PairingEncoding input_encodings = 1;
  repeated PairingEncoding output_encodings = 2;
  RoleType preferred_role = 3;
}

message PairingConfiguration {
  PairingEncoding encoding = 1;
  RoleType client_role = 2;
}

message PairingConfigurationAck {
}

message PairingSecret {
  bytes secret = 1;
}

message PairingSecretAck {
  bytes secret = 1;
}

message PairingMessage {
  enum Status {
    UNKNOWN = 0;
    STATUS_OK = 200;
    STATUS_ERROR = 400;
    STATUS_BAD_CONFIGURATION = 401;
    STATUS_BAD_SECRET = 402;
  }

  int32 protocol_version = 1;
  Status status = 2;
  int32 request_case = 3;

  PairingRequest pairing_request = 10;
  PairingRequestAck pairing_request_ack = 11;
  PairingOption pairing_option = 20;
  PairingConfiguration pairing_configuration = 30;
  PairingConfigurationAck pairing_configuration_ack = 31;
  PairingSecret pairing_secret = 40;
  PairingSecretAck pairing_secret_ack = 41;
}
```

---

### 2.2 `remotemessage.proto`

```protobuf
syntax = "proto3";

package remote;

option java_package = "com.serhan.googletvremote.proto.remote";
option java_multiple_files = true;

message RemoteAppLinkLaunchRequest {
  string app_link = 1;
}

message RemoteResetPreferredAudioDevice {
}

message RemoteSetPreferredAudioDevice {
}

message RemoteAdjustVolumeLevel {
}

message RemoteSetVolumeLevel {
  uint32 unknown1 = 1;
  uint32 unknown2 = 2;
  string player_model = 3;
  uint32 unknown4 = 4;
  uint32 unknown5 = 5;
  uint32 volume_max = 6;
  uint32 volume_level = 7;
  bool volume_muted = 8;
}

message RemoteStart {
  bool started = 1;
}

message RemoteVoiceEnd {
  int32 session_id = 1;
}

message RemoteVoicePayload {
  int32 session_id = 1;
  bytes samples = 2;
}

message RemoteVoiceBegin {
  int32 session_id = 1;
  string package_name = 2;
}

message RemoteTextFieldStatus {
  int32 counter_field = 1;
  string value = 2;
  int32 start = 3;
  int32 end = 4;
  int32 int5 = 5;
  string label = 6;
}

message RemoteImeShowRequest {
  RemoteTextFieldStatus remote_text_field_status = 2;
}

message RemoteImeObject {
  int32 start = 1;
  int32 end = 2;
  string value = 3;
}

message RemoteEditInfo {
  int32 insert = 1;
  RemoteImeObject text_field_status = 2;
}

message RemoteImeBatchEdit {
  int32 ime_counter = 1;
  int32 field_counter = 2;
  repeated RemoteEditInfo edit_info = 3;
}

message RemoteAppInfo {
  int32 counter = 1;
  int32 int2 = 2;
  int32 int3 = 3;
  string int4 = 4;
  int32 int7 = 7;
  int32 int8 = 8;
  string label = 10;
  string app_package = 12;
  int32 int13 = 13;
}

message RemoteImeKeyInject {
  RemoteAppInfo app_info = 1;
  RemoteTextFieldStatus text_field_status = 2;
}

enum RemoteDirection {
  UNKNOWN_DIRECTION = 0;
  START_LONG = 1;
  END_LONG = 2;
  SHORT = 3;
}

message RemoteKeyInject {
  RemoteKeyCode key_code = 1;
  RemoteDirection direction = 2;
}

message RemotePingResponse {
  int32 val1 = 1;
}

message RemotePingRequest {
  int32 val1 = 1;
  int32 val2 = 2;
}

message RemoteSetActive {
  int32 active = 1;
}

message RemoteDeviceInfo {
  string model = 1;
  string vendor = 2;
  int32 unknown1 = 3;
  string unknown2 = 4;
  string package_name = 5;
  string app_version = 6;
}

message RemoteConfigure {
  int32 code1 = 1;
  RemoteDeviceInfo device_info = 2;
}

message RemoteError {
  bool value = 1;
  RemoteMessage message = 2;
}

message RemoteMessage {
  RemoteConfigure remote_configure = 1;
  RemoteSetActive remote_set_active = 2;
  RemoteError remote_error = 3;
  RemotePingRequest remote_ping_request = 8;
  RemotePingResponse remote_ping_response = 9;
  RemoteKeyInject remote_key_inject = 10;
  RemoteImeKeyInject remote_ime_key_inject = 20;
  RemoteImeBatchEdit remote_ime_batch_edit = 21;
  RemoteImeShowRequest remote_ime_show_request = 22;
  RemoteVoiceBegin remote_voice_begin = 30;
  RemoteVoicePayload remote_voice_payload = 31;
  RemoteVoiceEnd remote_voice_end = 32;
  RemoteStart remote_start = 40;
  RemoteSetVolumeLevel remote_set_volume_level = 50;
  RemoteAdjustVolumeLevel remote_adjust_volume_level = 51;
  RemoteSetPreferredAudioDevice remote_set_preferred_audio_device = 60;
  RemoteResetPreferredAudioDevice remote_reset_preferred_audio_device = 61;
  RemoteAppLinkLaunchRequest remote_app_link_launch_request = 90;
}
```

---

### 2.3 Essential `RemoteKeyCode` Reference Table

`RemoteKeyCode` mirrors standard Android `KeyEvent.KEYCODE_*` integers:

| Category | Enum Name | Value | Action |
|----------|-----------|-------|--------|
| **Navigation** | `KEYCODE_DPAD_UP` | `19` | Up |
| | `KEYCODE_DPAD_DOWN` | `20` | Down |
| | `KEYCODE_DPAD_LEFT` | `21` | Left |
| | `KEYCODE_DPAD_RIGHT` | `22` | Right |
| | `KEYCODE_DPAD_CENTER` | `23` | OK / Select |
| | `KEYCODE_HOME` | `3` | Home (long-press = Recents) |
| | `KEYCODE_BACK` | `4` | Back |
| | `KEYCODE_MENU` | `82` | Menu / Options |
| **Power & System** | `KEYCODE_POWER` | `26` | Power toggle (long-press = Power menu) |
| | `KEYCODE_SLEEP` | `223` | Sleep |
| | `KEYCODE_WAKEUP` | `224` | Wake |
| | `KEYCODE_SETTINGS` | `176` | TV Settings |
| | `KEYCODE_TV_INPUT` | `178` | Input / Source (HDMI 1/2/3, TV) |
| | `KEYCODE_SEARCH` | `84` | Search / Assistant |
| | `KEYCODE_ASSIST` | `219` | Google Assistant |
| **Volume** | `KEYCODE_VOLUME_UP` | `24` | Volume Up |
| | `KEYCODE_VOLUME_DOWN` | `25` | Volume Down |
| | `KEYCODE_VOLUME_MUTE` | `164` | Mute / Unmute |
| **Media** | `KEYCODE_MEDIA_PLAY_PAUSE` | `85` | Play / Pause |
| | `KEYCODE_MEDIA_STOP` | `86` | Stop |
| | `KEYCODE_MEDIA_NEXT` | `87` | Next Track |
| | `KEYCODE_MEDIA_PREVIOUS` | `88` | Previous Track |
| | `KEYCODE_MEDIA_REWIND` | `89` | Rewind |
| | `KEYCODE_MEDIA_FAST_FORWARD` | `90` | Fast Forward |
| **TV / Channels** | `KEYCODE_CHANNEL_UP` | `166` | Channel Up |
| | `KEYCODE_CHANNEL_DOWN` | `167` | Channel Down |
| | `KEYCODE_GUIDE` | `172` | EPG / TV Guide |
| | `KEYCODE_INFO` | `165` | Info |
| | `KEYCODE_CAPTIONS` | `175` | Subtitles / CC |
| **Text / Editing** | `KEYCODE_ENTER` | `66` | Enter / Confirm |
| | `KEYCODE_DEL` | `67` | Backspace |
| | `KEYCODE_SPACE` | `62` | Space |
| **Numbers** | `KEYCODE_0` .. `KEYCODE_9` | `7` .. `16` | Digits 0–9 |
| **Color Keys** | `KEYCODE_PROG_RED` | `183` | Red |
| | `KEYCODE_PROG_GREEN` | `184` | Green |
| | `KEYCODE_PROG_YELLOW` | `185` | Yellow |
| | `KEYCODE_PROG_BLUE` | `186` | Blue |

*(Define `KEYCODE_UNKNOWN = 0` as the proto3 default enum value.)*

---

## 3. Product & UX Specification

### 3.1 Competitor Landscape & Design Principles

Analyzing the official **Google TV Remote**, **Remote ATV**, **aTV+**, and **Zank Remote**:

| What Users Love | Common Pain Points to Avoid |
|-----------------|-----------------------------|
| Instant auto-reconnect to last paired TV on app launch | Aggressive ads, paywalls, or bloated "universal remote" setup wizards |
| One-handed thumb reach for D-Pad, Back, Home, Volume | Requiring two hands or scrolling to reach Volume / Mute / Back |
| Touchpad swipe mode for fast scrolling through Netflix/YouTube | Laggy or oversensitive trackpad with no haptic ticks |
| True dark OLED UI for dark living rooms | Bright grey/white backgrounds that glare in the dark |
| Direct app-launch buttons | Missing local streaming apps (Turkish platforms like tabii, Exxen, BluTV, TOD) |
| Phone hardware volume buttons controlling TV | Having to look at the phone screen just to adjust TV volume |

**Core Design Goal:** Open the app (or tap the Quick Settings tile) -> connected in **< 1 second** -> control everything with one thumb in a dark room, with crisp haptics and zero clutter.

---

### 3.2 Core Features

1. **Device Discovery & Saved TVs:**
   - Auto-discover TVs on LAN via mDNS (`_androidtvremote2._tcp.`).
   - Manual IP entry (`IP` + optional port, defaults `6466`/`6467`).
   - Persist paired TVs (name, IP, port, last-connected timestamp) in DataStore / Room.
   - Auto-connect to the most recently used TV immediately on app launch.
2. **Seamless 6-Char Hex PIN Pairing:**
   - Dedicated pairing sheet with large monospace 6-character hex input (`0-9`, `A-F`, auto-uppercase).
   - Instant client-side SHA-256 first-byte checksum validation to catch typos before sending.
   - Clear error states (timeout, wrong PIN, TV unreachable) with 1-tap retry.
3. **Dual Navigation Mode (D-Pad + Touchpad Toggle):**
   - **D-Pad Mode:** Large circular ergonomic directional pad with center `OK` button. Supports both short taps and press-and-hold (`START_LONG` / `END_LONG`).
   - **Touchpad Mode:** Full gesture pad supporting:
     - Directional swipes -> `DPAD_UP/DOWN/LEFT/RIGHT` (with configurable sensitivity and continuous drag repeat).
     - Single tap -> `DPAD_CENTER` (OK).
     - Long-press -> `DPAD_CENTER` (`START_LONG`/`END_LONG`).
     - Two-finger tap -> `BACK`.
4. **Essential Control Clusters:**
   - Top bar: Connection status pill (TV name + live dot), Power, TV Input/Source, Settings.
   - Core row: Back, Home, Keyboard (IME), Search/Assistant.
   - Volume & Channel: Vertical Volume Up/Down pill + Mute (with live volume bar from `RemoteSetVolumeLevel`), Channel Up/Down pill.
   - Media bar: Rewind, Play/Pause, Fast Forward (plus expandable/secondary drawer for Numbers 0–9, Guide, Info, Captions, Color keys if needed).
5. **Keyboard / IME Input Sheet:**
   - Modal bottom sheet with native Android keyboard auto-focused.
   - Live text sync with TV's `RemoteTextFieldStatus` when available.
   - Send / Enter / Backspace / Clear actions.
6. **Quick-Launch App Grid:**
   - 1-tap launch for global & Turkish streaming apps (see [Section 3.4](#34-quick-launch-app-grid-global--turkish-streaming)).

---

### 3.3 Smart Extras for Poco X6 Pro + Dijitsu Google TV

1. **Hardware Volume Keys -> TV Volume:**
   - Override `Activity.dispatchKeyEvent` when the app is in the foreground (and feature toggle is enabled):
     - `KeyEvent.KEYCODE_VOLUME_UP` -> `ACTION_DOWN` sends `RemoteKeyInject(KEYCODE_VOLUME_UP, START_LONG)` or `SHORT`; `ACTION_UP` sends `END_LONG`.
     - `KeyEvent.KEYCODE_VOLUME_DOWN` -> same for `KEYCODE_VOLUME_DOWN`.
     - Return `true` to prevent changing the phone's own media/ringtone volume while controlling the TV.
2. **Crisp X-Axis Haptic Feedback:**
   - Use `View.performHapticFeedback`:
     - Standard buttons / D-Pad taps: `HapticFeedbackConstants.KEYBOARD_TAP` (or `CLOCK_TICK` for touchpad swipes).
     - Power / OK / Long-press trigger: `HapticFeedbackConstants.LONG_PRESS` or `CONFIRM`.
   - Toggleable in Settings.
3. **True OLED Dark Theme:**
   - Pure `#000000` canvas background, `#141418` elevated surfaces, `#1F1F26` tactile button fills, subtle `#2C2C35` borders, `#4F8CFF` / Material You accent for active state & OK ring, `#34D399` connected indicator, `#F87171` power/error accent.
4. **Optional IR Blaster Power Button (`ConsumerIrManager`):**
   - **Why it matters for Dijitsu Google TV:** Some Dijitsu / budget Google TVs enter deep standby after extended idle time and disconnect Wi-Fi, making network `KEYCODE_POWER` unable to wake them.
   - The **Poco X6 Pro has a built-in hardware IR blaster** exposed via standard Android `ConsumerIrManager`.
   - Check `irManager.hasIrEmitter()` at runtime (declare `<uses-feature android:name="android.hardware.consumerir" android:required="false" />` so the app still installs on non-IR phones).
   - Provide an optional **"IR Power"** action (e.g., long-press Power or dedicated IR toggle in Settings) supporting common 38 kHz NEC TV power codes used by Vestel/Dijitsu/TCL/Generic Android TV OEM boards, plus a custom Pronto/raw microsecond pattern input in Settings so the user can paste their exact Dijitsu remote IR code if needed.
   - **Wake-on-LAN (WoL) Note:** If the Dijitsu TV is connected via Ethernet (or supports Wake-on-Wi-Fi), optionally allow storing the TV's MAC address and sending a UDP broadcast Magic Packet (`6x 0xFF` + `16x MAC` on port `9`) when tapping Power while disconnected.
5. **Quick Settings Tile (`TileService`):**
   - Register a `GoogleTvRemoteTileService` in `AndroidManifest.xml`.
   - Tapping the tile in the Poco X6 Pro Control Center immediately launches `MainActivity` (using `startActivityAndCollapse(PendingIntent)` on API 34+) straight into the remote.
6. **Live Connection Status & Auto-Reconnect:**
   - Show live foreground app name/package (from `RemoteImeKeyInject.app_info.app_package`) subtly under the TV name when connected.

---

### 3.4 Quick-Launch App Grid (Global + Turkish Streaming)

Use `RemoteAppLinkLaunchRequest(app_link)` with the primary URI below. For apps using `market://launch?id=...`, Google Play on Android TV launches the app directly if installed.

| # | App Name | Primary Launch URI (`app_link`) | Package Name (Reference / Fallback) |
|---|----------|---------------------------------|-------------------------------------|
| 1 | **YouTube** | `https://www.youtube.com` | `com.google.android.youtube.tv` |
| 2 | **Netflix** | `https://www.netflix.com/title` | `com.netflix.ninja` |
| 3 | **Prime Video** | `https://app.primevideo.com` | `com.amazon.amazonvideo.livingroom` |
| 4 | **Disney+** | `https://www.disneyplus.com` | `com.disney.disneyplus` |
| 5 | **TRT Tabii** | `market://launch?id=com.trt.tabii.android` | `com.trt.tabii.android` |
| 6 | **Exxen** | `market://launch?id=com.exxen.android` | `com.exxen.android` |
| 7 | **BluTV** | `market://launch?id=com.dsmart.blu.android` | `com.dsmart.blu.android` |
| 8 | **TOD** | `market://launch?id=com.beonetv.tod` | `com.beonetv.tod` *(mobile: `com.todtv.tod`)* |
| 9 | **Spotify** | `spotify://` | `com.spotify.tv.android` |
| 10 | **Google Play** | `market://home` | `com.android.vending` |
| 11 | **Settings** | *(Send `KEYCODE_SETTINGS = 176` via `RemoteKeyInject`)* | `com.android.tv.settings` |

> **Tip:** Allow the user in Settings to edit or add a custom app shortcut (name + URI or package name -> `market://launch?id=<pkg>`) in case a regional app updates its Android TV package ID.

---

### 3.5 Screen Architecture & Layout

1. **Main Remote Screen (Single-Screen, Zero-Scroll Core):**
   - **Top Bar (56dp):**
     - Left: Power button (red accent; tap = `KEYCODE_POWER`, optional IR fallback when disconnected).
     - Center: TV Selector pill (`[●] Dijitsu Google TV ▾` + optional subtle subtitle showing current TV app or volume `Vol 24`).
     - Right: Input/Source (`KEYCODE_TV_INPUT`) + Settings gear.
   - **Navigation Zone (Flexible center area, ~42% height):**
     - Compact segmented toggle at top-right or above: `D-Pad | Touchpad`.
     - **D-Pad:** Circular matte-dark ring (Up/Down/Left/Right) + elevated center `OK` button.
     - **Touchpad:** Rounded-rectangle dark glass surface with subtle grid dots & gesture hints.
   - **Primary Action Row:** `Back` | `Home` | `Keyboard` | `Search`
   - **Volume / Media / Channel Cluster:**
     - Left: Vertical Volume pill (`+` / `Vol` / `-`) + `Mute` button.
     - Center: Media controls (`Rewind`, `Play/Pause`, `Fast Forward`) + `More` button (opens Numpad / Guide / Info / Subtitles / Color keys sheet).
     - Right: Vertical Channel pill (`CH+` / `CH-`).
   - **Bottom Quick-Launch Bar / Expandable Apps Sheet:**
     - Horizontal scrollable quick-launch row (or 2-row compact grid / bottom sheet) with branded dark-themed tiles for the 11 apps.
2. **Device Picker & Pairing Bottom Sheet:**
   - Section 1: **Saved TVs** (tap to connect, swipe/menu to rename or forget).
   - Section 2: **Discovered TVs** (live mDNS list with spinner).
   - Section 3: **Connect by IP** (IP input + Connect button).
   - **PIN Entry Dialog:** Triggered automatically when pairing starts; 6-box hex code display + validation feedback.
3. **Keyboard (IME) Bottom Sheet:**
   - Auto-focused `OutlinedTextField` with `ImeAction.Send`.
   - Quick buttons: `Backspace`, `Clear`, `Enter`, `Search`.
4. **Settings Screen:**
   - Hardware Volume Keys control TV (`Boolean`, default `true`).
   - Haptic Feedback (`Boolean`, default `true`).
   - Touchpad Sensitivity (`Slider`, Low / Medium / High).
   - IR Blaster Power Fallback (shown only if `ConsumerIrManager.hasIrEmitter() == true`): preset selector + custom Pronto/raw pattern.
   - Saved TVs & Custom App Shortcuts management.

---

### 3.6 Connection Lifecycle & Auto-Reconnect

- **State Machine:** `Disconnected` -> `Discovering` -> `Pairing(WaitingForPin | Verifying)` -> `Connecting` -> `Connected(tvInfo, isPoweredOn, volumeState, currentApp)` -> `Reconnecting(attempt)`.
- **Foreground/Background Handling:**
  - Use `ProcessLifecycleOwner` / `LifecycleEventObserver`:
    - On `ON_RESUME` / `ON_START`: If a last-used TV exists and socket is not connected, immediately reconnect.
    - On `ON_STOP` (after a short grace period, e.g., 15 seconds): Disconnect cleanly to avoid draining phone battery in the background.
- **Auto-Reconnect Backoff:**
  - If the socket drops unexpectedly while in the foreground (Wi-Fi blip, ping timeout, TV wake), reconnect with exponential backoff: `1s -> 2s -> 4s -> 8s` (capped at `10s`), with a manual "Reconnect Now" tap on the status pill.
- **Auth Failure Detection:**
  - If port `6466` fails during TLS handshake with `SSLHandshakeException` / `certificate_unknown` / immediate EOF right after handshake, the TV has forgotten the client cert (e.g., after a TV factory reset). Prompt the user to re-pair on port `6467`.

---

### 3.7 Required Android Permissions & Manifest Entries

```xml
<!-- Network & mDNS discovery -->
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_MULTICAST_STATE" />

<!-- Haptics -->
<uses-permission android:name="android.permission.VIBRATE" />

<!-- Optional IR Blaster (Poco X6 Pro has hardware IR) -->
<uses-permission android:name="android.permission.TRANSMIT_IR" />
<uses-feature android:name="android.hardware.consumerir" android:required="false" />
```

*(Note: `NsdManager` does NOT require `ACCESS_FINE_LOCATION` or `NEARBY_WIFI_DEVICES` on Android 13/14 for standard LAN mDNS discovery.)*
