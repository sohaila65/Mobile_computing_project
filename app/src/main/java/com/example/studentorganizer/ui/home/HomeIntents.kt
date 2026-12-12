package com.example.studentorganizer.ui.home

import android.content.Context
import android.content.Intent

object HomeIntents {

    const val FLUTTER_PACKAGE = "com.example.smart_study_planner"

    /** EXPLICIT launch of the companion Flutter app. Returns null when it is not installed. */
    fun studyPlanner(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(FLUTTER_PACKAGE)
}