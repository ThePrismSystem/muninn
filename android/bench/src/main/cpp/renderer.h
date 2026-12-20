// Draws the scene on one driver, one frame per call, as a work description says. It knows
// nothing of players: a profile decides the work, and the visit decides when to draw.
#pragma once

#include <android/native_window.h>

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

/** Where the driver is. An empty driverDir means the phone's own driver. */
struct DriverPaths {
    std::string nativeLibDir;
    std::string tmpDir;
    std::string driverDir;
    std::string libraryName;
};

/** The scene as NativeScene.kt packs it: its buffers, ints and floats, in that file's order. */
struct SceneInput {
    std::vector<const uint8_t *> buffers;
    std::vector<size_t> bufferBytes;
    std::vector<int32_t> ints;
    std::vector<float> floats;
};

/** What frame returns when the driver gives no GPU time. */
constexpr int64_t kNoTiming = -1;

class Renderer {
  public:
    /** Loads the driver and everything the scene needs. Throws Failure. */
    Renderer(ANativeWindow *window, const DriverPaths &paths, const SceneInput &scene);
    ~Renderer();
    Renderer(const Renderer &) = delete;
    Renderer &operator=(const Renderer &) = delete;

    /** The driver's properties, as the load check reports them. */
    const std::string &propertiesJson() const;

    /**
     * Draws one frame from pose (eye xyz, target xyz) with its draws spread over pipelinesInUse
     * material pipelines, and returns an earlier frame's GPU time in nanoseconds, or kNoTiming.
     * Throws Failure.
     */
    int64_t frame(const float *pose, int pipelinesInUse, float seconds);

    int pipelinesBuilt() const;
    /** Builds every material pipeline the path can use, waiting for each; throws Failure. */
    void buildPipelines();

    struct State;

  private:
    std::unique_ptr<State> state;
};
