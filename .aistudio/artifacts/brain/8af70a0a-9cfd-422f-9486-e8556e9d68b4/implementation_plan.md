# Meta Quest 3 Remote Control Panel (ADB Wireless)

A high-performance native Android application engineered in Kotlin and Jetpack Compose that acts as an all-in-one wireless control center for Meta Quest 3 devices over Wi-Fi. It integrates a custom ADB protocol engine with automated RSA handshake, batch package uninstaller, local APK sideload installer, and a VR-focused file manager.

---

### User Review & Critical Decisions

> [!IMPORTANT]
> The following technical and design decisions have been aligned based on your preferences:

- **Confirmed Decision 1 (ADB Authentication)**: Automatic in-app RSA 2048-bit keypair generation with ADB `AUTH` (RSAPUBLICKEY) protocol handshake. When connecting for the first time, the Meta Quest 3 will prompt the user inside VR: *"Allow USB debugging from this computer/device?"* Once accepted, the session securely authenticates and persists.
- **Confirmed Decision 2 (Cyberpunk VR Theme)**: Deep obsidian/carbon surfaces (`#0A0D14` / `#121722`) contrasted with neon cyan (`#00F0FF`), electric violet (`#B026FF`), and terminal emerald (`#00FFA3`), featuring glowing pill indicators, monospace log terminals, and glassmorphic elevated cards.
- **Confirmed Decision 3 (VR Storage Shortcuts)**: Quick-access navigation pins for Oculus Screenshots (`/sdcard/Oculus/Screenshots`), Video Captures (`/sdcard/Oculus/VideoShots`), Sideload APK dropzones (`/sdcard/Download`), and game data directories (`/sdcard/Android/obb`).

---

### 1. Overview & Core Concept

- **What It Does**: Connects an Android phone directly to a Meta Quest 3 on the local Wi-Fi network via port 5555 without needing a PC. Provides device telemetries (battery, model, storage), manages installed apps (batch uninstall, launch), sideloads local `.apk` files directly to the headset, and browses/transfers files and VR media.
- **Target Audience / Persona**: Quest 3 VR gamers, modders, and developers who want a portable, PC-free management tool right from their phone.
- **Key Value**: Eliminates the need to tether the Quest to a computer or run SideQuest on a laptop just to sideload a build, clean up heavy game packages, or download captured VR gameplay footage.

---

### 2. User Experience & Visual Design

#### Key User Flows
1. **Connection & Discovery**:
   - Enter Quest 3 local IP (saved in preferences for instant one-tap reconnects).
   - Press **Connect**. The app initiates the ADB socket handshake. If unauthenticated, it presents an interactive VR Prompt status indicator telling the user to put on the headset and click "Allow".
   - Upon connection, a dashboard card displays headset model (`Quest 3`), battery level, Android build, and Wi-Fi latency.
2. **Package Manager**:
   - Fetches installed packages with a toggle between *User Apps* and *System Apps*.
   - Filter search bar with live text search.
   - Multi-select checkbox mode with floating batch action bar (*X apps selected* -> *Uninstall Selected*).
   - Confirmation dialog before initiating batch uninstall commands sequentially with live progress and completion toast.
3. **APK Sideloading**:
   - Tap **Select APK file** to launch Android system document picker.
   - Displays APK metadata (file size, filename).
   - Tap **Install to Quest 3**: Streams APK via ADB command buffer, executes `pm install -r`, streams output logs in an integrated cyber terminal view, and reports success/failure.
4. **VR File Browser**:
   - Quick-access chips for `/sdcard/Oculus/Screenshots`, `/sdcard/Oculus/VideoShots`, `/sdcard/Android/obb`, and `/sdcard/Download`.
   - File listing with distinct icons for folders, APKs, images, and videos.
   - Operations: Delete file/folder, create directory, pull file to phone, and push phone files to Quest.

#### Visual Identity & Theme
- **Color Palette**:
  - Background: Deep Obsidian `#0A0D14` / `#0E121B`
  - Primary / Accent Cyan: Neon Cyan `#00F0FF`
  - Secondary / Accent Violet: Electric Violet `#B026FF`
  - Success / Terminal Green: Neon Mint `#00FFA3`
  - Error / Destructive: Neon Coral `#FF3366`
  - Surface Cards: `#141A28` with subtle 1dp cyber borders (`#1F2B42`)
- **Typography**: Clean, readable sans-serif paired with monospace fonts for terminal outputs, package identifiers, and IP addresses.
- **Interactive Feedback**: Spring animations on card expansions, animated connection status radar, ripple feedback on list items, and animated floating batch action bar.

---

### 3. Key Product Decisions & Trade-Offs

- **Decision 1: Pure Kotlin ADB Socket Client vs External Native Binaries**
  - *Chosen Approach*: Implement a lightweight, pure-Kotlin ADB protocol client using standard Java `Socket` and `java.security.KeyPairGenerator` (RSA 2048-bit).
  - *Why*: Avoids external native `.so` binaries or cumbersome root dependencies. Fully portable across all Android devices (API 24+), zero NDK overhead, fast compilation, and reliable Coroutine I/O.
