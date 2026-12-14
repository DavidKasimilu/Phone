# Vine roadmap (Android 14 first)

1. **Foundation**: done.
2. **Runtime core**: done.
3. **Launch inside the Phone app**: done (this drop). Play opens a clone's launcher screen as a full-screen screen of the Phone app; its own screens, back and finish work; content providers start before the app.
4. **Isolation and system virtualization**: one process per clone, fake PackageManager / ActivityManager views, services, broadcasts, provider lookup between clone parts, runtime permissions.
5. **Storage and native I/O**: path redirection, OBB and game data, shared storage bridge.
6. **Compatibility**: Play Services and accounts, notifications, WhatsApp and games, multiple clones of one app.
7. **Polish and reach**: background running, speed, app lock, shortcuts, clone updates, Android 15+.
