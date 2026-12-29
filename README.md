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

- **The app remembers your server's certificate.** gtk-sync servers use a self-signed certificate, so the first time you connect, the app shows its SHA-256 fingerprint and asks whether to trust it. Your password isn't sent until you do. If the certificate changes later, the app stops and warns you.
- **The saved password is encrypted** with a key held in the Android Keystore.
- **The app's data is left out of Android backups** and transfers to a new phone, so you'll enter your connection details again there.

To check the fingerprint, compare it with the `Cert fingerprint` line shown when gtk-sync was installed, or run this on the server, using the `cert_path` from `/etc/gtk-sync/server.toml`:

```bash
sudo openssl x509 -in /var/lib/gtk-sync/cert.pem -noout -fingerprint -sha256
```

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
