<div align="center">

<img src="docs/brand/hero-en.svg" alt="UPR Proxy — Campus WiFi internet" width="100%">

<br>

[![Latest release](https://img.shields.io/github/v/release/storm2801/upr-proxy?style=flat-square&color=107530&label=version)](https://github.com/storm2801/upr-proxy/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/storm2801/upr-proxy/build.yml?style=flat-square&color=16843A&label=build)](https://github.com/storm2801/upr-proxy/actions/workflows/build.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B-107530?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![License](https://img.shields.io/github/license/storm2801/upr-proxy?style=flat-square&color=16843A)](LICENSE)

[Español](README.md) · [English](README_EN.md) · [Download APK](https://github.com/storm2801/upr-proxy/releases/latest) · [Documentation](docs/)

</div>

## What is it?

**UPR Proxy** connects your Android phone to the University of Pinar del Río WiFi and gives you internet without configuring proxies by hand. The app creates a **local VPN**: all phone traffic goes through the UPR proxy using your campus account.

| | |
|---|---|
| **One button** | Enter your username and password once. Then just tap **Connect**. |
| **Automatic login** | If the captive portal is still pending, the app signs in to the intranet for you. |
| **No manual proxy** | Leave the phone's WiFi settings alone. The VPN handles everything. |
| **Signed updates** | The app verifies the APK signature before installing a new version. |
| **Light and dark theme** | Switch between dark and light modes from the moon/sun button in the header, just like the desktop app. |

## Screenshot

<div align="center">
<img src="docs/screenshots/main-disconnected.png" alt="UPR Proxy main screen in dark mode" width="300">
<img src="docs/screenshots/main-light.png" alt="UPR Proxy main screen in light mode" width="300">
</div>

<p align="center"><sub>Connection state, traffic metrics and a direct link to the intranet on one screen.</sub></p>

## How it works

<img src="docs/brand/flow-en.svg" alt="Flow: apps, local VPN, SOCKS5 bridge, UPR proxy and internet" width="100%">

The app captures traffic through a TUN interface, forwards it to a SOCKS5 bridge on `127.0.0.1:1080`, and sends it to the UPR proxy with Basic authentication. Credentials are stored on the phone with **AES-256-GCM**.

<details>
<summary><b>See the connection flow</b></summary>

<br>

```mermaid
%%{init: {'theme':'base','themeVariables':{'primaryColor':'#EAF4EE','primaryTextColor':'#17251B','primaryBorderColor':'#107530','lineColor':'#4F8D64','secondaryColor':'#D9E5DE','tertiaryColor':'#F7FCF9','fontFamily':'Segoe UI, Roboto, Helvetica, Arial, sans-serif','actorBkg':'#EAF4EE','actorBorder':'#107530','actorTextColor':'#17251B','signalColor':'#107530','signalTextColor':'#315A40','noteBkgColor':'#D9E5DE','noteBorderColor':'#CFE3D6'}}}%%
sequenceDiagram
    autonumber
    actor U as User
    participant A as App
    participant P as UPR portal
    participant V as Local VPN
    participant X as UPR proxy

    U->>A: Tap Connect
    A->>X: Connection test
    alt Captive portal pending
        A->>P: Automatic login
        P-->>A: Session started
        A->>X: Retry the test
    end
    A->>V: Create TUN tunnel
    V->>X: Phone traffic
    X-->>V: Internet
```

</details>

## Install

1. Download the APK from **[Releases](https://github.com/storm2801/upr-proxy/releases/latest)**.
2. Open the file from your phone's downloads.
3. If Play Protect shows a warning, choose **Install anyway**. This is normal for apps distributed outside the Play Store.
4. Open the app, enter your UPR username and password, and tap **Connect**. Accept the VPN permission the first time.

> **Which APK should I download?** `UPRProxy-<version>.apk` is the normal install. `UPRProxy-key8e637c7c.apk` is only for devices running the old variant with that signature. The built-in updater picks the right file automatically.

**Requirements:** Android 8.0 or later · ARMv7/ARM64 · UPR WiFi · UPR account.

## Daily use

1. Connect to the UPR WiFi.
2. Open UPR Proxy. Your credentials are already saved.
3. Tap **Connect**. The app signs in to the intranet when needed and starts the VPN.
4. Once the status shows **Connected**, browse as usual.

If automatic login fails, use **Open UPR intranet**, sign in on the portal, and return to the app. You can also choose **Connect anyway**.

## Troubleshooting

| Problem | Fix |
|---|---|
| "Could not verify the proxy" | Check your username and password, and make sure you are on the UPR WiFi. |
| Error `407` | Wrong credentials. Enter them again. |
| Shows "Connected" but nothing loads | Set the WiFi proxy to **None** and reconnect. |
| Play Protect blocks the install | Choose **Install anyway**. |
| Connection drops in the background | Disable battery optimization for UPR Proxy. |

More details in [Troubleshooting](docs/INSTALL.md).

## Privacy

- Username and password are encrypted with **Android Keystore**.
- Credentials are only sent to the UPR proxy for authentication.
- No analytics, no trackers, no third-party servers.

## Build

Requirements: **JDK 17** and **Android SDK 34**.

```bash
git clone https://github.com/storm2801/upr-proxy.git
cd upr-proxy
./gradlew assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/`.

## Documentation

| | |
|---|---|
| [Installation and troubleshooting](docs/INSTALL.md) | Full user guide |
| [Architecture](docs/ARCHITECTURE.md) | Components and internal flow |
| [Setup](docs/SETUP.md) | Development environment |
| [Branches and versions](docs/BRANCHES.md) | Repository workflow |
| [CI/CD](docs/CI-CD.md) | Automated builds and releases |

## Credits

**Creator, original idea and lead developer:** [@storm2801](https://github.com/storm2801). Conceived UPR Proxy, developed the application and made it work.

**Technology Migration, Final UI design, user experience and user guide:** [@m4rc3lex](https://github.com/m4rc3lex).

## License

[MIT](LICENSE) © 2026 UPR Proxy.
