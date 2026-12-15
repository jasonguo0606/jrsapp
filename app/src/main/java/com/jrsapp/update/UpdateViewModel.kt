package com.jrsapp.update

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jrsapp.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

internal enum class UpdateStage { IDLE, CHECKING, CHECKED, DOWNLOADING, READY, FAILED }

internal data class UpdateState(
    val stage: UpdateStage = UpdateStage.IDLE,
    val release: Release? = null,
    val percent: Int = 0,
    val apk: File? = null,
    val error: String? = null
) {
    val hasNewerVersion get() = release?.newerThan(BuildConfig.VERSION_NAME) == true
    val upToDate get() = stage == UpdateStage.CHECKED && !hasNewerVersion
    val available get() = UpdateInstaller.enabled && hasNewerVersion
}

internal class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = AppUpdateRepository(BuildConfig.GITEE_REPO)
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UpdateState())
    val state = _state.asStateFlow()
    private var task: Job? = null

    // Run only from the home screen. Manual checks always bypass the daily interval.
    fun checkIfDue() {
        if (!UpdateInstaller.enabled || state.value.available) return
        val elapsed = System.currentTimeMillis() - prefs.getLong("lastCheck", 0)
        if (elapsed !in 0 until TimeUnit.HOURS.toMillis(24)) check()
    }

    fun check() {
        if (task?.isCompleted == false) return
        task = viewModelScope.launch {
            _state.value = UpdateState(UpdateStage.CHECKING)
            try {
                val release = repository.latest()
                _state.value = UpdateState(UpdateStage.CHECKED, release)
                // Don't hide an outstanding update after a process restart.
                val checked = if (_state.value.available) 0L else System.currentTimeMillis()
                prefs.edit().putLong("lastCheck", checked).apply()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _state.value = UpdateState(UpdateStage.FAILED, error = "暂时无法检查更新，请稍后重试。")
            }
        }
    }

    fun download() {
        val release = state.value.release ?: return
        if (!state.value.available || task?.isCompleted == false) return
        task = viewModelScope.launch {
            val app = getApplication<Application>()
            _state.value = UpdateState(UpdateStage.DOWNLOADING, release)
            try {
                val apk = repository.download(release, File(app.cacheDir, "updates"), {
                    UpdateInstaller.matchesInstalledApp(app, it, release.version)
                }) { bytes ->
                    val percent = (bytes * 100 / release.size).toInt()
                    _state.update { if (it.percent == percent) it else it.copy(percent = percent) }
                }
                _state.value = UpdateState(UpdateStage.READY, release, 100, apk)
            } catch (cancel: CancellationException) {
                _state.value = UpdateState(UpdateStage.CHECKED, release)
                throw cancel
            } catch (_: InvalidUpdate) {
                _state.value = UpdateState(UpdateStage.FAILED, error = "安装包校验失败，已阻止安装。请重新检查更新。")
            } catch (_: Exception) {
                _state.value = UpdateState(UpdateStage.FAILED, release, error = "下载未完成，请检查网络和可用空间后重试。")
            }
        }
    }

    fun pause() {
        if (state.value.stage != UpdateStage.DOWNLOADING) return
        task?.cancel()
        repository.cancel()
    }

    override fun onCleared() {
        repository.cancel()
        super.onCleared()
    }
}
