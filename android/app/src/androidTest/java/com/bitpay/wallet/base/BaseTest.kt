package com.bitpay.wallet.base

import android.content.Context
import android.content.Intent
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import com.bitpay.wallet.pages.OnboardingPage
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import com.bitpay.wallet.utils.allureScreenshot
import com.bitpay.wallet.utils.WaitUtils
import org.junit.Rule
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.By
import com.bitpay.wallet.utils.RetryRule
import com.bitpay.wallet.MainActivity
import com.bitpay.wallet.MainApplication
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.After
import org.junit.rules.TestName
import java.io.File
import java.security.KeyStore
import java.util.concurrent.TimeUnit

open class BaseTest {

    companion object {
        var skipRelaunch: Boolean = false
        var skipOnboardingHandling: Boolean = false
    }

    /**
     * Number of attempts for this test class. Defaults to 2 (1 initial run +
     * 1 retry). Before each retry, [clearAppDataAndReload] closes the app,
     * destroys the React Native instance and wipes persisted app data
     * (SharedPreferences, databases, files incl. MMKV, caches, AndroidKeyStore)
     * so the next attempt restarts cleanly from step 1 without killing the
     * instrumentation process.
     */
    protected open val retryCount: Int = 2

    // Outer rule (order 0): captures a screenshot only once all retries
    // are exhausted and the test has truly failed.
    @get:Rule(order = 0)
    val screenshotOnFailureRule = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description?) {
            allureScreenshot("Failure - ${description?.methodName}")
        }
    }

    // Inner rule (order 1): re-runs @Before -> test -> @After up to
    // retryCount times, clearing app data and reloading RN between attempts.
    @get:Rule(order = 1)
    val retryRule by lazy { RetryRule(retryCount) { clearAppDataAndReload() } }

    val testName = TestName()

    private val onboardingPage = OnboardingPage()

    @Before
    fun setup() {
        if (!skipRelaunch) launchApp()
        dismissNearbyDevicesPrompt(allow = true)
        dismissLogboxIfPresent()
        dismissDebuggerNotificationIfPresent()
    }

    @After
    fun stopRecording() {
        // val video = ScreenRecorder.stop()
        // allureVideo("Screen Recording - ${testName.methodName}", video)
    }

    private fun launchApp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext

        val device: UiDevice? = try {
            UiDevice.getInstance(instrumentation)
        } catch (e: IllegalStateException) {
            android.util.Log.w("BaseTest", "UiAutomation already registered: ${e.message}")
            null
        }

        device?.let { if (!it.isScreenOn) it.wakeUp() }

        val intent = context.packageManager.getLaunchIntentForPackage("com.bitpay.wallet")
        intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)

        // CI emulators are typically slower than local hardware to load and
        // render the JS bundle. Give RN's startup a generous window before any
        // test attempts its first onView() lookup, rather than racing ahead.
        device?.wait(Until.hasObject(By.pkg("com.bitpay.wallet").depth(0)), 20000)

        // LaunchActivity skips starting MainActivity while MainApplication still
        // lists one in its back stack; start it directly if nothing resumed.
        if (!waitForResumedActivity(10_000)) {
            android.util.Log.w("BaseTest", "No resumed activity after launch — starting MainActivity directly")
            val mainIntent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(mainIntent)
            waitForResumedActivity(20_000)
        }
        Thread.sleep(2000)
    }

    private fun waitForResumedActivity(timeoutMs: Long): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var resumed = false
            instrumentation.runOnMainSync {
                resumed = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).isNotEmpty()
            }
            if (resumed) return true
            Thread.sleep(250)
        }
        return false
    }

    /**
     * Dismisses the React Native Logbox error overlay if it is present.
     * The overlay (shown only in DEV builds) blocks all UI interaction, so it
     * must be cleared before any test can proceed. Loops up to 5 times to
     * handle multiple stacked errors (e.g. "Log 2 of 2").
     */
    private fun dismissLogboxIfPresent() {
        val logboxIndicator = withText("Console Error")
        val dismissButton = withText("Dismiss")

        repeat(5) {
            try {
                WaitUtils.waitForView(logboxIndicator, timeoutMs = 3000)
                android.util.Log.w("BaseTest", "Logbox overlay detected — dismissing")
                onView(dismissButton).perform(click())
                Thread.sleep(500)
            } catch (_: Throwable) {
                return
            }
        }
    }

    /**
     * Dismisses React Native's "Open debugger to view warnings." notification if
     * it is showing. In dev builds a console warning surfaces this pill pinned to
     * the bottom of the screen, where it overlays — and swallows taps meant for —
     * bottom-aligned buttons such as "Continue without an account". RN only shows
     * it once per session, so a single dismissal holds. No-op if it isn't present.
     */
    private fun dismissDebuggerNotificationIfPresent() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val selector = By.descContains("Open debugger to view warnings")
        val pill = device.wait(Until.findObject(selector), 5000) ?: return

        android.util.Log.w("BaseTest", "Debugger-warnings notification present — dismissing")

        val bounds = pill.visibleBounds
        // The dismiss "X" is the right-most clickable child; fall back to a tap at
        // the notification's trailing edge if it can't be resolved.
        val dismiss = pill.findObjects(By.clickable(true))
            .filter { it.visibleBounds != bounds }
            .maxByOrNull { it.visibleBounds.centerX() }
        dismiss?.click() ?: device.click(bounds.right - 40, bounds.centerY())
        device.waitForIdle()

        if (device.hasObject(selector)) {
            device.click(bounds.right - 40, bounds.centerY())
            device.waitForIdle()
        }
        Thread.sleep(300)
    }

    /**
     * If the onboarding "Continue without an account" screen is currently
     * displayed, walk through the standard onboarding flow once so every
     * test starts from a consistent post-onboarding state.
     * If that screen isn't present (e.g. app is already past onboarding,
     * or skipRelaunch left it on a different screen), this is a no-op.
     */
    private fun handleOnboardingIfPresent() {
        if (!onboardingPage.isContinueWithoutAccountDisplayed()) {
            return
        }

        onboardingPage.waitForPageToLoad()
        dismissDebuggerNotificationIfPresent()
        onboardingPage.clickContinueWithoutAccount()
        onboardingPage.clickSkip() // Skip turn on notifications

        assertTrue(
            "Protect Your Wallet was not displayed",
            onboardingPage.verifyProtectYourWalletIsDisplayed()
        )
        onboardingPage.clickSkip()
    }

    protected fun dismissNearbyDevicesPrompt(allow: Boolean) {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val buttonId = if (allow) "permission_allow_button" else "permission_deny_button"
        val packages = listOf(
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
        )
        val deadline = System.currentTimeMillis() + 30_000
        var button: UiObject2? = null
        while (button == null && System.currentTimeMillis() < deadline) {
            button = packages.firstNotNullOfOrNull { pkg ->
                device.findObject(By.res(pkg, buttonId))
            }
            if (button == null) Thread.sleep(500)
        }
        button ?: return
        button.click()
        device.waitForIdle()
    }


    /**
     * Resets the app in-process so the next retry attempt starts from a clean
     * onboarding state without killing the instrumentation process:
     * closes all activities, destroys the React Native instance (which also
     * releases MMKV's in-memory caches), then clears persisted app data
     * (SharedPreferences, SQLite databases, files/caches, AndroidKeyStore).
     * The next @Before launchApp() creates a fresh activity and JS runtime.
     */
    private fun clearAppDataAndReload() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as MainApplication

        // Ensure @Before relaunches the app from scratch on the next attempt.
        skipRelaunch = false
        skipOnboardingHandling = false

        // 1. Finish every activity and wait until MainActivity is destroyed;
        // otherwise LaunchActivity won't start a new one on relaunch.
        instrumentation.runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            listOf(Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.STARTED, Stage.CREATED)
                .flatMap { monitor.getActivitiesInStage(it) }
                .forEach { it.finish() }
        }
        val closeDeadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < closeDeadline) {
            var stillOpen = true
            instrumentation.runOnMainSync {
                stillOpen = app.isActivityInBackStack(MainActivity::class.java)
            }
            if (!stillOpen) break
            Thread.sleep(250)
        }
        instrumentation.waitForIdleSync()

        // 2. Destroy the React Native instance so JS stops writing to storage
        // and MMKV drops its in-memory state before the files are deleted.
        try {
            app.reactHost
                .destroy("RetryRule: reset app state", null)
                .waitForCompletion(30, TimeUnit.SECONDS)
        } catch (e: Exception) {
            android.util.Log.w("BaseTest", "Failed destroying ReactHost: ${e.message}")
        }

        // 3. Clear SharedPreferences (in-memory cache + XML files on disk)
        val sharedPrefsDir = File(context.dataDir, "shared_prefs")
        sharedPrefsDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".xml")) {
                val prefName = file.name.removeSuffix(".xml")
                try {
                    context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                        .edit()
                        .clear()
                        .commit()
                } catch (e: Exception) {
                    android.util.Log.w("BaseTest", "Failed clearing pref $prefName: ${e.message}")
                }
            }
            file.delete()
        }

        // 4. Delete all SQLite databases (including AsyncStorage RKStorage)
        context.databaseList().forEach { dbName ->
            try {
                context.deleteDatabase(dbName)
            } catch (e: Exception) {
                android.util.Log.w("BaseTest", "Failed deleting db $dbName: ${e.message}")
            }
        }
        File(context.dataDir, "databases").listFiles()?.forEach { it.deleteRecursively() }

        // 5. Delete app files and caches (MMKV, Redux persist fs-backup, etc.)
        listOfNotNull(
            context.filesDir,
            context.cacheDir,
            context.noBackupFilesDir,
            context.codeCacheDir,
        ).forEach { dir ->
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }

        // 6. Clear AndroidKeyStore entries (react-native-keychain / encrypted storage)
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            val aliases = keyStore.aliases().toList()
            aliases.forEach { keyStore.deleteEntry(it) }
        } catch (e: Exception) {
            android.util.Log.w("BaseTest", "Failed clearing AndroidKeyStore: ${e.message}")
        }
    }
}