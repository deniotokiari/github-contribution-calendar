package pl.deniotokiari.githubcontributioncalendar.data.repository

import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.catchingData
import pl.deniotokiari.githubcontributioncalendar.data.datasource.AppConfigurationRemoteDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError
import pl.deniotokiari.githubcontributioncalendar.data.model.Year

class AppConfigurationRepository(
    private val appConfigurationRemoteDataSource: AppConfigurationRemoteDataSource,
) {
    fun getYears(): Result<Year, DataError> =
        catchingData {
            Year(value = appConfigurationRemoteDataSource.getYears())
        }

    fun getUpdateInterval(): Result<Long, DataError> =
        catchingData {
            appConfigurationRemoteDataSource.getRepeatInterval()
        }

    fun getSupportEmail(): Result<String, DataError> =
        catchingData {
            appConfigurationRemoteDataSource.getSupportEmail()
        }
}
