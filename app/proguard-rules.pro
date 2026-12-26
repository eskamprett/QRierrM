# QRierrM keeps Android framework entry points through manifest reachability.

# Shizuku loads this restricted UserService by class name.
-keep class app.qrierr.launcher.ShizukuFreezeService { public <init>(); *; }

# Shizuku entry points are reached reflectively so the dependency must survive R8.
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
