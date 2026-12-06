package pl.deniotokiari.githubcontributioncalendar.domain

import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllWidgetsConfigurationsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllWidgetsConfigurationsWithContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetSupportEmailUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetsConfigurationsWithContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.ReconcileWidgetsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RemoveWidgetDataUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.SetUpWidgetUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.UpdateWidgetConfigurationUseCase

val domainModule = module {
    factoryOf(::SetUpWidgetUseCase)
    factoryOf(::RefreshContributionsUseCase)
    factoryOf(::GetAllWidgetsConfigurationsWithContributionsUseCase)
    factoryOf(::GetSupportEmailUseCase)
    factoryOf(::GetWidgetsConfigurationsWithContributionsUseCase)
    factoryOf(::UpdateWidgetConfigurationUseCase)
    factoryOf(::RemoveWidgetDataUseCase)
    factoryOf(::ReconcileWidgetsUseCase)
    factoryOf(::GetAllWidgetsConfigurationsUseCase)
    factoryOf(::GetAllContributionsUseCase)
}
