# Canon USB Direct Print – MG2570S

Offline Android USB OTG printing application targeting the **Canon PIXMA MG2570S** (VID `0x04A9`, PID `0x176D`).

## Key Features
- **100% Offline Operation**: No Wi-Fi, cloud services, login, or internet permissions required.
- **Dedicated Canon USB Module (`com.example.usb`)**:
  - Android USB Host API (`UsbManager`) with automatic OTG detection and runtime USB permission requests.
  - USB Printer Class (`Class 7`, `Subclass 1`) control transfers: `GET_DEVICE_ID` (IEEE-1284), `GET_PORT_STATUS` (Paper Empty / Selected / Fault), and `SOFT_RESET`.
  - Canon **BJL + IVEC XML + Canon BJ Raster (`ESC [K`, `ESC (`, PackBits `ESC ( F`)** raster encoder with 4×4 Bayer halftoning for `CMYK` color and `K` grayscale planes.
  - Does **not** send generic ESC/POS, PCL, or raw PDF bytes.
- **Supported Inputs**:
  - **PDF**: Built-in `PdfRenderer` viewer, page-by-page navigation, zoom controls, page range selection (`1-3, 5`), A4 auto scaling.
  - **Photos (JPG/JPEG/PNG)**: Zero-permission Android Photo Picker, EXIF correction, `4×6` and `A4` presets, live X/Y offset & scale adjustment, Color / Grayscale output.
  - **Documents (TXT, CSV, DOCX, XLSX, legacy DOC/XLS)**: Offline conversion to paginated PDF via Android `PdfDocument` + OOXML ZIP/XML parsing.
- **Local Queue & History**: Room database for active print queue (Cancel & Retry) and print history (Reprint & Delete), plus DataStore Preferences for offline print defaults.

---

## APK Build & Installation Instructions

### 1. Build Debug & Release APKs
From the project root:
```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```
Outputs are generated at:
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release.apk` (configure signing credentials via environment variables `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` for release builds).

### 2. Install on Android Phone
1. Transfer `app-debug.apk` (or signed `app-release.apk`) to your Android phone (Android 7.0 / API 24 or higher with USB OTG support).
2. Enable **Install unknown apps** for your file manager when prompted, and tap **Install**.
3. Alternatively via ADB from a computer:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

## Real Canon MG2570S Printer Testing Instructions

> **Honest Protocol Disclosure**: Canon PIXMA MG2570S uses a host-based proprietary BJ raster protocol. Canon does not publish official Android SDK drivers for the MG2570S. This app implements the open-source documented Canon BJL + IVEC + BJ Raster PackBits pipeline over USB Host bulk endpoints, and physical printer output must be verified on real hardware.

1. **Hardware Setup**:
   - Ensure your phone supports USB Host / USB OTG.
   - Connect the Canon MG2570S standard USB-B cable to a **USB-A to USB-C (or Micro-USB) OTG adapter** plugged into your Android phone.
   - Power on the Canon MG2570S and load A4 plain paper or 4×6 photo paper into the rear tray.
2. **USB Permission & Handshake**:
   - Open **Canon USB Print** (or accept the automatic launch prompt when attaching the printer).
   - Tap **Connect USB** and approve Android's **"Allow Canon USB Print to access Canon MG2500 series?"** dialog.
   - Open **USB Info** on the Home screen and verify:
     - `VID 0x04A9 / PID 0x176D`
     - `IEEE-1284` string showing `MFG:Canon;CMD:BJL,BJRaster3,...;MDL:MG2500 series`
     - `Port Status` showing `Paper Ready / OK` and `No Fault`.
3. **Test Print Verification**:
   - Start with **Print PDF** on a simple 1-page black-and-white or color PDF using **A4**, **Standard (600 DPI)**, **1 copy**.
   - Tap **Print Now** and observe the **USB & Protocol Log** in **USB Info** to confirm `BJL/IVEC/BJ-Raster` chunks complete without USB Bulk-OUT errors.
   - Visually inspect the physical paper feed, ink alignment, and margins on the printed page.
4. **Error & Sensor Testing**:
   - Test **Paper Empty** warning by removing paper and tapping **Poll Status** on the USB Info screen.
   - Test **Disconnect / Reconnect** and **Cancel / Retry** from the **Queue & History** screen.
