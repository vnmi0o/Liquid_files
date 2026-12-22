# Privacy

LiquidFiles is a private fork of [Material Files](https://github.com/zhanghai/MaterialFiles) (GPL-3.0).

- **No analytics, no telemetry, no advertising, no third-party tracking.** Firebase, Google Analytics and Crashlytics were removed.
- **Crash logs stay on the device.** Reports are text files in the app's `crash-logs` folder. They are excluded from backups and are never sent anywhere.
- **Network use only on your action.** The app connects to the network only when you open an FTP, SFTP, SMB or WebDAV location, or turn on the built-in FTP server.
- **Built-in FTP server is plain text (no encryption) and local-network only.** It is off until you start it. By default it requires a password, is read-only, and anonymous login is off. Never forward its port on your router.
- **Installed-app list.** The `QUERY_ALL_PACKAGES` permission is used only to list apps and their sizes, and to show owner names in file properties and share targets. Usage access, if you allow it, is used only to read each app's data and cache size. All of it is read locally and not sent anywhere.
- **Settings backup.** Android auto backup may copy app settings to your own Google account so they carry over to a new device.
