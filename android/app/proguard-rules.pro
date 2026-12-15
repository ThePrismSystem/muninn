# Shizuku starts the frame capture service by its class name, from the APK, in its own process.
-keep class io.github.theprismsystem.muninn.capture.ShellService { public <init>(); }
