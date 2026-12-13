package pl.deniotokiari.githubcontributioncalendar.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.deniotokiari.githubcontributioncalendar.core.FlowUseCase
import pl.deniotokiari.githubcontributioncalendar.core.Result
import pl.deniotokiari.githubcontributioncalendar.core.failed
import pl.deniotokiari.githubcontributioncalendar.core.fold
import pl.deniotokiari.githubcontributioncalendar.core.success
import pl.deniotokiari.githubcontributioncalendar.data.model.UserContributions
import pl.deniotokiari.githubcontributioncalendar.data.repository.ContributionsRepository
import pl.deniotokiari.githubcontributioncalendar.domain.model.DomainError
import pl.deniotokiari.githubcontributioncalendar.domain.model.toDomain

class GetAllContributionsUseCase(
    private val contributionsRepository: ContributionsRepository,
) : FlowUseCase<Unit, Result<List<UserContributions>, DomainError>> {
    override fun invoke(params: Unit): Flow<Result<List<UserContributions>, DomainError>> =
        contributionsRepository
            .allContributions()
            .map { result ->
                result.fold(
                    success = { items -> items.success() },
                    failed = { it.toDomain().failed() },
                )
            }
}
