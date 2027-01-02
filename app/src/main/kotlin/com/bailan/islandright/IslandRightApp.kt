package com.bailan.islandright

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.DisplayCutout
import androidx.compose.runtime.mutableStateOf
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import com.bailan.islandright.util.LauncherIcon
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Mirrors the settings app's SharedPreferences into LSPosed RemotePreferences.
 * The hook process reads the same remote group and never touches app-private
 * storage directly.
 */
class IslandRightApp : Application(), XposedServiceHelper.OnServiceListener {
    private val prefs: SharedPreferences by lazy {
        getSharedPreferences(IslandRightContract.LOCAL_PREFS, Context.MODE_PRIVATE)
    }
    private val syncExecutor = Executors.newSingleThreadExecutor()
    private val syncScheduled = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var service: XposedService? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in SYNC_KEYS) scheduleSync()
    }

    override fun onCreate() {
        super.onCreate()
        initializeCutoutOnce()
        LauncherIcon.applyFromPreferences(this)
        XposedServiceHelper.registerListener(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    /**
     * The first launch initializes the island-left anchor from the system
     * camera cutout. After that the stored anchor belongs to the user and is
     * never overwritten by the module. Older builds stored the cutout center;
     * migrate that value once to the island-left coordinate.
     */
    private fun initializeCutoutOnce() {
        val rect = readCutoutRect()
        val anchorX = prefs.getInt(IslandRightContract.KEY_ANCHOR_X, IslandRightContract.DEFAULT_ANCHOR_X)
        val anchorY = prefs.getInt(IslandRightContract.KEY_ANCHOR_Y, IslandRightContract.DEFAULT_ANCHOR_Y)
        val hasAnchor = prefs.contains(IslandRightContract.KEY_ANCHOR_X) ||
            prefs.contains(IslandRightContract.KEY_ANCHOR_Y)
        val untouched = !hasAnchor ||
            (anchorX == IslandRightContract.DEFAULT_ANCHOR_X && anchorY == IslandRightContract.DEFAULT_ANCHOR_Y)
        val initialized = prefs.getBoolean(IslandRightContract.KEY_CUTOUT_INITIALIZED, false)
        val leftVersion = prefs.getInt(IslandRightContract.KEY_ANCHOR_LEFT_VERSION, 1)
        if (!initialized) {
            val edit = prefs.edit()
                .putBoolean(IslandRightContract.KEY_CUTOUT_INITIALIZED, true)
                .putInt(IslandRightContract.KEY_ANCHOR_LEFT_VERSION, 2)
            if (rect != null) {
                if (untouched) {
                    edit.putInt(IslandRightContract.KEY_ANCHOR_X, rect.left.coerceAtLeast(0))
                    edit.putInt(IslandRightContract.KEY_ANCHOR_Y, rect.centerY())
                } else {
                    edit.putInt(
                        IslandRightContract.KEY_ANCHOR_X,
                        (anchorX - rect.width() / 2).coerceAtLeast(IslandRightContract.MIN_ANCHOR_X),
                    )
                }
            }
            edit.apply()
            return
        }
        if (leftVersion < 2 && rect != null) {
            prefs.edit()
                .putInt(
                    IslandRightContract.KEY_ANCHOR_X,
                    (anchorX - rect.width() / 2).coerceAtLeast(IslandRightContract.MIN_ANCHOR_X),
                )
                .putInt(IslandRightContract.KEY_ANCHOR_LEFT_VERSION, 2)
                .apply()
        }
    }

    private fun readCutoutRect(): Rect? {
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val displayManager = getSystemService(DisplayManager::class.java)
            val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
            val cutout: DisplayCutout = display.cutout ?: return null
            if (Build.VERSION.SDK_INT >= 29) {
                cutout.boundingRectTop.takeIf { it.width() > 0 || it.height() > 0 }
            } else {
                null
            } ?: cutout.boundingRects.minByOrNull { it.top * 10000 + it.left }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onServiceBind(service: XposedService) {
        this.service = service
        mainHandler.post { xposedConnected.value = true }
        scheduleSync()
    }

    override fun onServiceDied(service: XposedService) {
        if (this.service !== service) return
        this.service = null
        mainHandler.post { xposedConnected.value = false }
    }

    private fun scheduleSync() {
        if (service == null) return
        if (!syncScheduled.compareAndSet(false, true)) return
        syncExecutor.execute {
            syncScheduled.set(false)
            syncToRemote()
        }
    }

    private fun syncToRemote() {
        val currentService = service ?: return
        try {
            val values = prefs.all
            val states = IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
                val default = IslandRightSettings.defaultState(index)
                key to com.bailan.islandright.data.IslandStateSettings(
                    key = key,
                    enabled = values[IslandRightContract.stateEnabledKey(key)] as? Boolean
                        ?: default.enabled,
                    dx = (values[IslandRightContract.stateDxKey(key)] as? Number)?.toInt()
                        ?: default.dx,
                    dy = (values[IslandRightContract.stateDyKey(key)] as? Number)?.toInt()
                        ?: default.dy,
                    width = (values[IslandRightContract.stateWidthKey(key)] as? Number)?.toInt()
                        ?: 0,
                )
            }.toMap()
            val settings = IslandRightSettings(
                enabled = values[IslandRightContract.KEY_ENABLED] as? Boolean
                    ?: IslandRightContract.DEFAULT_ENABLED,
                anchorX = (values[IslandRightContract.KEY_ANCHOR_X] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_ANCHOR_X,
                anchorY = (values[IslandRightContract.KEY_ANCHOR_Y] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_ANCHOR_Y,
                bigWidth = (values[IslandRightContract.KEY_BIG_WIDTH] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_BIG_WIDTH,
                digitTimeDx = (values[IslandRightContract.KEY_DIGIT_TIME_DX] as? Number)?.toInt() ?: 0,
                digitTimeDy = (values[IslandRightContract.KEY_DIGIT_TIME_DY] as? Number)?.toInt() ?: 0,
                digitCallTimeDx = (values[IslandRightContract.KEY_DIGIT_CALL_TIME_DX] as? Number)
                    ?.toInt() ?: 0,
                digitCallTimeDy = (values[IslandRightContract.KEY_DIGIT_CALL_TIME_DY] as? Number)
                    ?.toInt() ?: 0,
                appContentDx = (values[IslandRightContract.KEY_APP_CONTENT_DX] as? Number)?.toInt()
                    ?: 0,
                appContentDy = (values[IslandRightContract.KEY_APP_CONTENT_DY] as? Number)?.toInt()
                    ?: 0,
                smsContentDx = (values[IslandRightContract.KEY_SMS_CONTENT_DX] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_SMS_CONTENT_DX,
                smsContentDy = (values[IslandRightContract.KEY_SMS_CONTENT_DY] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_SMS_CONTENT_DY,
                smsTextDx = (values[IslandRightContract.KEY_SMS_TEXT_DX] as? Number)?.toInt()
                    ?: (values[IslandRightContract.KEY_SMS_CONTENT_DX] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_SMS_TEXT_DX,
                smsTextDy = (values[IslandRightContract.KEY_SMS_TEXT_DY] as? Number)?.toInt()
                    ?: (values[IslandRightContract.KEY_SMS_CONTENT_DY] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_SMS_TEXT_DY,
                states = states,
            ).normalized()

            val remote = currentService.getRemotePreferences(IslandRightContract.REMOTE_GROUP)
            val editor = remote.edit()
                ?: return
            editor.putBoolean(IslandRightContract.KEY_ENABLED, settings.enabled)
            editor.putInt(IslandRightContract.KEY_ANCHOR_X, settings.anchorX)
            editor.putInt(IslandRightContract.KEY_ANCHOR_Y, settings.anchorY)
            editor.putInt(IslandRightContract.KEY_BIG_WIDTH, settings.bigWidth)
            editor.putInt(IslandRightContract.KEY_DIGIT_TIME_DX, settings.digitTimeDx)
            editor.putInt(IslandRightContract.KEY_DIGIT_TIME_DY, settings.digitTimeDy)
            editor.putInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DX, settings.digitCallTimeDx)
            editor.putInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DY, settings.digitCallTimeDy)
            editor.putInt(IslandRightContract.KEY_APP_CONTENT_DX, settings.appContentDx)
            editor.putInt(IslandRightContract.KEY_APP_CONTENT_DY, settings.appContentDy)
            editor.putInt(IslandRightContract.KEY_SMS_CONTENT_DX, settings.smsContentDx)
            editor.putInt(IslandRightContract.KEY_SMS_CONTENT_DY, settings.smsContentDy)
            editor.putInt(IslandRightContract.KEY_SMS_TEXT_DX, settings.smsTextDx)
            editor.putInt(IslandRightContract.KEY_SMS_TEXT_DY, settings.smsTextDy)
            editor.putBoolean(IslandRightContract.KEY_LOG, false)
            IslandRightContract.STATE_KEYS.forEachIndexed { index, key ->
                val state = settings.state(index)
                editor.putBoolean(IslandRightContract.stateEnabledKey(key), state.enabled)
                editor.putInt(IslandRightContract.stateDxKey(key), state.dx)
                editor.putInt(IslandRightContract.stateDyKey(key), state.dy)
                editor.putInt(IslandRightContract.stateWidthKey(key), state.width)
            }
            if (!editor.commit()) {
                Log.w(TAG, "RemotePreferences commit returned false")
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Unable to sync settings to LSPosed: ${error.message}")
        }
    }

    companion object {
        private const val TAG = "IslandRightApp"

        private val SYNC_KEYS: Set<String> = buildSet {
            add(IslandRightContract.KEY_ENABLED)
            add(IslandRightContract.KEY_ANCHOR_X)
            add(IslandRightContract.KEY_ANCHOR_Y)
            add(IslandRightContract.KEY_BIG_WIDTH)
            add(IslandRightContract.KEY_DIGIT_TIME_DX)
            add(IslandRightContract.KEY_DIGIT_TIME_DY)
            add(IslandRightContract.KEY_DIGIT_CALL_TIME_DX)
            add(IslandRightContract.KEY_DIGIT_CALL_TIME_DY)
            add(IslandRightContract.KEY_APP_CONTENT_DX)
            add(IslandRightContract.KEY_APP_CONTENT_DY)
            add(IslandRightContract.KEY_SMS_CONTENT_DX)
            add(IslandRightContract.KEY_SMS_CONTENT_DY)
            add(IslandRightContract.KEY_SMS_TEXT_DX)
            add(IslandRightContract.KEY_SMS_TEXT_DY)
            add(IslandRightContract.KEY_LOG)
            addAll(IslandRightContract.STATE_KEYS.flatMap { key ->
                listOf(
                    IslandRightContract.stateEnabledKey(key),
                    IslandRightContract.stateDxKey(key),
                    IslandRightContract.stateDyKey(key),
                    IslandRightContract.stateWidthKey(key),
                )
            })
        }

        /** Compose observes this to show whether the LSPosed service is reachable. */
        val xposedConnected = mutableStateOf(false)
    }
}
