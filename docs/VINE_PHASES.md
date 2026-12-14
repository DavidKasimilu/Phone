# Vine roadmap (Android 14 first)

1. **Foundation (done here)**: Vine inside the Phone app, app picker, clone = copy APK(s) + private sandbox folders, clone grid, rename/delete.
2. **Runtime core**: hidden-API bypass, load a clone's APK with its own ClassLoader, Resources and native libs, build its Application with redirected data dirs.
3. **Launch inside the Phone app**: stub activities, start a clone's activity and show it in-app, back/exit handling, one process per clone.
4. **System virtualization**: fake PackageManager / ActivityManager views, services, providers, broadcasts, runtime permissions.
5. **Storage and native I/O**: path redirection so each clone only sees its own files, OBB and game data, shared storage bridge.
6. **Compatibility**: Google Play Services and accounts, notifications, WhatsApp and popular games, multiple clones of one app.
7. **Polish and reach**: background running, speed, app lock, shortcuts, update-a-clone, Android 15+ support.
