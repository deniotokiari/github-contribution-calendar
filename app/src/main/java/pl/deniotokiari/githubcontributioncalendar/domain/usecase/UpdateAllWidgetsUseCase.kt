package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.mapSuccess
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.Count
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class UpdateAllWidgetsUseCase(
    private val widgetDataSource: WidgetDataSource,
    private val appConfigurationRepository: AppConfigurationRepository,
    private val contributionsRepository: ContributionsRepository
) : UseCase<Unit, Result<Count, DomainError>> {
    override suspend fun invoke(params: Unit): Result<Count, DomainError> =
        widgetDataSource.getAllGlanceIds()
            .flatMap { ids ->
                appConfigurationRepository.getYears()
                    .mapSuccess { years -> ids to years }
            }
            .flatMap { (ids, years) ->
                var count = 0
                var firstFailure: Failed<DataError>? = null

                ids.forEach { id ->
                    // A widget without a user name can't be refreshed by retrying, so it isn't a failure.
                    widgetDataSource.getUserName(id).successOrNull()?.let { userName ->
                        contributionsRepository.updateContributions(userName, years)
                            .flatMap { contributions ->
                                widgetDataSource.updateContributions(id, contributions)
                                    .mapSuccess { contributions.colors.isNotEmpty() }
                            }.fold(
                                success = { if (it) count++ },
                                failed = { error -> if (firstFailure == null) firstFailure = Failed(error) }
                            )
                    }
                }

                // Nothing updated while something failed: report it so the worker can retry.
                val failure = firstFailure
                if (count == 0 && failure != null) failure else Count(count).success()
            }.flatMap { count -> widgetDataSource.updateAllWidgets().mapSuccess { count } }
            .mapFailure { it.toDomain() }

}