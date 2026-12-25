package com.ilan.homelauncher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

enum class Screen { HOME, DRAWER, SETTINGS, DESIGN, PICK_WIDGET }

/** Where an app picked in the drawer goes */
sealed class PickTarget {
    data class Fav(val m: Mode, val page: Int) : PickTarget()
    data object Dock : PickTarget()
    data class InFolder(val folder: String) : PickTarget()
    data class Into(val folder: String) : PickTarget()
}

object Ui {
    var screen by mutableStateOf(Screen.HOME)
    var edit by mutableStateOf(false)
    var pick by mutableStateOf<PickTarget?>(null)
    var menuFor by mutableStateOf<String?>(null)     // long-pressed app key
    var widgetMode by mutableStateOf(Mode.HOME)      // mode a new widget is added to
    var widgetPage by mutableIntStateOf(0)           // ...and its page
    var homePressed by mutableIntStateOf(0)          // bumps when Home is pressed while we are in front
    var resumed by mutableIntStateOf(0)              // bumps on every resume (refresh calendar etc.)
    var drawerQuery by mutableStateOf("")
    var openFolder by mutableStateOf<String?>(null)  // folder key shown as a popup
    var homeMenu by mutableStateOf(false)            // the long-press menu of the home screen
    var resizing by mutableIntStateOf(0)             // widget id whose resize handles are shown (0 = none)
    var searchFocus by mutableIntStateOf(0)          // bumps to open the drawer with the keyboard up
    var notifFor by mutableStateOf<String?>(null)
    var touchWidget by mutableStateOf(false)
    var undo by mutableStateOf<Pair<String, String>?>(null)   // (message, layout before) – a few seconds to take it back         // a finger is on a widget: the page leaves the scrolling to it    // icon whose latest notification is shown

    fun home() { screen = Screen.HOME; pick = null; menuFor = null; drawerQuery = "" }
}

class MainActivity : ComponentActivity() {
    /** The navigation bar at the bottom: white buttons on the wallpaper, dark buttons on a white bar, or a black bar */
    fun applyBars() {
        val clear = android.graphics.Color.TRANSPARENT
        val nav = when (Look.navBar) {
            1 -> androidx.activity.SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE)
            2 -> androidx.activity.SystemBarStyle.dark(android.graphics.Color.BLACK)
            else -> androidx.activity.SystemBarStyle.dark(clear)
        }
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(clear), navigationBarStyle = nav)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        Store.init(this)
        Look.init(this)
        applyBars()
        Widgets.init(this)
        Apps.load(this)
        Usage.init(this)
        Cloud.init(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    Ui.notifFor != null -> Ui.notifFor = null
                    Ui.menuFor != null -> Ui.menuFor = null
                    Ui.openFolder != null -> Ui.openFolder = null
                    Ui.homeMenu -> Ui.homeMenu = false
                    Ui.resizing != 0 -> Ui.resizing = 0
                    Ui.screen != Screen.HOME -> Ui.home()
                    Ui.edit -> Ui.edit = false
                    // on the home screen Back does nothing, like every launcher
                }
            }
        })

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Root(this) }
        }

        // Calendar/contacts/call permissions are asked in context (schedule card,
        // contact search, first call), not on first launch.
    }

    /** The keyboard only ever rises on an explicit search tap. Leaving for another app
     *  (or coming Home) must not leave a text field focused, or Android raises the
     *  keyboard again by itself when the launcher returns to the front. */
    fun hideKeyboard() {
        runCatching {
            val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
            window.decorView.findFocus()?.clearFocus()
        }
    }

    override fun onPause() { hideKeyboard(); super.onPause() }

    override fun onStart() { super.onStart(); runCatching { Widgets.host.startListening() } }
    override fun onStop() {
        super.onStop(); runCatching { Widgets.host.stopListening() }
        if (Look.cloudAuto) Cloud.backup()
    }

    override fun onResume() {
        super.onResume()
        Ui.resumed++
        Updates.checkIfDue(this)
        if (Look.accentAuto) Look.readWallpaper(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while the launcher is already showing: go back to the main screen
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            hideKeyboard()
            Ui.home(); Ui.edit = false; Ui.openFolder = null; Ui.homeMenu = false; Ui.resizing = 0; Ui.homePressed++
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Ui.resumed++
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        Widgets.onResult(this, requestCode, resultCode)
    }

    /** Pulls down the notification shade (swipe down on the home screen) */
    fun expandNotifications() {
        runCatching {
            val sbs = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbs)
        }
    }
}
