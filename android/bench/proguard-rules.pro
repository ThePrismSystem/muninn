# load_check.cpp answers through this native method, found by its name.
-keepclasseswithmembernames class io.github.theprismsystem.muninn.bench.NativeLoadCheck {
    native <methods>;
}

# renderer_jni.cpp answers through these native methods, found by their names.
-keepclasseswithmembernames class io.github.theprismsystem.muninn.bench.visit.NativeRenderer {
    native <methods>;
}
