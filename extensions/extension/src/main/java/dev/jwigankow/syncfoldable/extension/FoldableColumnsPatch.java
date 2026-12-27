package dev.jwigankow.syncfoldable.extension;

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

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

@SuppressWarnings("unused")
public final class FoldableColumnsPatch {

    public static final String PREF_KEY = "post_columns_unfolded";
    private static final int DEFAULT_COLUMNS = 2;
    private static final int MIN_COLUMNS = 1;
    private static final int MAX_COLUMNS = 5;

    // String/int literals so the class compiles and runs cleanly on minSdk 23.
    private static final String FEATURE_SENSOR_HINGE_ANGLE = "android.hardware.sensor.hinge_angle";
    private static final int TYPE_HINGE_ANGLE = 36;
    private static final float UNFOLDED_ANGLE_THRESHOLD = 30.0f;

    private static final long RECREATE_DEBOUNCE_MS = 250L;
    private static final long UNREGISTER_DELAY_MS = 1000L;

    private static final String MAIN_ACTIVITY_NAME = "com.laurencedawson.reddit_sync.ui.activities.MainActivity";
    private static final String CASUAL_ACTIVITY_NAME = "com.laurencedawson.reddit_sync.ui.activities.CasualActivity";

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Boolean> ACTIVITY_CREATED_UNFOLDED_STATE = new WeakHashMap<>();

    private static volatile boolean initialized;
    private static volatile boolean isFoldable;
    private static volatile boolean hasHingeReading;
    private static volatile boolean lastUnfoldedState;
    private static volatile int unfoldedColumns = DEFAULT_COLUMNS;
    private static volatile int portraitColumns = 1;

    private static Context appContext;
    private static SensorManager sensorManager;
    private static Sensor hingeSensor;
    private static boolean listenerRegistered;
    private static int startedActivities;
    private static WeakReference<Activity> resumedPostsActivity;

    private static final SensorEventListener HINGE_LISTENER = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                return;
            }
            float angle = event.values[0];
            boolean unfolded = angle >= UNFOLDED_ANGLE_THRESHOLD;
            boolean changed = !hasHingeReading || unfolded != lastUnfoldedState;
            hasHingeReading = true;
            lastUnfoldedState = unfolded;
            if (changed) {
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
            if (act.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                return;
            }
            if (unfoldedColumns == portraitColumns) {
                return;
            }
            act.recreate();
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
                    if (isPostsActivity(activity)) {
                        ACTIVITY_CREATED_UNFOLDED_STATE.put(activity, isUnfolded());
                    }
                }

                @Override
                public void onActivityStarted(Activity activity) {
                    startedActivities++;
                    MAIN_HANDLER.removeCallbacks(UNREGISTER_RUNNABLE);
                    registerHingeListener();
                }

                @Override
                public void onActivityResumed(Activity activity) {
                    if (isPostsActivity(activity)) {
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
                    startedActivities = Math.max(0, startedActivities - 1);
                    if (startedActivities == 0 && !activity.isChangingConfigurations()) {
                        MAIN_HANDLER.removeCallbacks(UNREGISTER_RUNNABLE);
                        MAIN_HANDLER.postDelayed(UNREGISTER_RUNNABLE, UNREGISTER_DELAY_MS);
                    }
                }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
                    // No action needed.
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                    ACTIVITY_CREATED_UNFOLDED_STATE.remove(activity);
                }
            };

    private FoldableColumnsPatch() {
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

        if (isFoldable && sensorManager != null && hingeSensor != null) {
            lastUnfoldedState = appContext.getResources().getConfiguration().smallestScreenWidthDp >= 600;
            registerHingeListener();
            application.registerActivityLifecycleCallbacks(LIFECYCLE_CALLBACKS);
        }
    }

    public static boolean isFoldableDevice() {
        return isFoldable;
    }

    public static boolean shouldUseUnfoldedColumns() {
        return isFoldable && isUnfolded();
    }

    public static int loadUnfoldedColumns(SharedPreferences prefs, int currentPortraitColumns) {
        portraitColumns = currentPortraitColumns;
        int parsed = DEFAULT_COLUMNS;
        if (prefs != null) {
            try {
                String raw = prefs.getString(PREF_KEY, String.valueOf(DEFAULT_COLUMNS));
                parsed = parseColumns(raw, DEFAULT_COLUMNS);
            } catch (ClassCastException ignored) {
                parsed = DEFAULT_COLUMNS;
            }
        }
        unfoldedColumns = parsed;
        return parsed;
    }

    public static int onUnfoldedColumnsChanged(Object newValue) {
        int parsed = parseColumns(newValue, DEFAULT_COLUMNS);
        unfoldedColumns = parsed;
        return parsed;
    }

    public static void onPortraitColumnsChanged(Object newValue) {
        portraitColumns = parseColumns(newValue, portraitColumns);
    }

    public static boolean shouldIncludePreferenceInSearch(String key) {
        if (PREF_KEY.equals(key)) {
            return isFoldable;
        }
        return true;
    }

    private static boolean isUnfolded() {
        if (hasHingeReading) {
            return lastUnfoldedState;
        }
        return appContext != null
                && appContext.getResources().getConfiguration().smallestScreenWidthDp >= 600;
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

    private static int parseColumns(Object rawValue, int fallback) {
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
        if (value < MIN_COLUMNS) {
            return MIN_COLUMNS;
        }
        if (value > MAX_COLUMNS) {
            return MAX_COLUMNS;
        }
        return value;
    }
}
