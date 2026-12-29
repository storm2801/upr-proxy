<div align="center">

<img src="docs/brand/hero-en.svg" alt="UPR Proxy — Campus WiFi internet" width="100%">

<br>

[![Latest release](https://img.shields.io/github/v/release/storm2801/upr-proxy?style=flat-square&color=1F9D55&label=version)](https://github.com/storm2801/upr-proxy/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/storm2801/upr-proxy/build.yml?style=flat-square&color=2ECC71&label=build)](https://github.com/storm2801/upr-proxy/actions/workflows/build.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B-1F9D55?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![License](https://img.shields.io/github/license/storm2801/upr-proxy?style=flat-square&color=2ECC71)](LICENSE)

[Español](README.md) · [English](README_EN.md) · [Download APK](https://github.com/storm2801/upr-proxy/releases/latest) · [Documentation](docs/)

</div>

## What is it?

**UPR Proxy** connects your Android phone to the University of Pinar del Río WiFi and gives you internet without configuring proxies by hand. The app creates a **local VPN**: all phone traffic goes through the UPR proxy using your campus account.

> Prefer a computer? There is also **[UPR Proxy Desktop](https://github.com/storm2801/upr-proxy-desktop)** for Windows, macOS and Linux, with the same visual identity.

| | |
|---|---|
| **One button** | Enter your username and password once. Then just tap **Connect**. |
| **Automatic login** | If the captive portal is still pending, the app signs in to the intranet for you. |
| **No manual proxy** | Leave the phone's WiFi settings alone. The VPN handles everything. |
| **Signed updates** | Launch prompt, Ed25519-signed manifest, SHA-256, `versionCode` and APK signature verified before installing. |
| **Direct intranet** | Traffic to `*.upr.edu.cu` and private IPv4 ranges goes directly over WiFi; everything else uses the proxy. |
| **Light and dark theme** | Switch between dark and light modes from the moon/sun button in the header, just like the desktop app. |

## Screenshots

<div align="center">
  <img src="docs/screenshots/demo.gif" alt="Animated demo: start, connection, About with the creators and light theme" width="340">
</div>

| Disconnected (dark) | Disconnected (light) |
| --- | --- |
| ![Main screen in dark mode, disconnected](docs/screenshots/black-theme.png) | ![Main screen in light mode, disconnected](docs/screenshots/white-theme.png) |

| Connected (dark) | Connected (light) |
| --- | --- |
| ![Main screen connected in dark mode](docs/screenshots/connected-dark.png) | ![Main screen connected in light mode](docs/screenshots/connected-light.png) |

| About · Creators (dark) | About · Creators (light) |
| --- | --- |
| ![Creators in About, dark mode](docs/screenshots/about-creators.png) | ![Creators in About, light mode](docs/screenshots/about-creators-light.png) |

<p align="center"><sub>Connection state, traffic metrics and a direct link to the intranet on one screen. The “Connected” screenshots are an emulator demo against a simulated local proxy (<code>10.0.2.2:18080</code>), not a validation of the UPR network.</sub></p>

## How it works

<img src="docs/brand/flow-en.svg" alt="Flow: apps, local VPN, SOCKS5 bridge, UPR proxy and internet" width="100%">

The app captures traffic through a TUN interface, forwards it to a SOCKS5 bridge on `127.0.0.1:1080`, and sends it to the UPR proxy with Basic authentication. Credentials are stored on the phone with **AES-256-GCM**.

<details>
<summary><b>See the connection flow</b></summary>

<br>

```mermaid
%%{init: {'theme':'base','themeVariables':{'primaryColor':'#0B4024','primaryTextColor':'#F3FAF5','primaryBorderColor':'#2ECC71','lineColor':'#1F9D55','secondaryColor':'#08301B','tertiaryColor':'#04160C','fontFamily':'Segoe UI, Roboto, Helvetica, Arial, sans-serif','actorBkg':'#0B4024','actorBorder':'#2ECC71','actorTextColor':'#F3FAF5','signalColor':'#2ECC71','signalTextColor':'#B5D6C1','noteBkgColor':'#08301B','noteBorderColor':'#B5D6C1'}}}%%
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

> **Which APK should I download?** `UPRProxy-<version>.apk` is the only APK in each release. Install it on any device; the built-in updater uses that same file.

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

More details in [FAQ](docs/FAQ.md) and [Troubleshooting](docs/INSTALL.md).

## Privacy

- Username and password are encrypted with **Android Keystore**.
- Credentials are only sent to the UPR proxy and portal for authentication.
- No analytics, no trackers, no project-operated servers.
- Diagnostics are only shared when you choose to.

See [PRIVACY.md](PRIVACY.md) (Spanish) for details.

## Build

Requirements: **JDK 17** and **Android SDK 36**.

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
| [FAQ](docs/FAQ.md) | Usage, privacy, diagnostics and support (Spanish) |
| [Architecture](docs/ARCHITECTURE.md) | Components and internal flow |
| [Setup](docs/SETUP.md) | Development environment |
| [Branches and versions](docs/BRANCHES.md) | Repository workflow |
| [CI/CD](docs/CI-CD.md) | Automated builds and releases |
| [Signed updates](docs/ACTUALIZACIONES.md) | Ed25519 manifest, keys and APK verification (Spanish) |
| [Terms of use](TERMS.md) | Conditions of use and non-affiliation notice (Spanish) |
| [Privacy](PRIVACY.md) | Data processed by the app and permissions (Spanish) |
| [Third-party notices](THIRD_PARTY_NOTICES.md) | Licenses of bundled components (Spanish) |

## Credits

**Creators:**

- **Héctor Manuel Gutiérrez** — [@storm2801](https://github.com/storm2801)
- **Marcel Expósito del Collado** — [@m4rc3lex](https://github.com/m4rc3lex)

## License

Code under the [MIT](LICENSE) license © 2026 storm2801. A Spanish reference
translation is available in [LICENSE.es.md](LICENSE.es.md).

The **Outfit** typeface is included under the SIL Open Font License 1.1; its
text is in [`licenses/Outfit-OFL.txt`](licenses/Outfit-OFL.txt). Other
third-party components and their licenses are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

UPR Proxy is an independent project maintained by the community. It has no
affiliation, sponsorship or official endorsement from the University of Pinar
del Río (UPR) or its departments; the name "UPR" is used only to describe the
campus network. Rights in third-party names and trademarks belong to their
respective owners.

By using, building or distributing the project you accept [TERMS.md](TERMS.md);
data handling is described in [PRIVACY.md](PRIVACY.md).
