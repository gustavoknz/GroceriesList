package com.kieling.groceries

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.kieling.groceries.data.AndroidContextHolder
import com.kieling.groceries.data.CurrentActivityHolder
import com.kieling.groceries.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

class GroceriesApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            FirebaseApp.initializeApp(this)
        } catch (e: Exception) {
            Logger.e("GroceriesApplication", "FirebaseApp initialization check", e)
        }
        AndroidContextHolder.applicationContext = applicationContext

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    CurrentActivityHolder.currentActivity = activity
                }

                override fun onActivityPaused(activity: Activity) {}

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {}

                override fun onActivityStarted(activity: Activity) {
                    CurrentActivityHolder.currentActivity = activity
                }

                override fun onActivityStopped(activity: Activity) {}

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) {}

                override fun onActivityDestroyed(activity: Activity) {
                    if (CurrentActivityHolder.currentActivity == activity) {
                        CurrentActivityHolder.currentActivity = null
                    }
                }
            },
        )

        startKoin {
            androidLogger()
            androidContext(this@GroceriesApplication)
            modules(appModule)
        }
    }
}
