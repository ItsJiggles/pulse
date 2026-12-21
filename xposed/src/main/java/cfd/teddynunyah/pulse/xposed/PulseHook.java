package cfd.teddynunyah.pulse.xposed;

import android.app.Activity;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import cfd.teddynunyah.pulse.overlay.PulseOverlay;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Vector / LSPosed / Xposed module entry point.
 * Hooks Activity.onResume and Activity.onDestroy in scoped apps to attach
 * the draggable Pulse haptic & Xbox Series S|X USB-C overlay everywhere.
 */
public class PulseHook implements IXposedHookLoadPackage {

    private static final String TAG = "PulseEverywhere";

    private static final Set<String> EXCLUDED_PACKAGES = new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "cfd.teddynunyah.pulse",
            "cfd.teddynunyah.pulse.xposed"
    ));

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) return;
        if (EXCLUDED_PACKAGES.contains(lpparam.packageName)) return;

        try {
            XposedHelpers.findAndHookMethod(
                    Activity.class,
                    "onResume",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object thisObj = param.thisObject;
                            if (!(thisObj instanceof Activity)) return;
                            try {
                                PulseOverlay.attach((Activity) thisObj);
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": attach failed in " + lpparam.packageName + ": " + t);
                            }
                        }
                    }
            );

            XposedHelpers.findAndHookMethod(
                    Activity.class,
                    "onDestroy",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            Object thisObj = param.thisObject;
                            if (!(thisObj instanceof Activity)) return;
                            try {
                                PulseOverlay.detach((Activity) thisObj);
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": detach failed in " + lpparam.packageName + ": " + t);
                            }
                        }
                    }
            );
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook setup failed in " + lpparam.packageName + ": " + t);
        }
    }
}
