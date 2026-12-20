package com.wocami.wocanav

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.wocami.wocanav.band.AuthKeyStore
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import com.wocami.wocanav.data.*
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.wocami.wocanav.protocol.RpkClient
import kotlinx.coroutines.withContext
import com.wocami.wocanav.protocol.RpkFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream

class MainViewModel(app: Application, private val savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val keyStore = AuthKeyStore(app)
    private val prefs = app.getSharedPreferences("band", 0)
    private val settings = app.getSharedPreferences("nav", 0)
    private val guide = app.getSharedPreferences("guide", 0)
    internal val places = Places(app.getSharedPreferences("places", 0), viewModelScope)
    internal val guideDone get() = guide.getBoolean("done", false)
    internal val guideStep = savedState.getStateFlow<GuideStep?>("guideStep", if (guideDone) null else GuideStep.KEY)
    internal val bundledRpk = mutableStateOf<RpkFile?>(null)
    internal val bundleLoading = mutableStateOf(true)
    internal val logImport = mutableStateOf<LogImport>(LogImport.Idle)
    internal val keyNotice = androidx.compose.runtime.derivedStateOf { logImport.value.notice }
    private val db = NavDatabase.get(app)
    val log = NavRuntime.log
    val maskedKey = mutableStateOf(keyStore.masked())
    val devices = mutableStateListOf<BluetoothDevice>()
    val selected = mutableStateOf<BluetoothDevice?>(null)
    internal val cameras = mutableStateOf(CameraStatus())
    internal val cameraBusy = mutableStateOf(false)
    val busy = mutableStateOf(false)
    val feedback = mutableStateOf("")

    init {
        viewModelScope.launch(Dispatchers.IO) { CameraWorker.schedule(app, db) }
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosByTagFlow(CameraWorker.TAG).collect { jobs ->
                cameraBusy.value = jobs.any { it.state == WorkInfo.State.RUNNING }
                val status = withContext(Dispatchers.IO) { db.cameraStatus() }
                cameras.value = if (status.updated == 0L && status.counts.isNotEmpty())
                    status.copy(updated = settings.getLong("cameraUpdated", 0L)) else status
            }
        }
        viewModelScope.launch {
            bundledRpk.value = withContext(Dispatchers.IO) {
                runCatching {
                    readRpk(app.assets.open("band/chiduong.rpk")).also { require(it.id == BAND_APP_ID) }
                }.onFailure { addLog("Không đọc được bản Chỉ đường đi kèm: ${it.message}") }.getOrNull()
            }
            bundleLoading.value = false
        }
    }

    internal fun showGuide(step: GuideStep) { savedState["guideStep"] = step }

    internal fun refreshKey() { maskedKey.value = keyStore.masked() }

    internal fun finishGuide() {
        guide.edit().putBoolean("done", true).apply()
        savedState.set<GuideStep?>("guideStep", null)
    }

    fun addLog(line: String) = NavRuntime.record(line)


    fun updateCameras() = CameraWorker.updateNow(getApplication())

    fun clearTiles() {
        if (busy.value) return
        busy.value = true
        feedback.value = "Đang xóa…"
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { db.clearTiles() }
                feedback.value = "Đã xóa bộ nhớ đệm giới hạn tốc độ."
            } catch (e: Exception) {
                feedback.value = "Không thực hiện được: ${e.message}"
            } finally {
                busy.value = false
            }
        }
    }

    fun setKeyFromText(text: String): Boolean {
        val key = AuthKeyStore.parseKey(text) ?: return false
        keyStore.save(key)
        logImport.value = LogImport.Idle
        maskedKey.value = keyStore.masked()
        addLog("Đã lưu khóa ${maskedKey.value}")
        return true
    }

    fun importLogZip(uri: Uri) {
        viewModelScope.launch {
            logImport.value = LogImport.Reading
            val keys = withContext(Dispatchers.IO) {
                runCatching { AuthKeyStore.keysFromLogZip(getApplication(), uri) }
                    .onFailure { addLog("Không đọc được file: ${it.message}") }
                    .getOrDefault(emptyList())
            }
            if (keys.isEmpty()) {
                logImport.value = LogImport.Failed
                addLog(keyNotice.value)
            } else {
                if (keys.size > 1) addLog("Tìm thấy ${keys.size} khóa, dùng khóa cuối cùng")
                val saved = runCatching { setKeyFromText(keys.last()) }.getOrDefault(false)
                val mask = maskedKey.value
                logImport.value = if (saved && mask != null) LogImport.Saved(mask) else LogImport.Failed
            }
        }
    }

    fun clearKey() {
        keyStore.clear()
        logImport.value = LogImport.Idle
        maskedKey.value = null
        addLog("Đã xóa khóa")
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices() {
        devices.clear()
        selected.value = null
        if (getApplication<Application>().checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            addLog("Cần quyền Thiết bị ở gần")
            return
        }
        val adapter = getApplication<Application>().getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            addLog("Máy không có Bluetooth (máy ảo?)")
            return
        }
        if (!adapter.isEnabled) {
            addLog("Bluetooth đang tắt")
            return
        }
        val bonded = adapter.bondedDevices.orEmpty()
            .sortedByDescending { (it.name ?: "").contains("band", ignoreCase = true) }
        devices += bonded
        selected.value = bonded.find { it.address == prefs.getString("device", null) }
            ?: bonded.firstOrNull { (it.name ?: "").contains("band", ignoreCase = true) }
        addLog("Có ${bonded.size} thiết bị đã ghép đôi")
    }

    fun select(device: BluetoothDevice) {
        selected.value = device
        prefs.edit().putString("device", device.address).apply()
    }

    fun start(simulate: Boolean? = null) {
        if (simulate == false && !NavRuntime.status.value.simulation) return
        NavService.start(getApplication(), simulate)
    }

    fun connect() {
        selected.value?.let(::select)
        NavService.start(getApplication(), reconnect = true)
    }

    fun disconnect() {
        val app = getApplication<Application>()
        app.stopService(Intent(app, NavService::class.java))
    }

    private fun withBand(action: RpkClient.() -> Unit) {
        NavRuntime.command?.invoke(action) ?: addLog("Hãy kết nối với vòng trước")
    }

    fun openBand() = withBand { launchApp(BAND_APP_ID) }
    fun listApps() = withBand(RpkClient::listApps)
    fun deleteApp(id: String) = withBand { this.deleteApp(id) }
    fun sendJson(json: String, id: String = "com.wocami.wocanav") = withBand {
        sendMessage(id, json.toByteArray(Charsets.UTF_8))
    }

    fun installRpk(path: String) = withBand {
        val dir = requireNotNull(getApplication<Application>().getExternalFilesDir(null)).canonicalFile
        val file = File(path).canonicalFile
        require(file.toPath().startsWith(dir.toPath()) && file.isFile) { "Cần file .rpk trong $dir" }
        installRpk(RpkFile.read(file))
    }

    fun installRpk(uri: Uri) = withBand {
        installRpk(readRpk(requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri))))
    }

    internal fun installBundled() {
        val file = bundledRpk.value ?: return
        withBand { installRpk(file) }
    }

    private fun readRpk(input: InputStream): RpkFile = input.use {
        val file = File.createTempFile("vela-", ".rpk", getApplication<Application>().cacheDir)
        try {
            file.outputStream().use { output -> input.copyTo(output) }
            RpkFile.read(file)
        } finally {
            file.delete()
        }
    }

    fun clearLog() = log.clear()

}
