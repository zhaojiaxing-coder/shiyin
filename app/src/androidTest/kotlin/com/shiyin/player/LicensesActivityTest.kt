package com.shiyin.player

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.shiyin.feature.about.LicensesActivity
import com.shiyin.feature.about.R
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 经典 View 体系的仪器测试：Espresso + ActivityScenario。
 *
 * 放在 :app 而不是 :feature:about：这里能直接用真实的 @HiltAndroidApp Application，
 * 被测试的 Activity 由 Hilt 正常注入，不需要额外的 Hilt 测试运行器。
 */
@RunWith(AndroidJUnit4::class)
class LicensesActivityTest {

    // Spec: SPEC-ABOUT-02
    @Test
    fun xml_activity_shows_title_and_recycler() {
        ActivityScenario.launch(LicensesActivity::class.java).use {
            onView(withText("开源许可")).check(matches(isDisplayed()))
            onView(withId(R.id.license_list)).check(matches(isDisplayed()))
        }
    }

    // Spec: SPEC-ABOUT-02
    @Test
    fun compose_view_inside_xml_renders_header() {
        ActivityScenario.launch(LicensesActivity::class.java).use {
            onView(withId(R.id.license_header)).check(matches(isDisplayed()))
        }
    }
}
