package io.github.theprismsystem.muninn.bench

/** The native load check in load_check.cpp. Loading the library here keeps JVM tests off it. */
@DeviceOnly
object NativeLoadCheck {
    init {
        System.loadLibrary("muninnbench")
    }

    /** Null driverDir checks the phone's own driver. Answers with JSON that LoadCheck.parse reads. */
    external fun run(
        nativeLibDir: String,
        tmpDir: String,
        driverDir: String?,
        libraryName: String?,
    ): String
}
