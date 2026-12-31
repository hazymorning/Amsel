<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/readme/header-dark.svg">
  <img src="docs/design/readme/header-light.svg" alt="Amsel. pli-pli-pli-pli-pli">
</picture>

<br>
<br>

Amsel is a free, open-source music player for Music Assistant, made for Android. It comes in light and dark, and in English and German.

<br>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/readme/screens-dark.webp">
  <img src="docs/design/readme/screens-light.webp" alt="Home, Now Playing, the library and the speakers">
</picture>

<br>
<br>

**The ideas behind it:**

- Pleasant design with minimal branding
- Adjustable interface, behaviour and widgets
- Easy speaker management and grouping

<br>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/readme/features-dark.webp">
  <img src="docs/design/readme/features-light.webp" alt="Amsel on phone and tablet, Home being edited, speakers in a group, the sleep timer for audiobooks and widgets in six looks">
</picture>

<br>
<br>

<details>
<summary><b>Features</b></summary>

<br>

- Home screen with custom sections and pins
- Offline browsing of the library
- Search that tolerates typos, also offline
- Playback on the phone itself, with less data usage on mobile networks
- Confirmation before interrupting music on another speaker
- Optional volume limit
- Bookmarks with notes for audiobooks and podcasts
- Undo after accidental jumps in audiobooks
- 30-second skips in audiobooks, also from headphone buttons
- Separate audiobook progress for each user, even on shared speakers
- Downloads from Audiobookshelf for offline listening
- Sleep timer with fade-out and shake to restart
- Suggestions such as moving playback to the phone when headphones connect
- Widgets from a single button to a full player, with six styles and optional CSS
- Android Auto support
- Layouts for phones, tablets and foldables

</details>
<details>
<summary><b>Requirements</b></summary>

<br>

Android 9 or newer and Music Assistant 2.10 or newer. Audiobookshelf is only needed for downloads. Outside the home network, the server needs an https:// address or a VPN.

</details>
<details>
<summary><b>Installation</b></summary>

<br>

Download the APK from the [latest release](https://github.com/hazymorning/Amsel/releases/latest) and install it. Amsel finds the server on the local network; sign in with a Music Assistant or Home Assistant account. Updates can be installed in the settings or through Obtainium. Android Auto needs one extra step, described in [INSTALL.md](docs/INSTALL.md).

</details>
<details>
<summary><b>Privacy</b></summary>

<br>

Amsel only connects to Music Assistant, to Audiobookshelf and Home Assistant if they are used, and to GitHub to check for updates. No ads, no tracking, no crash reports. Signing out deletes everything stored on the phone except the settings. More in [PRIVACY.md](PRIVACY.md).

</details>
<details>
<summary><b>Security</b></summary>

<br>

Passwords are never stored. The sign-in is kept encrypted on the phone and only sent to the server it belongs to. Outside the home network, Amsel connects over https only. Updates are only installed if they are signed with Amsel's key. To report a security problem, please open a [discussion](https://github.com/hazymorning/Amsel/discussions) without details; everything else is handled in private.

</details>

<br><sub>Amsel is German for blackbird, a rather plain-looking bird known mostly for its song.</sub>
