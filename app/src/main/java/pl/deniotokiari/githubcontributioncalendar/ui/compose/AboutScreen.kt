package pl.deniotokiari.githubcontributioncalendar.ui.compose

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.net.toUri
import org.koin.compose.viewmodel.koinViewModel
import pl.deniotokiari.githubcontributioncalendar.BuildConfig
import pl.deniotokiari.githubcontributioncalendar.R
import pl.deniotokiari.githubcontributioncalendar.core.LocalNavController
import pl.deniotokiari.githubcontributioncalendar.data.model.WidgetConfiguration
import pl.deniotokiari.githubcontributioncalendar.ui.navigation.safeNavigateUp
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSizes
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppSpacing
import pl.deniotokiari.githubcontributioncalendar.ui.theme.AppTheme
import pl.deniotokiari.githubcontributioncalendar.ui.viewmodel.AboutViewModel
import kotlin.random.Random

@Composable
fun AboutScreen(viewModel: AboutViewModel = koinViewModel()) {
    val navController = LocalNavController.current
    val levels = AppTheme.colors.contributionLevels
    val colors = remember(levels) { decorativeGridColors(levels) }
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    AppTopBar(
        title = stringResource(id = R.string.about),
        startAction = {
            IconButton(onClick = { navController.safeNavigateUp() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back_button_description),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .weight(1F),
            ) {
                Text(
                    modifier = Modifier.padding(vertical = AppSpacing.lg),
                    text = stringResource(id = R.string.short_about),
                    style = MaterialTheme.typography.bodyLarge,
                )

                ContributionWidget(
                    user = "",
                    colors = colors,
                    config = WidgetConfiguration.default(),
                    contentDescription = stringResource(id = R.string.blocks_description),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(AppSizes.buttonHeight),
                )

                Text(
                    modifier = Modifier.padding(vertical = AppSpacing.lg),
                    text = stringResource(id = R.string.features_description),
                    style = MaterialTheme.typography.bodyLarge,
                )

                when (val state = uiState) {
                    is AboutViewModel.UiState.Idle -> {
                        TextButton(contentPadding = PaddingValues(vertical = AppSpacing.sm), onClick = {
                            val intent =
                                Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
                                    .putExtra(Intent.EXTRA_EMAIL, arrayOf(state.email))

                            runCatching { context.startActivity(intent) }
                                .onSuccess {
                                    viewModel.onSupportEmailClicked()
                                }.onFailure {
                                    viewModel.onSupportEmailClickFailed()

                                    Toast.makeText(context, R.string.email_client_not_found, Toast.LENGTH_LONG).show()
                                }
                        }) {
                            Text(text = stringResource(id = R.string.contact_via_email))
                        }
                    }

                    AboutViewModel.UiState.Loading -> Unit
                }
            }

            Text(
                text = stringResource(id = R.string.version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                modifier =
                    Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        .padding(AppSpacing.lg)
                        .fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A fixed, data-free pattern of contribution levels for the decorative grid. */
private fun decorativeGridColors(levels: List<Color>): List<Int> {
    val random = Random(DECORATIVE_GRID_SEED)
    return List(DECORATIVE_GRID_BLOCKS) { levels[random.nextInt(levels.size)].toArgb() }
}

private const val DECORATIVE_GRID_SEED = 17
private const val DECORATIVE_GRID_BLOCKS = 400
