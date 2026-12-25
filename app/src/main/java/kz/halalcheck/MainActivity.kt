package kz.halalcheck

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import java.util.Locale
import kz.halalcheck.data.Language
import kz.halalcheck.ui.AppTheme
import kz.halalcheck.ui.EntrySheet
import kz.halalcheck.ui.hasTwoPanes
import kz.halalcheck.ui.safeSides
import kz.halalcheck.ui.screens.AboutScreen
import kz.halalcheck.ui.screens.AiScreen
import kz.halalcheck.ui.screens.HomeScreen
import kz.halalcheck.ui.screens.NoticeScreen
import kz.halalcheck.ui.screens.NumbersScreen
import kz.halalcheck.ui.screens.OnboardingScreen
import kz.halalcheck.ui.screens.ResultScreen
import kz.halalcheck.ui.screens.ScanScreen
import kz.halalcheck.ui.screens.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private lateinit var shownLanguage: Language

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        shownLanguage = (base.applicationContext as HalalApp).settings.language
        applyOverrideConfiguration(Configuration().apply {
            fontScale = 0f // Zero means "not set", so the phone's font size still applies.
            setLocale(Locale.forLanguageTag(shownLanguage.tag))
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            LaunchedEffect(vm.language) { if (vm.language != shownLanguage) recreate() }
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(vm) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** The widgets open the app on a chosen screen. */
    private fun handle(intent: Intent) {
        if (!vm.onboarded) return
        when (intent.action) {
            ACTION_SEARCH -> vm.openSearch()
            ACTION_BARCODE -> vm.openScan(ScanMode.BARCODE)
            ACTION_PHOTO -> vm.openScan(ScanMode.PHOTO)
        }
    }

    companion object {
        const val ACTION_SEARCH = "kz.halalcheck.SEARCH"
        const val ACTION_BARCODE = "kz.halalcheck.BARCODE"
        const val ACTION_PHOTO = "kz.halalcheck.PHOTO"
    }
}

@Composable
private fun App(vm: AppViewModel) {
    if (!vm.onboarded) return OnboardingScreen(vm)
    if (!vm.noticeAccepted) return NoticeScreen(vm)
    BackHandler(vm.canGoBack) { vm.back() }
    AnimatedContent(
        vm.screen,
        transitionSpec = { (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 24 }) togetherWith fadeOut(tween(120)) },
        contentKey = { it::class },
        label = "screen",
    ) { screen ->
        // The camera picture goes all the way to the edges, and so does the color of the page shown while AI works.
        if (screen is Screen.Scan) ScanScreen(vm, screen.mode)
        else if (screen == Screen.Result) ResultScreen(vm)
        else Box(Modifier.fillMaxSize().safeSides()) {
            when (screen) {
                Screen.Home -> HomeScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
                Screen.Ai -> AiScreen(vm)
                Screen.About -> AboutScreen(vm)
                Screen.Numbers -> NumbersScreen(vm)
                is Screen.Scan, Screen.Result -> Unit
            }
        }
    }
    if (!hasTwoPanes()) vm.sheet?.let { EntrySheet(it, vm.madhab, vm.language) { vm.sheet = null } }
}
