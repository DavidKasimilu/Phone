# Vine roadmap (Android 14 first)

1. **Foundation**: done.
2. **Runtime core**: done.
3. **Launch inside the Phone app**: done.
4. **Isolation**: done (this drop). One process per clone (up to 5 at once), crash and launch reports, clone services run inside the clone process.
5. **Make real apps work**: driven by the crash reports from WhatsApp and Kilimall. Expected: PackageManager and permission views, provider lookup, job scheduling, notifications, storage and path redirection, OBB and game data.
6. **Compatibility**: Play Services and accounts, push, multiple clones of one app, popular games.
7. **Polish and reach**: speed (ahead-of-time compile), background running, app lock, shortcuts, clone updates, Android 15+.
