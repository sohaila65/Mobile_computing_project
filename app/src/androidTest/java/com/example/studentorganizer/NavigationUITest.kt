
package com.example.studentorganizer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationUITest {

    @get:Rule
    val activityRule =
        ActivityScenarioRule(MainActivity::class.java)

    @Test
    fun navigateToTasks() {
        onView(withId(R.id.tasksFragment))
            .perform(click())

        onView(withId(R.id.rvTasks))
            .check(matches(isDisplayed()))
    }

    @Test
    fun navigateToHome() {
        onView(withId(R.id.homeFragment))
            .perform(click())
    }

    @Test
    fun navigateToCourses() {
        onView(withId(R.id.coursesFragment))
            .perform(click())
    }

    @Test
    fun navigateToNotes() {
        onView(withId(R.id.notesFragment))
            .perform(click())
    }

    @Test
    fun navigateToTimetable() {
        onView(withId(R.id.timetableFragment))
            .perform(click())
    }
}
