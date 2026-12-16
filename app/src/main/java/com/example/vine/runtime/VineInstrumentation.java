package com.example.vine.runtime;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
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
        super.callActivityOnCreate(activity, icicle);
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle, PersistableBundle persistentState) {
        VineLaunch.prepare(activity);
        super.callActivityOnCreate(activity, icicle, persistentState);
    }

    public ActivityResult execStartActivity(Context who, IBinder contextThread, IBinder token,
                                            Activity target, Intent intent, int requestCode, Bundle options) {
        Intent rewritten = VineLaunch.rewrite(who, intent);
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
        Intent rewritten = VineLaunch.rewrite(who, intent);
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

    private static RuntimeException sneaky(Throwable t) {
        if (t instanceof RuntimeException) return (RuntimeException) t;
        if (t instanceof Error) throw (Error) t;
        return new RuntimeException(t);
    }
}
