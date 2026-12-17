package com.shadedeck.app;

import android.view.Surface;

/**
 * Control plane between the app process and the Shizuku-launched shell process.
 * Each screen is a real trusted VirtualDisplay; pixels travel directly from
 * SurfaceFlinger to the Surface supplied here (no screenshots or polling).
 */
interface IDeckService {
    /** Register the app-process Binder token; the shell service exits and cleans up if the app dies. */
    void registerHost(IBinder hostToken);
    /** Stop every display left by a previous host process. Called once before a fresh sync. */
    void resetAll();
    int createDisplay(int key, int width, int height, int dpi, in Surface surface);
    void setSurface(int key, in Surface surface);
    boolean launch(int key, String pkg, String activity);
    boolean resize(int key, int width, int height, int dpi);
    void destroy(int key, boolean stopApp);
    boolean injectTouch(int key, int action, float x, float y, long downTime);
    boolean injectKey(int key, int action, int keyCode, int metaState);
    int getDisplayId(int key);
    String getDiagnostics();
}