- **Decision 2: Batch Package Processing with Sequential Cancellation Safety**
  - *Chosen Approach*: Coroutine queue that executes `pm uninstall` sequentially per selected package, updating progress `(i/N)` after each response and gracefully handling individual failures without halting the entire batch.
  - *Why*: Android package manager on Quest 3 can lock or reject concurrent `pm uninstall` commands. Sequential execution with progress updates guarantees stability.
- **Decision 3: Sideloading Architecture (Chunked Temp Transfer + Package Install)**
  - *Chosen Approach*: Read selected APK `InputStream` from ContentResolver, stream to Quest temp directory `/data/local/tmp/sideload.apk`, execute `pm install -r -d /data/local/tmp/sideload.apk`, and immediately clean up with `rm`.
  - *Why*: Works universally across Quest firmware versions without requiring raw ADB sync daemon protocol extensions which vary across Android OS revisions.

---

### 4. Technical Architecture & Data Strategy

```
┌────────────────────────────────────────────────────────┐
│                   Jetpack Compose UI                   │
│  ┌────────────────┐ ┌────────────────┐ ┌─────────────┐ │
│  │ ConnectionCard │ │  PackageManager│ │ SideloadCard│ │
│  │   & DeviceInfo │ │  & MultiSelect │ │ & Terminal  │ │
│  └───────┬────────┘ └───────┬────────┘ └──────┬──────┘ │
│          │                  │                 │        │
│  ┌───────┴──────────────────┴─────────────────┴──────┐ │
│  │             VR File Explorer & Shortcuts          │ │
│  └──────────────────────────┬────────────────────────┘ │
└─────────────────────────────┼──────────────────────────┘
                              │
                    ┌─────────▼─────────┐
                    │ QuestDashboardVM  │
                    │ (StateFlow / MVI) │
                    └─────────┬─────────┘
                              │
                    ┌─────────▼─────────┐
                    │ QuestRepository   │
                    │   (Clean Interf)  │
                    └─────────┬─────────┘
                              │
         ┌────────────────────┴────────────────────┐
         │                                         │
┌────────▼────────────────┐             ┌──────────▼───────────┐
│     AdbClientService    │             │   AdbKeyManager      │
│  - Socket (Port 5555)   │             │  - RSA 2048 KeyPair  │
│  - Packet Framing       │             │  - Base64 Public Key │
│  - CNXN / AUTH Handshake│             │  - Keystore / Prefs  │
│  - Shell Execution      │             └──────────────────────┘
└─────────────────────────┘
```

#### Key Architecture Components:
1. **`core/adb`**:
   - `AdbProtocol`: Defines packet structure (`A_CNXN`, `A_AUTH`, `A_OPEN`, `A_OKAY`, `A_CLSE`, `A_WRTE`).
   - `AdbKeyManager`: Generates and persists the device's RSA 2048-bit keypair; formats the standard Android ADB public key token for Quest authorization.
   - `AdbChannel`: Manages the TCP socket connection, stream framing, and command-response lifecycle.
2. **`domain/model`**:
   - `AdbConnectionState`: Disconnected, Connecting, AwaitingAuthInHeadset, Connected, Error.
   - `QuestDeviceInfo`: Model name, battery percentage, Android version, storage space.
   - `QuestPackage`: Package name, isSystemApp, isSelected.
   - `QuestFileItem`: Name, path, isDirectory, sizeBytes, modifiedDate.
3. **`ui/viewmodel`**:
   - `QuestDashboardViewModel`: Exposes `uiState: StateFlow<QuestDashboardUiState>` with actions for `connect(ip)`, `disconnect()`, `loadPackages()`, `togglePackageSelection()`, `uninstallSelectedPackages()`, `sideloadApk(uri)`, `navigateToFolder(path)`, and `deleteFile(path)`.
4. **`ui/screens`**:
   - Modular Compose components designed in dark cyberpunk style with tabbed / pager navigation.

---

### Step-by-Step Implementation Sequence:
1. Update `metadata.json` and `strings.xml` with "Quest Commander" title and metadata.
2. Add network permission (`android.permission.INTERNET`, `android.permission.ACCESS_NETWORK_STATE`) in `AndroidManifest.xml`.
3. Implement `core/adb` protocol, RSA authentication, and socket communication engine.
4. Implement data models, repository, and `QuestDashboardViewModel`.
5. Build the Cyberpunk M3 theme and custom UI components:
   - Navigation & Dashboard
   - ADB Connection & Telemetry Card
   - Package Manager with multi-select & batch uninstall
   - Sideload APK picker with live cyber terminal log
   - VR File Manager with shortcut pins and file ops
6. Verify compilation and test end-to-end.
