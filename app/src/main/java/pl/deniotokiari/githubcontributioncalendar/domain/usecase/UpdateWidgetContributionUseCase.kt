package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.core.UseCase
import pl.deniotokiari.githubcontributioncalendar.core.flatMap
import pl.deniotokiari.githubcontributioncalendar.core.mapFailure
import pl.deniotokiari.githubcontributioncalendar.core.successOrNull
import pl.deniotokiari.githubcontributioncalendar.data.datasource.WidgetDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.UserName
import pl.deniotokiari.githubcontributioncalendar.data.repository.AppConfigurationRepository
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class UpdateWidgetContributionUseCase(
    private val widgetDataSource: WidgetDataSource,
    private val contributionsRepository: ContributionsRepository,
    private val appConfigurationRepository: AppConfigurationRepository
) : UseCase<UserName, Result<Unit, DomainError>> {
    override suspend fun invoke(params: UserName): Result<Unit, DomainError> =
        appConfigurationRepository.getYears()
            .flatMap { year ->
                contributionsRepository.updateContributions(userName = params, year)
            }.flatMap { contributions ->
                widgetDataSource.getAllGlanceIds().flatMap { ids ->
                    ids
                        .filter { id -> widgetDataSource.getUserName(id).successOrNull() == params }
                        .map { id ->
                            widgetDataSource.updateContributions(id, contributions).flatMap {
                                widgetDataSource.updateWidget(id)
                            }
                        }
                        .firstOrNull { it is Failed } ?: Success(Unit)
                }
            }.mapFailure { it.toDomain() }
}
