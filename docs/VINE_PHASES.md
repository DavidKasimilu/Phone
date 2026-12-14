# Vine roadmap (Android 14 first)

1. **Foundation**: done.
2. **Runtime core**: done (this drop). Hidden-API access, native libs, manifest info, class loader, resources, clone Context with private folders, optional Application start. Test with the science (safe) and bolt (deep, tap twice) icons on a clone.
3. **Launch inside the Phone app**: stub activities, show a clone's activity in-app, back/exit, one process per clone.
4. **System virtualization**: fake PackageManager / ActivityManager views, services, providers, broadcasts, runtime permissions.
5. **Storage and native I/O**: path redirection, OBB and game data, shared storage bridge.
6. **Compatibility**: Play Services and accounts, notifications, WhatsApp and games, multiple clones of one app.
7. **Polish and reach**: background running, speed, app lock, shortcuts, clone updates, Android 15+.
