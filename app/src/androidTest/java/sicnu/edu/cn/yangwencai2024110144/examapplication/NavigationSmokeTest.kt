package sicnu.edu.cn.yangwencai2024110144.examapplication

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D 线冒烟测试：四 Tab 可达、作品深链能落到详情页。
 * 需要已连接设备或模拟器，运行命令：gradlew connectedDebugAndroidTest。
 */
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {

    @Before
    fun skipOnboarding() {
        // 引导状态存在 SharedPreferences；测试前直接标记完成，避免启动落在引导页。
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.getSharedPreferences("echo_settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .commit()
    }

    @Test
    fun fourTabsAreReachable() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.stage_canvas)).check(matches(isDisplayed()))

            onView(withId(R.id.nav_library)).perform(click())
            onView(withId(R.id.search_input)).check(matches(isDisplayed()))

            onView(withId(R.id.nav_gallery)).perform(click())
            onView(withId(R.id.artwork_grid)).check(matches(isDisplayed()))

            onView(withId(R.id.nav_settings)).perform(click())
            onView(withId(R.id.row_theme)).check(matches(isDisplayed()))

            onView(withId(R.id.nav_stage)).perform(click())
            onView(withId(R.id.stage_canvas)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun artworkDeepLinkOpensDetail() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("echocanvas://artwork/9001"))
            .setPackage(context.packageName)

        ActivityScenario.launch<MainActivity>(intent).use {
            // 9001 是 FakeArtworkRepository 的种子作品，详情操作区应可见。
            onView(withId(R.id.detail_actions)).check(matches(isDisplayed()))
        }
    }
}
