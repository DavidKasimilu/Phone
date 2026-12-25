package com.example.vine.runtime;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PersistableBundle;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Java on purpose: execStartActivity is not part of the public SDK, so it is declared here
 * without @Override (the JVM still overrides it) and forwarded to the original through reflection.
 */
public class VineInstrumentation extends Instrumentation {
    private final Instrumentation orig;
    private Method startWithActivity;
    private Method startWithString;

    public VineInstrumentation(Instrumentation orig) {
        this.orig = orig;
        // Take over everything the system already set up on the original object
        for (Field f : Instrumentation.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                f.set(this, f.get(orig));
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public Activity newActivity(ClassLoader cl, String className, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        Activity guest = VineLaunch.createGuestActivity(intent);
        if (guest != null) return guest;
        VineEngine2.beforeNewActivity(intent);
        return super.newActivity(cl, className, intent);
    }

    @Override
    public void callApplicationOnCreate(Application app) {
        VineEngine2.beforeApplicationCreate(app);
        super.callApplicationOnCreate(app);
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle) {
        VineLaunch.prepare(activity);
        useCloneClasses(activity, icicle);
        try {
            super.callActivityOnCreate(activity, icicle);
        } catch (RuntimeException e) {
            // A layout that fails on a missing resource arrives wrapped in an InflateException
            if (!missingResource(e) || !VineLaunch.reopenRepaired(activity)) throw e;
        }
    }

    @Override
    public void callActivityOnDestroy(Activity activity) {
        try {
            super.callActivityOnDestroy(activity);
        } catch (RuntimeException e) {
            if (!VineLaunch.isAbandoned(activity)) throw e;
            VineLaunch.markCalled(activity);
        }
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle, PersistableBundle persistentState) {
        VineLaunch.prepare(activity);
        useCloneClasses(activity, icicle);
        super.callActivityOnCreate(activity, icicle, persistentState);
    }

    private static boolean missingResource(Throwable t) {
        for (int i = 0; t != null && i < 20; i++, t = t.getCause()) {
            if (t instanceof Resources.NotFoundException) return true;
        }
        return false;
    }

    /**
     * A screen reopened by Android gets its saved state back, which holds the clone's own objects.
     * Android looks for their classes in the Phone app unless told otherwise, and the screen crashes.
     */
    private static void useCloneClasses(Activity activity, Bundle state) {
        if (state != null) state.setClassLoader(activity.getClass().getClassLoader());
    }

    public ActivityResult execStartActivity(Context who, IBinder contextThread, IBinder token,
                                            Activity target, Intent intent, int requestCode, Bundle options) {
        if (target == null && VineLaunch.startFromScreen(intent, options)) return null;
        Intent rewritten = VineLaunch.rewrite(who, intent, target != null);
        try {
            if (startWithActivity == null) {
                startWithActivity = Instrumentation.class.getDeclaredMethod("execStartActivity",
                        Context.class, IBinder.class, IBinder.class, Activity.class, Intent.class,
                        int.class, Bundle.class);
                startWithActivity.setAccessible(true);
            }
            return (ActivityResult) startWithActivity.invoke(orig, who, contextThread, token, target,
                    rewritten, requestCode, options);
        } catch (InvocationTargetException e) {
            throw sneaky(e.getCause() != null ? e.getCause() : e);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    public ActivityResult execStartActivity(Context who, IBinder contextThread, IBinder token,
                                            String target, Intent intent, int requestCode, Bundle options) {
        Intent rewritten = VineLaunch.rewrite(who, intent, target != null);
        try {
            if (startWithString == null) {
                startWithString = Instrumentation.class.getDeclaredMethod("execStartActivity",
                        Context.class, IBinder.class, IBinder.class, String.class, Intent.class,
                        int.class, Bundle.class);
                startWithString.setAccessible(true);
            }
            return (ActivityResult) startWithString.invoke(orig, who, contextThread, token, target,
                    rewritten, requestCode, options);
        } catch (InvocationTargetException e) {
            throw sneaky(e.getCause() != null ? e.getCause() : e);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void callActivityOnNewIntent(Activity activity, Intent intent) {
        super.callActivityOnNewIntent(activity, VineLaunch.unwrap(intent));
    }

    /** startActivities(): without this the whole list leaves the clone. */
    public void execStartActivities(Context who, IBinder contextThread, IBinder token,
                                    Activity target, Intent[] intents, Bundle options) {
        Intent[] rewritten = new Intent[intents.length];
        for (int i = 0; i < intents.length; i++) {
            // Only the first one can start from outside a screen; the rest stack on top of it
            rewritten[i] = VineLaunch.rewrite(who, intents[i], target != null || i > 0);
        }
        try {
            Method m = Instrumentation.class.getDeclaredMethod("execStartActivities",
                    Context.class, IBinder.class, IBinder.class, Activity.class, Intent[].class, Bundle.class);
            m.setAccessible(true);
            m.invoke(orig, who, contextThread, token, target, rewritten, options);
        } catch (InvocationTargetException e) {
            throw sneaky(e.getCause() != null ? e.getCause() : e);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static RuntimeException sneaky(Throwable t) {
        if (t instanceof RuntimeException) return (RuntimeException) t;
        if (t instanceof Error) throw (Error) t;
        return new RuntimeException(t);
    }
}
