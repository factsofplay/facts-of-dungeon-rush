package com.factsofplay.dungeonrush;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

/**
 * Accessibility service whose only job is to tap the recommended "Choose" button when
 * auto-pick is on. It reads nothing from other apps and does nothing on its own.
 */
public class TapService extends AccessibilityService {
    public static volatile TapService instance;

    @Override
    protected void onServiceConnected() {
        instance = this;
        ExitLog.logNew(this);
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    /** Single short tap at screen coordinates. @return false if the service is not running. */
    public static boolean tap(float x, float y) {
        TapService s = instance;
        if (s == null) return false;
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        return s.dispatchGesture(g, null, null);
    }
}
