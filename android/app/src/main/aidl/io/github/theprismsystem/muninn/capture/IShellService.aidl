package io.github.theprismsystem.muninn.capture;

// Runs in Shizuku's process as the shell user. Only the two SurfaceFlinger commands that
// allowedCommand accepts run; anything else throws SecurityException.
interface IShellService {
    String run(in String[] args) = 1;

    // The transaction Shizuku sends to stop a user service.
    void destroy() = 16777114;
}
