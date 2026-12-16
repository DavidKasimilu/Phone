# Vine roadmap (Android 14 first)

1 to 7: done (foundation, runtime, in-app launch, isolation, games, management, lock and settings).
7b: own task per clone is now optional (Layers icon), off by default, as before.
8. Engine 2 (experimental, bolt icon per clone): Android loads the clone like an installed app (real class loader,
   resources, Application, screens), clone identity via the system-component rule, providers through Android's own routine.
   A clone can never open the real installed app by accident.
9. Next if engine 2 gets WhatsApp to run: full system-service translation layer, native file redirection (needs the NDK),
   stub services/receivers pool, notifications that open the clone.
