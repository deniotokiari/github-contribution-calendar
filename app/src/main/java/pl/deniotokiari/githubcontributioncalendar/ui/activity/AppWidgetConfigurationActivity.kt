package pl.deniotokiari.githubcontributioncalendar.ui.activity

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.net.toUri
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSizes
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.theme.GitHubContributionCalendarTheme
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.AppWidgetConfigurationViewModel

class AppWidgetConfigurationActivity :
    ComponentActivity(),
    KoinComponent {
    private val viewModel: AppWidgetConfigurationViewModel by inject()
    private val appWidgetId by lazy {
        intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private val launcher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            showContent()
        }

    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        if (savedInstanceState != null || viewModel.isIgnoringBatteryOptimizations()) {
            // Recreated (rotation, process death): the prompt was already shown, don't ask again.
            showContent()
        } else {
            launcher.launch(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = "package:$packageName".toUri()
                },
            )
        }
    }

    // The only setContent call site. rememberSaveable keys saved state by the composition's key hash,
    // which includes the source position of the setContent lambda: content set from two places would
    // drop the typed username when an instance shown after the prompt is recreated.
    private fun showContent() {
        viewModel.trackIsIgnoringBatteryOptimizations()

        setContent { MainContent() }
    }

    @Composable
    private fun MainContent() {
        GitHubContributionCalendarTheme {
            Surface(
                modifier =
                    Modifier
                        .wrapContentHeight()
                        .fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
                shadowElevation = AppSizes.elevation,
            ) {
                var username by rememberSaveable { mutableStateOf("") }
                var okEnabled by rememberSaveable { mutableStateOf(true) }
                val canSubmit = username.isNotEmpty() && okEnabled

                fun submit() {
                    okEnabled = false

                    viewModel.setUpWidget(appWidgetId, username)

                    setResult(
                        Activity.RESULT_OK,
                        Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                    )

                    finish()
                }

                // Reconfiguring a placed widget: show its current user instead of an empty input.
                LaunchedEffect(Unit) {
                    val current = viewModel.currentUserName(appWidgetId)

                    if (username.isEmpty()) username = current
                }

                Column(
                    modifier =
                        Modifier
                            .safeDrawingPadding()
                            .padding(AppSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it.trim()
                        },
                        label = { Text(text = stringResource(R.string.username)) },
                        singleLine = true,
                        // A username: no capitals or autocorrect, and the keyboard's Done key submits.
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions = KeyboardActions(onDone = { if (canSubmit) submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = AppSpacing.lg),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = {
                            setResult(
                                Activity.RESULT_CANCELED,
                            )
                            finish()
                        }) {
                            Text(text = stringResource(id = android.R.string.cancel))
                        }
                        val enterUsernameFirst = stringResource(R.string.enter_username_first)

                        TextButton(
                            onClick = { submit() },
                            enabled = canSubmit,
                            // TalkBack says why OK is disabled; the screen has no room for a hint.
                            modifier =
                                Modifier.semantics {
                                    if (username.isEmpty()) stateDescription = enterUsernameFirst
                                },
                        ) {
                            Text(text = stringResource(id = android.R.string.ok))
                        }
                    }
                }
            }
        }
    }
}
