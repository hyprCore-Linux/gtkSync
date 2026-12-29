# GTKSync for Android

Browse and download files from a [gtk-sync](https://github.com/hyprCore-Linux/gtk-sync) server on your phone. gtk-sync is the LAN file sync used by the hyprCore Linux desktop apps.

The app is download only. It doesn't upload, change, or delete anything on the server.

## Features

- Browse the server's folders and search for files and folders
- Download one file, or everything in the current folder
- Files are saved to `Downloads/GTKSync`, keeping their folder structure
- Remembers the server and reconnects when you open the app

## Connecting

You need a running gtk-sync server and a phone that can reach it, usually on the same network. Enter the server's host, port (`8443` by default), username, and password, then tap **Connect**.

## Security

Use this app only on a network you trust.

- **The server's certificate isn't verified.** gtk-sync servers use a private certificate, and the app accepts any certificate. Traffic is encrypted, but someone who can intercept it could pose as your server and read the password.
- **The password is stored unencrypted** in the app's private storage, and Android backups may include it. Use a password you don't use anywhere else.

## Building

Requires Android 7.0 (API 24) or later on the phone, and JDK 17 or later plus the Android SDK to build.

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

To sign release builds, create `keystore.properties` in the project root. Git ignores this file.

```properties
storeFile=/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without it, `./gradlew assembleRelease` produces an unsigned APK.

## License

GNU General Public License v3.0. See [LICENSE](LICENSE).
