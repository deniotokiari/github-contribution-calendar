package pl.deniotokiari.githubcontributioncalendar.domain

import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAllWidgetsConfigurationsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetAppWidgetIdUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetSupportEmailUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetUpdateIntervalUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetRenderDataUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetUserNameUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.GetWidgetsConfigurationsWithContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.ReconcileWidgetsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RefreshContributionsUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.RemoveWidgetDataUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.SetUpWidgetUseCase
import pl.deniotokiari.githubcontributioncalendar.domain.usecase.UpdateWidgetConfigurationUseCase

val domainModule =
    module {
        factoryOf(::SetUpWidgetUseCase)
        factoryOf(::RefreshContributionsUseCase)
        factoryOf(::GetSupportEmailUseCase)
        factoryOf(::GetWidgetsConfigurationsWithContributionsUseCase)
        factoryOf(::UpdateWidgetConfigurationUseCase)
        factoryOf(::RemoveWidgetDataUseCase)
        factoryOf(::ReconcileWidgetsUseCase)
        factoryOf(::GetAllWidgetsConfigurationsUseCase)
        factoryOf(::GetAllContributionsUseCase)
        factoryOf(::GetWidgetUserNameUseCase)
        factoryOf(::GetUpdateIntervalUseCase)
        factoryOf(::GetWidgetRenderDataUseCase)
        factoryOf(::GetAppWidgetIdUseCase)
    }
