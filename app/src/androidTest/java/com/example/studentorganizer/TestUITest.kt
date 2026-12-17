
package com.example.studentorganizer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.ActivityTestRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TasksUITest {

    @get:Rule
    val activityRule = ActivityTestRule(MainActivity::class.java)

    @Test
    fun tasksScreenIsDisplayed() {
        onView(withId(R.id.bottom_nav))
            .check(matches(isDisplayed()))

        onView(withId(R.id.tasksFragment))
            .perform(click())

        onView(withId(R.id.rvTasks))
            .check(matches(isDisplayed()))
    }

    @Test
    fun searchTasksIsDisplayed() {
        onView(withId(R.id.tasksFragment))
            .perform(click())

        onView(withId(R.id.etSearchTasks))
            .check(matches(isDisplayed()))
    }

    @Test
    fun userCanSearchForTask() {
        onView(withId(R.id.tasksFragment))
            .perform(click())

        onView(withId(R.id.etSearchTasks))
            .perform(
                typeText("Mobile Computing"),
                closeSoftKeyboard()
            )
    }

    @Test
    fun addTaskButtonIsDisplayed() {
        onView(withId(R.id.tasksFragment))
            .perform(click())

        onView(withId(R.id.fabAddTask))
            .check(matches(isDisplayed()))
    }
}
