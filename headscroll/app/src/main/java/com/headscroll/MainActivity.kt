package com.headscroll

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.headscroll.core.TrackingMode
import com.headscroll.ui.calibration.CalibrationScreen
import com.headscroll.ui.home.HomeScreen
import com.headscroll.ui.onboarding.OnboardingScreen
import com.headscroll.ui.premium.PremiumScreen
import com.headscroll.ui.privacy.PrivacyScreen
import com.headscroll.ui.settings.SettingsScreen
import com.headscroll.ui.test.TestModeScreen
import com.headscroll.ui.theme.HeadScrollTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            HeadScrollTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppNavigation()
                }
            }
        }
    }
}

private object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val PREMIUM = "premium"
    const val TEST = "test"
    const val PRIVACY = "privacy"
    const val ACCESSIBILITY = "accessibility"
    const val CALIBRATION = "calibration/{mode}?firstRun={firstRun}"

    fun calibration(mode: TrackingMode, firstRun: Boolean = false) = "calibration/${mode.name}?firstRun=$firstRun"
}

@Composable
private fun AppNavigation() {
    val container = androidx.compose.ui.platform.LocalContext.current.appContainer
    val onboardingDone by container.settings.onboardingDone.collectAsStateWithLifecycle(initialValue = null)
    val done = onboardingDone ?: run {
        Box(Modifier.fillMaxSize()) // lecture DataStore (quelques ms)
        return
    }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()

    NavHost(navController = nav, startDestination = if (done) Routes.HOME else Routes.ONBOARDING) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(onFinished = { nav.navigate(Routes.calibration(TrackingMode.HEAD, firstRun = true)) })
        }
        composable(
            Routes.CALIBRATION,
            arguments = listOf(
                navArgument("mode") { type = NavType.StringType },
                navArgument("firstRun") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            val mode = TrackingMode.valueOf(entry.arguments?.getString("mode") ?: TrackingMode.HEAD.name)
            val firstRun = entry.arguments?.getBoolean("firstRun") ?: false
            val finish: () -> Unit = {
                if (firstRun) {
                    scope.launch { container.settings.setOnboardingDone() }
                    nav.navigate(Routes.HOME) { popUpTo(nav.graph.id) { inclusive = true } }
                } else {
                    nav.popBackStack()
                }
            }
            CalibrationScreen(mode = mode, onDone = finish, onBack = if (firstRun) finish else ({ nav.popBackStack(); Unit }))
        }
        composable(Routes.HOME) {
            HomeScreen(
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenTest = { nav.navigate(Routes.TEST) },
                onOpenPremium = { nav.navigate(Routes.PREMIUM) },
                onOpenPrivacy = { nav.navigate(Routes.PRIVACY) },
                onOpenAccessibilitySetup = { nav.navigate(Routes.ACCESSIBILITY) },
                onCalibrate = { mode -> nav.navigate(Routes.calibration(mode)) },
            )
        }
        composable(Routes.ACCESSIBILITY) {
            // Même page que l'onboarding : divulgation, consentement explicite, puis réglages système.
            OnboardingScreen(onFinished = { nav.popBackStack() }, accessibilityOnly = true)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onCalibrate = { mode -> nav.navigate(Routes.calibration(mode)) },
                onOpenPremium = { nav.navigate(Routes.PREMIUM) },
            )
        }
        composable(Routes.PREMIUM) { PremiumScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.TEST) { TestModeScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.PRIVACY) { PrivacyScreen(onBack = { nav.popBackStack() }) }
    }
}
