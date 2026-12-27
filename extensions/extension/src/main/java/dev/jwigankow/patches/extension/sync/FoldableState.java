package dev.jwigankow.patches.extension.sync;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;

@SuppressWarnings("unused")
public final class FoldableState {

    public interface PostureListener {
        void onPostureChanged(boolean unfolded, boolean tabletop, float angle);
    }

    public interface RecreateCondition {
        boolean shouldRecreate(Activity activity, boolean isLandscape);
    }

    // String/int literals so the class compiles and runs cleanly on minSdk 23.
    private static final String FEATURE_SENSOR_HINGE_ANGLE = "android.hardware.sensor.hinge_angle";
    private static final int TYPE_HINGE_ANGLE = 36;
    private static final float UNFOLDED_ANGLE_THRESHOLD = 30.0f;
    private static final float TABLETOP_MIN_ANGLE = 60.0f;
    private static final float TABLETOP_MAX_ANGLE = 140.0f;

    private static final long RECREATE_DEBOUNCE_MS = 250L;
    private static final long UNREGISTER_DELAY_MS = 1000L;

    private static final String MAIN_ACTIVITY_NAME = "com.laurencedawson.reddit_sync.ui.activities.MainActivity";
    private static final String CASUAL_ACTIVITY_NAME = "com.laurencedawson.reddit_sync.ui.activities.CasualActivity";

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Boolean> ACTIVITY_CREATED_UNFOLDED_STATE = new WeakHashMap<>();
    private static final List<Runnable> SETTINGS_RELOAD_LISTENERS = new CopyOnWriteArrayList<>();
    private static final Set<String> REGISTERED_SETTING_KEYS = new CopyOnWriteArraySet<>();
    private static final List<RecreateCondition> RECREATE_CONDITIONS = new CopyOnWriteArrayList<>();
    private static final List<WeakReference<PostureListener>> POSTURE_LISTENERS = new CopyOnWriteArrayList<>();

