# QRierrM keeps Android framework entry points through manifest reachability.

# Shizuku loads this restricted UserService by class name.
-keep class app.qrierr.launcher.ShizukuFreezeService { public <init>(); *; }
