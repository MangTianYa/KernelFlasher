package com.github.capntrips.kernelflasher.ui.screens.main

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.github.capntrips.kernelflasher.common.PartitionUtil
import com.github.capntrips.kernelflasher.common.types.backups.Backup
import com.github.capntrips.kernelflasher.ui.screens.backups.BackupsViewModel
import com.github.capntrips.kernelflasher.ui.screens.reboot.RebootViewModel
import com.github.capntrips.kernelflasher.ui.screens.slot.SlotViewModel
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.nio.FileSystemManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@ExperimentalSerializationApi
class MainViewModel(
    context: Context,
    private val fileSystemManager: FileSystemManager,
    private val navController: NavController
) : ViewModel() {
    companion object {
        const val TAG: String = "KernelFlasher/MainViewModel"
    }

    var slotSuffix: String = ""
        private set
    var kernelVersion: String = ""
        private set
    var isAb: Boolean = false
        private set
    lateinit var slotA: SlotViewModel
        private set
    var slotB: SlotViewModel? = null
        private set
    lateinit var backups: BackupsViewModel
        private set
    lateinit var reboot: RebootViewModel
        private set
    var hasRamoops: Boolean = false
        private set

    private val _isRefreshing: MutableState<Boolean> = mutableStateOf(true)
    private val _isInitialized: MutableState<Boolean> = mutableStateOf(false)
    private var _error: String? = null
    private val _backups: MutableMap<String, Backup> = mutableStateMapOf()

    val isRefreshing: Boolean
        get() = _isRefreshing.value
    val isInitialized: Boolean
        get() = _isInitialized.value
    val hasError: Boolean
        get() = _error != null
    val error: String
        get() = _error!!

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                PartitionUtil.init(context, fileSystemManager)
                kernelVersion = Shell.cmd("echo $(uname -r) $(uname -v)").exec().out.firstOrNull().orEmpty()
                slotSuffix = Shell.cmd("getprop ro.boot.slot_suffix").exec().out.firstOrNull().orEmpty()
                backups = BackupsViewModel(context, fileSystemManager, navController, _isRefreshing, _backups)
                reboot = RebootViewModel(context, fileSystemManager, navController, _isRefreshing)
                // https://cs.android.com/android/platform/superproject/+/android-14.0.0_r18:bootable/recovery/recovery.cpp;l=320
                isAb = slotSuffix.isNotEmpty()
                if (isAb) {
                    val bootA = PartitionUtil.findPartitionBlockDevice(context, "boot", "_a")!!
                    val bootB = PartitionUtil.findPartitionBlockDevice(context, "boot", "_b")!!
                    val initBootA = PartitionUtil.findPartitionBlockDevice(context, "init_boot", "_a")
                    val initBootB = PartitionUtil.findPartitionBlockDevice(context, "init_boot", "_b")
                    slotA = SlotViewModel(context, fileSystemManager, navController, _isRefreshing, slotSuffix == "_a", "_a", bootA, initBootA, _backups)
                    if (slotA.hasError && slotSuffix == "_a") {
                        _error = slotA.error
                    }
                    val loadedSlotB = SlotViewModel(context, fileSystemManager, navController, _isRefreshing, slotSuffix == "_b", "_b", bootB, initBootB, _backups)
                    slotB = loadedSlotB
                    if (loadedSlotB.hasError && slotSuffix == "_b") {
                        _error = loadedSlotB.error
                    }
                } else {
                    val boot = PartitionUtil.findPartitionBlockDevice(context, "boot", "")!!
                    val initBoot = PartitionUtil.findPartitionBlockDevice(context, "init_boot", "")
                    slotA = SlotViewModel(context, fileSystemManager, navController, _isRefreshing, true, "", boot, initBoot, _backups)
                    if (slotA.hasError) {
                        _error = slotA.error
                    }
                    slotB = null
                }

                hasRamoops = fileSystemManager.getFile("/sys/fs/pstore/console-ramoops-0").exists()
            } catch (e: Exception) {
                Log.e(TAG, e.message, e)
                _error = e.message ?: "Initialization failed"
            } finally {
                withContext(Dispatchers.Main) {
                    _isInitialized.value = true
                    _isRefreshing.value = false
                }
            }
        }
    }

    fun refresh(context: Context) {
        if (!isInitialized) return
        launch {
            slotA.refresh(context)
            if (isAb) {
                slotB?.refresh(context)
            }
            backups.refresh(context)
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _isRefreshing.value = true
            }
            try {
                block()
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e(TAG, e.message, e)
                    navController.navigate("error/${Uri.encode(e.message ?: "Unknown error")}") {
                        popUpTo("main")
                    }
                }
            }
            withContext(Dispatchers.Main) {
                _isRefreshing.value = false
            }
        }
    }

    @Suppress("SameParameterValue")
    private fun log(context: Context, message: String, shouldThrow: Boolean = false) {
        Log.d(TAG, message)
        if (!shouldThrow) {
            viewModelScope.launch(Dispatchers.Main) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        } else {
            throw Exception(message)
        }
    }

    fun saveRamoops(context: Context) {
        launch {
            val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm"))
            @SuppressLint("SdCardPath")
            val ramoopsPath = "/sdcard/Download/console-ramoops--$now.log"
            Shell.cmd("cp /sys/fs/pstore/console-ramoops-0 '$ramoopsPath'").exec()
            if (fileSystemManager.getFile(ramoopsPath).exists()) {
                log(context, "Saved ramoops to $ramoopsPath")
            } else {
                log(context, "Failed to save $ramoopsPath", shouldThrow = true)
            }
        }
    }

    fun saveDmesg(context: Context) {
        launch {
            val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm"))
            @SuppressLint("SdCardPath")
            val dmesgPath = "/sdcard/Download/dmesg--$now.log"
            Shell.cmd("dmesg > '$dmesgPath'").exec()
            if (fileSystemManager.getFile(dmesgPath).exists()) {
                log(context, "Saved dmesg to $dmesgPath")
            } else {
                log(context, "Failed to save $dmesgPath", shouldThrow = true)
            }
        }
    }

    fun saveLogcat(context: Context) {
        launch {
            val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm"))
            @SuppressLint("SdCardPath")
            val logcatPath = "/sdcard/Download/logcat--$now.log"
            Shell.cmd("logcat -d > '$logcatPath'").exec()
            if (fileSystemManager.getFile(logcatPath).exists()) {
                log(context, "Saved logcat to $logcatPath")
            } else {
                log(context, "Failed to save $logcatPath", shouldThrow = true)
            }
        }
    }
}