    private static volatile boolean initialized;
    private static volatile boolean isFoldable;
    private static volatile boolean hasHingeReading;
    private static volatile boolean lastUnfoldedState;
    private static volatile boolean lastTabletopState;
    private static volatile float lastAngle;
    private static volatile SharedPreferences activePrefs;
    private static SharedPreferences observedPrefs;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREF_CHANGE_LISTENER =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                    if (key == null) {
                        return;
                    }
                    if ("post_columns_unfolded".equals(key)
                            || key.startsWith("foldable_")
                            || REGISTERED_SETTING_KEYS.contains(key)) {
                        for (Runnable listener : SETTINGS_RELOAD_LISTENERS) {
                            listener.run();
                        }
                    }
                }
            };

    private static Context appContext;
    private static SensorManager sensorManager;
    private static Sensor hingeSensor;
    private static boolean listenerRegistered;
    private static int startedActivities;
    private static WeakReference<Activity> currentActivity;
    private static WeakReference<Activity> resumedPostsActivity;

    private static final SensorEventListener HINGE_LISTENER = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                return;
            }
            float angle = event.values[0];
            boolean unfolded = angle >= UNFOLDED_ANGLE_THRESHOLD;
            boolean tabletop = angle >= TABLETOP_MIN_ANGLE && angle <= TABLETOP_MAX_ANGLE;
            boolean unfoldedChanged = !hasHingeReading || unfolded != lastUnfoldedState;
            boolean tabletopChanged = !hasHingeReading || tabletop != lastTabletopState;
            hasHingeReading = true;
            lastAngle = angle;
            lastUnfoldedState = unfolded;
            lastTabletopState = tabletop;
            if (unfoldedChanged || tabletopChanged) {
                notifyPostureListeners(unfolded, tabletop, angle);
            }
            if (unfoldedChanged) {
                scheduleRecreateCheck();
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // No action needed.
        }
    };

    private static final Runnable RECREATE_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            Activity act = resumedPostsActivity != null ? resumedPostsActivity.get() : null;
            if (act == null || act.isFinishing() || act.isDestroyed()) {
                return;
            }
            Boolean applied = ACTIVITY_CREATED_UNFOLDED_STATE.get(act);
            boolean currentUnfolded = isUnfolded();
            if (applied == null || applied == currentUnfolded) {
                return;
            }
            boolean isLandscape = act.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
            for (RecreateCondition condition : RECREATE_CONDITIONS) {
                if (condition.shouldRecreate(act, isLandscape)) {
                    act.recreate();
                    return;
                }
            }
        }
    };

    private static final Runnable UNREGISTER_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            if (startedActivities <= 0) {
                unregisterHingeListener();
            }
        }
    };

    private static final Application.ActivityLifecycleCallbacks LIFECYCLE_CALLBACKS =
            new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                    currentActivity = new WeakReference<>(activity);
                    if (isFoldable && isPostsActivity(activity)) {
                        ACTIVITY_CREATED_UNFOLDED_STATE.put(activity, isUnfolded());
                    }
                }

                @Override
                public void onActivityStarted(Activity activity) {
                    currentActivity = new WeakReference<>(activity);
                    if (isFoldable) {
                        startedActivities++;
                        MAIN_HANDLER.removeCallbacks(UNREGISTER_RUNNABLE);
                        registerHingeListener();
                    }
                }

                @Override
                public void onActivityResumed(Activity activity) {
                    currentActivity = new WeakReference<>(activity);
                    if (isFoldable && isPostsActivity(activity)) {
                        resumedPostsActivity = new WeakReference<>(activity);
                        Boolean applied = ACTIVITY_CREATED_UNFOLDED_STATE.get(activity);
                        if (applied != null && applied != isUnfolded()) {
                            scheduleRecreateCheck();
                        }
                    }
                }

                @Override
                public void onActivityPaused(Activity activity) {
                    if (resumedPostsActivity != null && resumedPostsActivity.get() == activity) {
                        resumedPostsActivity = null;
                    }
                }

                @Override
                public void onActivityStopped(Activity activity) {
                    if (isFoldable) {
                        startedActivities = Math.max(0, startedActivities - 1);
                        if (startedActivities == 0 && !activity.isChangingConfigurations()) {
                            MAIN_HANDLER.removeCallbacks(UNREGISTER_RUNNABLE);
                            MAIN_HANDLER.postDelayed(UNREGISTER_RUNNABLE, UNREGISTER_DELAY_MS);
                        }
                    }
                }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
                    // No action needed.
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                    if (currentActivity != null && currentActivity.get() == activity) {
                        currentActivity = null;
                    }
                    ACTIVITY_CREATED_UNFOLDED_STATE.remove(activity);
                }
            };

    private FoldableState() {
    }

    public static void init(Application application) {
        if (initialized || application == null) {
            return;
        }
        initialized = true;
        appContext = application.getApplicationContext();

        if (Build.VERSION.SDK_INT >= 30) {
            boolean hasFeature = appContext.getPackageManager()
                    .hasSystemFeature(FEATURE_SENSOR_HINGE_ANGLE);
            sensorManager = (SensorManager) appContext.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null) {
                hingeSensor = sensorManager.getDefaultSensor(TYPE_HINGE_ANGLE);
            }
            isFoldable = hasFeature || hingeSensor != null;
        } else {
            isFoldable = false;
        }

        // Always register lifecycle callbacks so currentActivity is tracked even on non-foldables
        // (needed for accurate WindowMetrics in split-screen / multi-window).
        application.registerActivityLifecycleCallbacks(LIFECYCLE_CALLBACKS);

        if (isFoldable && sensorManager != null && hingeSensor != null) {
            lastUnfoldedState = appContext.getResources().getConfiguration().smallestScreenWidthDp >= 600;
            registerHingeListener();
        }
    }

    public static boolean isFoldableDevice() {
        return isFoldable;
    }

    public static boolean isUnfolded() {
        if (hasHingeReading) {
            return lastUnfoldedState;
        }
        return appContext != null
                && appContext.getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    public static boolean isTabletop() {
        return isFoldable
                && hasHingeReading
                && lastAngle >= TABLETOP_MIN_ANGLE
                && lastAngle <= TABLETOP_MAX_ANGLE;
    }

    public static float getLastHingeAngle() {
        return lastAngle;
    }

    public static Activity getCurrentActivity() {
        Activity act = currentActivity != null ? currentActivity.get() : null;
        if (act == null || act.isFinishing() || act.isDestroyed()) {
            return null;
        }
        return act;
    }

    public static Context getAppContext() {
        return appContext;
    }

    public static void onSettingsLoaded(SharedPreferences prefs) {
        activePrefs = prefs;
        if (prefs != null && prefs != observedPrefs) {
            if (observedPrefs != null) {
                observedPrefs.unregisterOnSharedPreferenceChangeListener(PREF_CHANGE_LISTENER);
            }
            prefs.registerOnSharedPreferenceChangeListener(PREF_CHANGE_LISTENER);
            observedPrefs = prefs;
        }
        for (Runnable listener : SETTINGS_RELOAD_LISTENERS) {
            listener.run();
        }
    }

    public static SharedPreferences getActivePrefs() {
        SharedPreferences prefs = activePrefs;
        if (prefs != null) {
            return prefs;
        }
        if (appContext != null) {
            return PreferenceManager.getDefaultSharedPreferences(appContext);
        }
        return null;
    }

    public static void registerSettingsReloadListener(Runnable listener) {
        if (listener == null) {
            return;
        }
        SETTINGS_RELOAD_LISTENERS.add(listener);
        if (activePrefs != null) {
            listener.run();
        }
    }

    public static void registerFoldableSettingKey(String key) {
        if (key != null) {
            REGISTERED_SETTING_KEYS.add(key);
        }
    }

    public static int mixSettingsHash(int baseHash) {
        SharedPreferences prefs = getActivePrefs();
        if (prefs == null) {
            return baseHash;
        }
        int hash = baseHash;
        Map<String, ?> all;
        try {
            all = prefs.getAll();
        } catch (Exception ignored) {
            return baseHash;
        }
        if (all == null) {
            return baseHash;
        }
        hash = mixKey(hash, all, "post_columns_unfolded");
        for (String key : REGISTERED_SETTING_KEYS) {
            if (!"post_columns_unfolded".equals(key)) {
                hash = mixKey(hash, all, key);
            }
        }
        return hash;
    }

    private static int mixKey(int hash, Map<String, ?> all, String key) {
        Object value = all.get(key);
        return 31 * hash + (value != null ? value.hashCode() : 0);
    }

    public static boolean shouldIncludePreferenceInSearch(String key) {
        if ("post_columns_unfolded".equals(key)
                || (key != null && key.startsWith("foldable_"))
                || (key != null && REGISTERED_SETTING_KEYS.contains(key))) {
            return isFoldable;
        }
        return true;
    }

    public static void addPostureListener(PostureListener listener) {
        if (listener == null) {
            return;
        }
        for (WeakReference<PostureListener> ref : POSTURE_LISTENERS) {
            if (ref.get() == listener) {
                return;
            }
        }
        POSTURE_LISTENERS.add(new WeakReference<>(listener));
    }

    public static void removePostureListener(PostureListener listener) {
        if (listener == null) {
            return;
        }
        for (WeakReference<PostureListener> ref : POSTURE_LISTENERS) {
            PostureListener item = ref.get();
            if (item == null || item == listener) {
                POSTURE_LISTENERS.remove(ref);
            }
        }
    }

    public static void registerRecreateCondition(RecreateCondition condition) {
        if (condition != null) {
            RECREATE_CONDITIONS.add(condition);
        }
    }

    public static int parseIntClamped(Object rawValue, int fallback, int min, int max) {
        int value = fallback;
        if (rawValue instanceof String) {
            try {
                value = Integer.parseInt((String) rawValue);
            } catch (NumberFormatException ignored) {
                value = fallback;
            }
        } else if (rawValue instanceof Number) {
            value = ((Number) rawValue).intValue();
        }
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    public static String getStringPref(String key, String defaultValue) {
        SharedPreferences prefs = getActivePrefs();
        if (prefs == null) {
            return defaultValue;
        }
        try {
            return prefs.getString(key, defaultValue);
        } catch (ClassCastException ignored) {
            return defaultValue;
        }
    }

    public static boolean getBooleanPref(String key, boolean defaultValue) {
        SharedPreferences prefs = getActivePrefs();
        if (prefs == null) {
            return defaultValue;
        }
        try {
            return prefs.getBoolean(key, defaultValue);
        } catch (ClassCastException ignored) {
            return defaultValue;
        }
    }

    private static void notifyPostureListeners(final boolean unfolded, final boolean tabletop, final float angle) {
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                for (WeakReference<PostureListener> ref : POSTURE_LISTENERS) {
                    PostureListener listener = ref.get();
                    if (listener == null) {
                        POSTURE_LISTENERS.remove(ref);
                    } else {
                        listener.onPostureChanged(unfolded, tabletop, angle);
                    }
                }
            }
        });
    }

    private static void registerHingeListener() {
        if (listenerRegistered || sensorManager == null || hingeSensor == null) {
            return;
        }
        listenerRegistered = sensorManager.registerListener(
                HINGE_LISTENER,
                hingeSensor,
                SensorManager.SENSOR_DELAY_NORMAL
        );
    }

    private static void unregisterHingeListener() {
        if (!listenerRegistered || sensorManager == null) {
            return;
        }
        sensorManager.unregisterListener(HINGE_LISTENER);
        listenerRegistered = false;
    }

    private static void scheduleRecreateCheck() {
        MAIN_HANDLER.removeCallbacks(RECREATE_RUNNABLE);
        MAIN_HANDLER.postDelayed(RECREATE_RUNNABLE, RECREATE_DEBOUNCE_MS);
    }

    private static boolean isPostsActivity(Activity activity) {
        if (activity == null) {
            return false;
        }
        String className = activity.getClass().getName();
        return MAIN_ACTIVITY_NAME.equals(className) || CASUAL_ACTIVITY_NAME.equals(className);
    }
}
