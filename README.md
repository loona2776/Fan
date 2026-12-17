<div align="center">

# DeskFan: code

**Android app and ESP32 firmware for a Bluetooth-controlled desk fan in a windmill-shaped housing.**

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![MCU](https://img.shields.io/badge/MCU-ESP32-E7352C?logo=espressif&logoColor=white)
![Arduino](https://img.shields.io/badge/Arduino-IDE-00979D?logo=arduino&logoColor=white)
![BLE](https://img.shields.io/badge/Bluetooth-LE-0082FC?logo=bluetooth&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-green)

<img src="docs/app-day.png" width="240" alt="Day theme">&nbsp;&nbsp;&nbsp;&nbsp;
<img src="docs/app-night.png" width="240" alt="Night theme">&nbsp;&nbsp;&nbsp;&nbsp;
<img src="docs/app-light.png" width="240" alt="Backlight color picker">

[Download](#download) · [Features](#features) · [How it works](#how-it-works) · [Quick start](#quick-start) · [BLE protocol](#ble-protocol) · [Structure](#project-structure)

</div>

---

> This branch contains only the software part of the project.
> The guide to the other parts (schematic, housing, control math) is in [`main`](../../tree/main).

## Download

Latest Android build: [**Releases**](../../releases/latest)

To install the APK, allow installation from unknown sources on your phone.
The firmware has to be flashed to the ESP32 separately, see [Quick start](#quick-start).

## Features

- **Circular speed slider.** Turn the ring and the fan speed changes, 0–100 % with light snapping to tens.
- **Closed-loop speed control.** The firmware measures RPM with a Hall sensor and corrects the PWM.
- **Stall protection.** If the Hall sensor gives no pulses for 1.5 seconds, the motor is stopped and the app gets speed `0`.
- **Backlight.** Tap to switch on or off, long press to open the color picker.
- **Smart device list.** BLE scan with RSSI smoothing, so the list does not jump around.
- **Day and night themes** with a windmill-style interface.
- **No cloud, no accounts.** The phone talks directly to the fan over BLE.

## How it works

```text
┌──────────────┐    BLE (GATT)     ┌────────────────────────────┐
│ Android app  │ ───────────────▶  │ ESP32 (NimBLE server)      │
│ Kotlin +     │ SPEED/LIGHT/COLOR │                            │
│ Compose      │ ◀───────────────  │  PWM  ──▶ D23 ──▶ MOSFET   │
└──────────────┘   notify: speed   │  Hall ◀── D14   (2 pulses) │
                                   │  RGB  ──▶ D19 / D18 / D21  │
                                   └────────────────────────────┘
```

The app writes the target speed and the backlight color to GATT characteristics.
The ESP32 drives the motor through PWM, counts Hall pulses (2 magnets, so 2 pulses per revolution)
and reports the real speed back with notifications.

## Quick start

### Requirements

| Part     | What you need                                                        |
|----------|----------------------------------------------------------------------|
| Firmware | Arduino IDE, ESP32 board package, NimBLE-Arduino 2.x library         |
| App      | Android Studio, Android phone with BLE (Android 8.0 or higher)       |
| Hardware | ESP32-DEVKIT-V1 wired as in the schematic (see `main`)               |

### 1. Flash the firmware

1. Open `firmware/deskfan` in Arduino IDE.
2. Select the board **ESP32 Dev Module** and the right port.
3. Upload.

### 2. Run the app

Either install the APK from [Releases](../../releases/latest), or build it yourself:

1. Open `app/DeskFan` in Android Studio and wait for the Gradle sync.
2. Connect the phone and run the `app` configuration.
3. Allow Bluetooth permissions, pick the fan in the list and use the ring.

<details>
<summary><b>Pinout</b></summary>

| Function          | Pin |
|-------------------|-----|
| Motor PWM         | D23 |
| Hall sensor input | D14 |
| Backlight, red    | D19 |
| Backlight, green  | D18 |
| Backlight, blue   | D21 |

</details>

## BLE protocol

The device advertises as `DeskFan-XXXX` (last two bytes of the chip MAC address).

Service UUID: `7a1f0001-3c2e-4b6a-9d1e-5f0a8c4d2e10`

| Characteristic | UUID                                   | Access                    | Format                 | Description                                           |
|----------------|----------------------------------------|---------------------------|------------------------|-------------------------------------------------------|
| `SPEED`        | `7a1f0002-3c2e-4b6a-9d1e-5f0a8c4d2e10` | read, write, notify       | `uint8`, 0–100         | Target speed, `0` is off. Real state comes by notify  |
| `LIGHT`        | `7a1f0003-3c2e-4b6a-9d1e-5f0a8c4d2e10` | read, write               | `uint8`, `0` or `1`    | Backlight off or on                                   |
| `COLOR`        | `7a1f0004-3c2e-4b6a-9d1e-5f0a8c4d2e10` | read, write               | 3 bytes: R, G, B       | Backlight color, applied immediately if the light is on |

## Project structure

```text
.
├── app/DeskFan/
├── firmware/deskfan/
├── docs/ 
├── .gitignore
└── README.md
```

## License

MIT, see the license in [`main`](../../tree/main).
