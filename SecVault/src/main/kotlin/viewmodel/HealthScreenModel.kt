package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.models.Result
import core.models.view.PasswordView
import core.security.BreachChecker
import core.security.PasswordHealth
import core.security.SecurityContext
import core.service.VaultMapper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import repository.password.PasswordRepository
import java.util.*

class HealthScreenModel(
    private val passwordRepository: PasswordRepository,
    private val vaultMapper: VaultMapper,
    private val breachChecker: BreachChecker = BreachChecker(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ScreenModel {

    private val _report = MutableStateFlow<PasswordHealth.Report?>(null)
    val report: StateFlow<PasswordHealth.Report?> = _report.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var entries: List<PasswordView> = emptyList()
    private var breaches: Map<UUID, Int>? = null

    fun load() {
        screenModelScope.launch(dispatcher) {
            val userId = SecurityContext.getUserId ?: return@launch
            entries = when (val result = passwordRepository.findAllByUserId(userId)) {
                is Result.Success -> result.data.map(vaultMapper::toView)
                is Result.Error -> emptyList()
            }
            _report.value = PasswordHealth.analyze(entries, breaches = breaches)
        }
    }

    /** Opt-in: asks Have I Been Pwned about each password (k-anonymity, hash prefixes only). */
    fun checkBreaches() {
        screenModelScope.launch(dispatcher) {
            _checking.value = true
            _error.value = null
            runCatching { breachChecker.check(entries) }
                .onSuccess {
                    breaches = it
                    _report.value = PasswordHealth.analyze(entries, breaches = it)
                }
                .onFailure { _error.value = "Couldn't reach the breach database: ${it.message}" }
            _checking.value = false
        }
    }

    fun clearError() {
        _error.value = null
    }
}
