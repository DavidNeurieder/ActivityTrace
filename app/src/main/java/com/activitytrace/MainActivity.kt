package com.activitytrace

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.activitytrace.demo.DemoDataRepository
import com.activitytrace.ui.DemoDataViewModel
import com.activitytrace.ui.OnboardingScreen
import com.activitytrace.ui.SearchScreen
import com.activitytrace.ui.SearchViewModel
import com.activitytrace.ui.SettingsScreen
import com.activitytrace.ui.BlockedAppsScreen
import com.activitytrace.ui.DemoDataScreen
import com.activitytrace.ui.theme.ActivityTraceTheme
import com.activitytrace.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    private enum class Screen { Search, Settings, BlockedApps, DemoData }

    override fun onResume() {
        super.onResume()
        val secure = getSharedPreferences("activity_trace", Context.MODE_PRIVATE)
            .getBoolean("block_screenshots", false)
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as ActivityTraceApplication
        val searchEngine = app.searchEngine

        setContent {
            val prefs = getSharedPreferences("activity_trace", Context.MODE_PRIVATE)
            var themeMode by remember {
                mutableStateOf(
                    ThemeMode.fromPreference(
                        prefs.getString("theme_mode", null)
                    )
                )
            }

            ActivityTraceTheme(themeMode = themeMode) {
                    if (searchEngine == null) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.db_init_failed),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = stringResource(R.string.db_init_restart),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        return@ActivityTraceTheme
                    }

                val viewModel = ViewModelProvider(
                    this,
                    SearchViewModel.Factory(searchEngine, app)
                )[SearchViewModel::class.java]

                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                var screen by remember { mutableStateOf(Screen.Search) }

                if (screen == Screen.DemoData) {
                    val demoBack = { screen = if (onboarded) Screen.Settings else Screen.Search }
                    BackHandler(onBack = demoBack)
                    val demoViewModel = ViewModelProvider(
                        this,
                        DemoDataViewModel.Factory(
                            DemoDataRepository.getInstance(applicationContext)
                        )
                    )[DemoDataViewModel::class.java]
                    DemoDataScreen(
                        viewModel = demoViewModel,
                        onBack = demoBack,
                    )
                } else if (!onboarded) {
                    OnboardingScreen(
                        onComplete = {
                            prefs.edit().putBoolean("onboarded", true).apply()
                            onboarded = true
                        },
                        onNavigateToDemoData = { screen = Screen.DemoData },
                    )
                } else {
                    when (screen) {
                        Screen.Search -> SearchScreen(
                            viewModel = viewModel,
                            onNavigateToSettings = { screen = Screen.Settings },
                        )
                        Screen.Settings -> {
                            BackHandler { screen = Screen.Search }
                            SettingsScreen(
                                onBack = { screen = Screen.Search },
                                onNavigateToBlockedApps = { screen = Screen.BlockedApps },
                                onNavigateToDemoData = { screen = Screen.DemoData },
                                themeMode = themeMode,
                                onThemeModeChanged = { mode ->
                                    themeMode = mode
                                    prefs.edit().putString("theme_mode", mode.name).apply()
                                },
                            )
                        }
                        Screen.BlockedApps -> {
                            BackHandler { screen = Screen.Settings }
                            BlockedAppsScreen(
                                onBack = { screen = Screen.Settings },
                            )
                        }
                        Screen.DemoData -> error("Unreachable: DemoData handled above")
                    }
                }
            }
        }
    }
}
