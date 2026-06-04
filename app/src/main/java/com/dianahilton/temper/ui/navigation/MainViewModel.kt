package com.dianahilton.temper.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.repo.ConfigRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Backs the signed-in app shell ([MainScreen]). iOS loads its remote feature flags
 * once on launch into `DataManager`; this does the same via [ConfigRepository] so the
 * FAB's Pro-style options reflect the flags rather than being hard-coded.
 *
 * Right now only the "Log a Tasting Flight" (bulk upload) bubble is flag-gated. The
 * `bulk_upload` flag is `requires_paid = false`, so it's available to everyone — which
 * is why iOS shows it without a subscription. [isPro] is hard-coded `false` until Play
 * Billing lands (Step 5); when it does, the entitlement flows in here and the same
 * check will correctly gate any `requires_paid` features too.
 */
class MainViewModel : ViewModel() {
    // Seed from the cache (empty on first launch → defaults to available), so the
    // bubble shows immediately and only ever gets *corrected* once flags load.
    private val _bulkUploadAvailable =
        MutableStateFlow(ConfigRepository.isFeatureAvailable("bulk_upload", isPro = false))
    val bulkUploadAvailable: StateFlow<Boolean> = _bulkUploadAvailable.asStateFlow()

    init {
        viewModelScope.launch {
            ConfigRepository.loadFeatureFlags()
            _bulkUploadAvailable.value =
                ConfigRepository.isFeatureAvailable("bulk_upload", isPro = false)
        }
    }
}
