package com.pimentel.band9uploader

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelUuid
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.tabs.TabLayout
import androidx.health.connect.client.PermissionController
import com.pimentel.band9uploader.health.HealthConnectAvailability
import com.pimentel.band9uploader.health.HealthConnectExporter
import com.pimentel.band9uploader.health.HealthConnectKind
import com.pimentel.band9uploader.health.HealthView
import com.pimentel.band9uploader.health.WorkoutGps
import com.google.android.material.textfield.TextInputEditText
import com.pimentel.band9uploader.features.AppPickerDialog
import com.pimentel.band9uploader.features.AppPrefs
import com.pimentel.band9uploader.features.ChronoDialogs
import com.pimentel.band9uploader.features.ConfigBackup
import com.pimentel.band9uploader.features.NotificationSchedule
import com.pimentel.band9uploader.features.ReleaseLinks
import com.pimentel.band9uploader.features.WeatherClient
import com.pimentel.band9uploader.n69.N69Watchface
import com.pimentel.band9uploader.protocol.Band9BleClient
import com.pimentel.band9uploader.protocol.XiaomiCrypto
import com.pimentel.band9uploader.protocol.XiaomiProto
import com.pimentel.band9uploader.service.Band9CompanionService
import com.pimentel.band9uploader.service.Band9NotificationListener
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), Band9CompanionService.UiObserver {
    private companion object {
        const val SETTINGS_TAB = 4
        val HEALTH_RATIONALE_ACTIONS = setOf(
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE",
            Intent.ACTION_VIEW_PERMISSION_USAGE,
        )
    }


    private lateinit var prefs: AppPrefs
    private var service: Band9CompanionService? = null
    private var serviceBound = false
    private val bgExecutor = Executors.newSingleThreadExecutor()

    // Header & tabs
    private lateinit var tvStatus: TextView
    private lateinit var tvBatteryBadge: TextView
    private lateinit var tabLayout: TabLayout
    private lateinit var tabViews: List<View>

    // Tab 0 — Home (clean daily dashboard)
    private lateinit var cardHeroBand: MaterialCardView
    private lateinit var tvHeroMeta: TextView
    private lateinit var badgeHeroState: TextView
    private lateinit var btnHeroToggleConnect: MaterialButton
    private lateinit var btnSyncFitness: MaterialButton
    private lateinit var tvFitnessStats: TextView
    private lateinit var healthView: HealthView
    private var shownHealthRevision = -1
    private lateinit var tvMediaNow: TextView
    private lateinit var tvHomeWeather: TextView
    private lateinit var btnQuickWeather: MaterialButton
    private lateinit var btnSyncTime: MaterialButton
    private lateinit var btnRefreshBattery: MaterialButton

    // Tab 1 — Features
    private lateinit var swEnableNotifs: MaterialSwitch
    private lateinit var swNotifScreenOff: MaterialSwitch
    private lateinit var swNotifSchedule: MaterialSwitch
    private lateinit var btnNotifStart: MaterialButton
    private lateinit var btnNotifEnd: MaterialButton
    private lateinit var chipNotifDays: List<Pair<com.google.android.material.chip.Chip, Int>>
    private lateinit var tvNotifScheduleSummary: TextView
    private var hydratingNotifDays = false
    private lateinit var btnPickApps: MaterialButton
    private lateinit var btnBlockedKeywords: MaterialButton
    private lateinit var btnRefreshNotifIcons: MaterialButton
    private lateinit var btnTestNotif: MaterialButton
    private lateinit var swEnableMusic: MaterialSwitch
    private lateinit var swEnableCallMute: MaterialSwitch
    private lateinit var btnTestCallMute: MaterialButton
    private lateinit var swEnableCalls: MaterialSwitch
    private lateinit var swEnableMapsNav: MaterialSwitch
    private lateinit var boxMapsNavOptions: View
    private lateinit var swMapsNavScreenOff: MaterialSwitch
    private lateinit var btnTestMapsNav: MaterialButton
    private lateinit var btnMapsProtocolLab: MaterialButton
    private lateinit var swEnablePcBridge: MaterialSwitch
    private lateinit var swEnablePcNotifications: MaterialSwitch
    private lateinit var boxPcBridgeOptions: View
    private lateinit var chipGroupPcMode: com.google.android.material.chip.ChipGroup
    private lateinit var chipPcModeAuto: com.google.android.material.chip.Chip
    private lateinit var chipPcModeMic: com.google.android.material.chip.Chip
    private lateinit var chipPcModeMedia: com.google.android.material.chip.Chip
    private lateinit var etPcHost: TextInputEditText
    private lateinit var etPcPin: TextInputEditText
    private lateinit var btnDownloadPcBridge: MaterialButton
    private lateinit var btnSharePcBridge: MaterialButton
    private lateinit var btnScanPcQr: MaterialButton
    private lateinit var btnDiscoverPc: MaterialButton
    private lateinit var btnTestPc: MaterialButton
    private lateinit var tvPcBridgeStatus: TextView
    private lateinit var swEnableWeather: MaterialSwitch
    private lateinit var swWeatherAutoLocation: MaterialSwitch
    private lateinit var etWeatherCity: TextInputEditText
    private lateinit var btnSearchCity: MaterialButton
    private lateinit var chipGroupWeatherModel: com.google.android.material.chip.ChipGroup
    private lateinit var chipWeatherModelAuto: com.google.android.material.chip.Chip
    private lateinit var chipWeatherModelEcmwf: com.google.android.material.chip.Chip
    private lateinit var chipWeatherModelIcon: com.google.android.material.chip.Chip
    private lateinit var chipWeatherModelGfs: com.google.android.material.chip.Chip
    private lateinit var chipWeatherModelGem: com.google.android.material.chip.Chip
    private lateinit var tvWeatherModelHint: TextView
    private lateinit var tvWeatherSummary: TextView
    private lateinit var btnSendWeatherNow: MaterialButton
    private lateinit var swEnableCalendar: MaterialSwitch
    private lateinit var swCalendarSchedule: MaterialSwitch
    private lateinit var btnCalendarSlot1: MaterialButton
    private lateinit var btnCalendarSlot2: MaterialButton
    private lateinit var tvCalendarSummary: TextView
    private lateinit var btnSyncCalendarNow: MaterialButton
    private lateinit var btnAddAlarm: MaterialButton
    private lateinit var btnRefreshAlarms: MaterialButton
    private lateinit var containerAlarms: LinearLayout
    private lateinit var btnRefreshBandSettings: MaterialButton
    private lateinit var tvBandMenuSummary: TextView
    private lateinit var btnEditBandMenu: MaterialButton
    private lateinit var tvBandWristSummary: TextView
    private lateinit var btnEditBandWrist: MaterialButton
    private lateinit var swBandDndSync: MaterialSwitch
    private lateinit var tvBandDndSyncHint: TextView
    private lateinit var btnGrantDndPolicy: MaterialButton
    private lateinit var swBandNotifyOnlyWear: MaterialSwitch
    private lateinit var tvBandNotifyOnlyWearHint: TextView
    private lateinit var swBandCameraRemote: MaterialSwitch
    private lateinit var tvBandCameraHint: TextView
    private lateinit var btnPairCameraHid: MaterialButton
    private lateinit var tvBandStepsGoalSummary: TextView
    private lateinit var btnEditBandStepsGoal: MaterialButton
    private lateinit var tvBandHrSummary: TextView
    private lateinit var btnEditBandHr: MaterialButton
    private lateinit var tvBandSpo2Summary: TextView
    private lateinit var btnEditBandSpo2: MaterialButton
    private lateinit var swBandStress: MaterialSwitch
    private lateinit var swBandStanding: MaterialSwitch
    private lateinit var btnBandMaxBattery: MaterialButton
    private var hydratingBandSwitches = false

    // Tab 2 — Watchfaces
    private lateinit var btnOpenStudio: MaterialButton
    private lateinit var btnManageTotp: MaterialButton
    private lateinit var tvTotpSummary: TextView
    private lateinit var btnPickBin: MaterialButton
    private lateinit var tvBinInfo: TextView
    private lateinit var etFaceId: TextInputEditText
    private lateinit var btnRandomId: MaterialButton
    private lateinit var cbPatchId: CheckBox
    private lateinit var btnUpload: MaterialButton
    private lateinit var progressUpload: LinearProgressIndicator
    private lateinit var tvProgress: TextView
    private lateinit var btnRefreshFaces: MaterialButton
    private lateinit var containerFaces: LinearLayout

    // Tab 3 — Settings (Credentials, Companion OS, Permissions & BLE Log)
    private lateinit var etMac: TextInputEditText
    private lateinit var btnScan: MaterialButton
    private lateinit var etAuthKey: TextInputEditText
    private lateinit var btnSaveCredentials: MaterialButton
    private lateinit var btnAuthKeyGuide: MaterialButton
    private lateinit var swBackground: MaterialSwitch
    private lateinit var btnCompanionAssociate: MaterialButton
    private lateinit var btnOpenOnboarding: MaterialButton
    private lateinit var btnExportBackup: MaterialButton
    private lateinit var btnImportBackup: MaterialButton
    private lateinit var tvDownloadsKicker: TextView
    private lateinit var btnOpenObtainium: MaterialButton
    private lateinit var btnSettingsDownloadPcBridge: MaterialButton
    private lateinit var btnSettingsSharePcBridge: MaterialButton
    private lateinit var btnOpenGithubReleases: MaterialButton
    private lateinit var tvNotifPermStatus: TextView
    private lateinit var btnOpenNotifSettings: MaterialButton
    private lateinit var btnCallPerms: MaterialButton
    private lateinit var tvLog: TextView
    private lateinit var scrollLog: ScrollView
    private lateinit var btnCopyLog: MaterialButton
    private lateinit var btnClearLog: MaterialButton

    private val scannedDevices = LinkedHashMap<String, Band9BleClient.DiscoveredDevice>()
    private var devicePickerHandle: ChronoDialogs.DevicePickerHandle? = null
    private var selectedWatchface: N69Watchface? = null
    private var reconnectAfterCompanion = false
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val s = (binder as Band9CompanionService.LocalBinder).service()
            service = s
            serviceBound = true
            s.addUiObserver(this@MainActivity)
            tvLog.text = s.getLogText().let { if (it.isNotEmpty()) "$it\n" else "" }
            refreshAllUi()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service?.removeUiObserver(this@MainActivity)
            service = null
            serviceBound = false
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val grantedCount = grants.values.count { it }
        toast("$grantedCount/${grants.size} permissions granted.")
        if (grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            prefs.weatherAutoLocation = true
            prefs.weatherEnabled = true
            swWeatherAutoLocation.isChecked = true
            swEnableWeather.isChecked = true
            service?.refreshWeatherNow(forceNetwork = true)
        } else if (grants.containsKey(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            prefs.weatherAutoLocation = false
            swWeatherAutoLocation.isChecked = false
        }
        if (grants[Manifest.permission.READ_CALENDAR] == true) {
            prefs.calendarEnabled = true
            swEnableCalendar.isChecked = true
            service?.syncCalendarNow(force = true)
        } else if (grants.containsKey(Manifest.permission.READ_CALENDAR)) {
            prefs.calendarEnabled = false
            swEnableCalendar.isChecked = false
        }
        service?.refreshPermissionsDependentBridges()
        refreshPermissionStatus()
        refreshAllUi()
    }

    private val healthConnectLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        prefs.healthConnectEnabled = granted.isNotEmpty()
        healthView.healthConnectSwitch.isChecked = granted.isNotEmpty()
        if (granted.isEmpty()) {
            toast("Health Connect access was not granted.")
        } else {
            // Permissions may have been added since the last export, so copy the whole history again.
            prefs.healthConnectExportedDay = 0L
            service?.exportToHealthConnect()
        }
    }

    private fun onHealthConnectToggled(checked: Boolean) {
        if (checked == prefs.healthConnectEnabled) return
        if (!checked) {
            prefs.healthConnectEnabled = false
        } else if (HealthConnectExporter.availability(this) != HealthConnectAvailability.AVAILABLE) {
            healthView.healthConnectSwitch.isChecked = false
            toast("Install or update Health Connect first.")
        } else {
            healthConnectLauncher.launch(HealthConnectExporter.permissionsFor(HealthConnectKind.entries))
        }
    }

    private var pendingGpx: String? = null
    private val gpxLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        val gpx = pendingGpx
        pendingGpx = null
        if (uri == null || gpx == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)!!.use { it.write(gpx.toByteArray()) }
            toast("Route saved.")
        } catch (e: Exception) {
            toast("Could not save the route: ${e.message}")
        }
    }

    private val fineLocationLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) askForBackgroundLocation() else finishGpsSetup()
    }
    private val backgroundLocationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { finishGpsSetup() }

    private fun onWorkoutGpsToggled(checked: Boolean) {
        if (checked == prefs.workoutGpsEnabled) return
        when {
            !checked -> prefs.workoutGpsEnabled = false
            hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) -> askForBackgroundLocation()
            else -> fineLocationLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    private fun askForBackgroundLocation() {
        if (WorkoutGps.hasPermission(this)) return finishGpsSetup()
        MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle("Allow location all the time")
            .setMessage(
                "Workouts start on the band while the phone is in your pocket, so Android needs \"Allow all the time\". " +
                    "The app uses GPS only between opening and ending a workout on the band."
            )
            .setPositiveButton("Continue") { _, _ ->
                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            .setOnCancelListener { finishGpsSetup() }
            .setNegativeButton("Cancel") { _, _ -> finishGpsSetup() }
            .show()
    }

    private fun finishGpsSetup() {
        val ok = WorkoutGps.hasPermission(this)
        prefs.workoutGpsEnabled = ok
        healthView.workoutGpsSwitch.isChecked = ok
        if (!ok) toast("Phone GPS stays off without location access.")
    }

    private fun showHealthPrivacyIfAsked(intent: Intent?) {
        if (intent?.action !in HEALTH_RATIONALE_ACTIONS) return
        MaterialAlertDialogBuilder(this)
            .setTitle("Health data")
            .setMessage(
                "Band history is stored only on this phone. If you turn on Copy to Health Connect, the app writes steps, " +
                    "distance, calories, heart rate, blood oxygen, sleep and workouts there. It never reads Health Connect " +
                    "and never sends health data over the internet."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private val pickFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) loadWatchfaceFromUri(uri)
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val json = ConfigBackup.toJson(ConfigBackup.fromPrefs(prefs))
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            toast("Backup exported ✓")
        } catch (e: Exception) {
            toast("Could not export backup: ${e.message}")
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val json = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: error("Empty file.")
            val snap = ConfigBackup.fromJson(json)
            ConfigBackup.applyToPrefs(snap, prefs)
            hydrateSavedPrefs()
            service?.refreshPermissionsDependentBridges()
            refreshAllUi()
            toast("Backup restored (${snap.allowedPackages.size} apps, ${snap.studioFavorites.size} favorites) ✓")
        } catch (e: Exception) {
            toast("Invalid backup: ${e.message}")
        }
    }

    private var pendingTotpQrCallback: ((String) -> Unit)? = null

    private val scanPcQrLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val scanned = result.data?.getStringExtra(QrScannerActivity.EXTRA_SCANNED_TEXT).orEmpty()
            handlePcBridgePairingUri(scanned)
        }
    }

    private val scanTotpQrLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = pendingTotpQrCallback
        pendingTotpQrCallback = null
        if (result.resultCode == RESULT_OK && cb != null) {
            val scanned = result.data?.getStringExtra(QrScannerActivity.EXTRA_SCANNED_TEXT).orEmpty()
            if (scanned.isNotBlank()) cb(scanned)
        }
    }

    private val companionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val info = result.data?.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
            if (info != null) onCompanionAssociated(info) else refreshCompanionStatus()
        }
        restoreBleAfterCompanionIfNeeded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = AppPrefs(this)

        if (!prefs.onboardingDone) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        bindViews()
        applyEdgeToEdgeInsets()
        setupTabs()
        hydrateSavedPrefs()
        setupListeners()
        refreshCompanionStatus()
        intent?.dataString?.takeIf { it.startsWith("band9pc://", ignoreCase = true) }?.let {
            handlePcBridgePairingUri(it)
        }

        val svcIntent = Intent(this, Band9CompanionService::class.java)
        bindService(svcIntent, serviceConn, Context.BIND_AUTO_CREATE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showHealthPrivacyIfAsked(intent)
        intent.dataString?.takeIf { it.startsWith("band9pc://", ignoreCase = true) }?.let {
            handlePcBridgePairingUri(it)
        }
    }

    private fun applyEdgeToEdgeInsets() {
        val header = findViewById<View>(R.id.headerBar)
        val scroll = findViewById<View>(R.id.mainScroll)
        val headerTopOrig = header.paddingTop
        val scrollBottomOrig = scroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(header.paddingLeft, headerTopOrig + bars.top, header.paddingRight, header.paddingBottom)
            scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, scrollBottomOrig + bars.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        service?.addUiObserver(this)
        hydrateSavedPrefs()
        refreshPermissionStatus()
        refreshCompanionStatus()
        service?.refreshPermissionsDependentBridges()
        refreshAllUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        devicePickerHandle?.dismiss()
        bgExecutor.shutdownNow()
        if (serviceBound) {
            service?.removeUiObserver(this)
            unbindService(serviceConn)
            serviceBound = false
        }
    }

    private fun bindViews() {
        tvStatus = findViewById(R.id.tvStatus)
        tvBatteryBadge = findViewById(R.id.tvBatteryBadge)
        tabLayout = findViewById(R.id.tabLayout)
        tabViews = listOf(
            findViewById(R.id.tabHome),
            findViewById(R.id.tabHealth),
            findViewById(R.id.tabFeatures),
            findViewById(R.id.tabWatchfaces),
            findViewById(R.id.tabSettings),
        )

        cardHeroBand = findViewById(R.id.cardHeroBand)
        tvHeroMeta = findViewById(R.id.tvHeroMeta)
        badgeHeroState = findViewById(R.id.badgeHeroState)
        btnHeroToggleConnect = findViewById(R.id.btnHeroToggleConnect)
        btnSyncFitness = findViewById(R.id.btnSyncFitness)
        tvFitnessStats = findViewById(R.id.tvFitnessStats)
        healthView = findViewById(R.id.tabHealth)
        tvMediaNow = findViewById(R.id.tvMediaNow)
        tvHomeWeather = findViewById(R.id.tvHomeWeather)
        btnQuickWeather = findViewById(R.id.btnQuickWeather)
        btnSyncTime = findViewById(R.id.btnSyncTime)
        btnRefreshBattery = findViewById(R.id.btnRefreshBattery)

        swEnableNotifs = findViewById(R.id.swEnableNotifs)
        swNotifScreenOff = findViewById(R.id.swNotifScreenOff)
        swNotifSchedule = findViewById(R.id.swNotifSchedule)
        btnNotifStart = findViewById(R.id.btnNotifStart)
        btnNotifEnd = findViewById(R.id.btnNotifEnd)
        chipNotifDays = listOf(
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifMon) to NotificationSchedule.DAY_MON,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifTue) to NotificationSchedule.DAY_TUE,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifWed) to NotificationSchedule.DAY_WED,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifThu) to NotificationSchedule.DAY_THU,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifFri) to NotificationSchedule.DAY_FRI,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifSat) to NotificationSchedule.DAY_SAT,
            findViewById<com.google.android.material.chip.Chip>(R.id.chipNotifSun) to NotificationSchedule.DAY_SUN,
        )
        tvNotifScheduleSummary = findViewById(R.id.tvNotifScheduleSummary)
        btnPickApps = findViewById(R.id.btnPickApps)
        btnBlockedKeywords = findViewById(R.id.btnBlockedKeywords)
        btnRefreshNotifIcons = findViewById(R.id.btnRefreshNotifIcons)
        btnTestNotif = findViewById(R.id.btnTestNotif)
        swEnableMusic = findViewById(R.id.swEnableMusic)
        swEnableCallMute = findViewById(R.id.swEnableCallMute)
        btnTestCallMute = findViewById(R.id.btnTestCallMute)
        swEnableCalls = findViewById(R.id.swEnableCalls)
        swEnableMapsNav = findViewById(R.id.swEnableMapsNav)
        boxMapsNavOptions = findViewById(R.id.boxMapsNavOptions)
        swMapsNavScreenOff = findViewById(R.id.swMapsNavScreenOff)
        btnTestMapsNav = findViewById(R.id.btnTestMapsNav)
        btnMapsProtocolLab = findViewById(R.id.btnMapsProtocolLab)
        swEnablePcBridge = findViewById(R.id.swEnablePcBridge)
        swEnablePcNotifications = findViewById(R.id.swEnablePcNotifications)
        boxPcBridgeOptions = findViewById(R.id.boxPcBridgeOptions)
        chipGroupPcMode = findViewById(R.id.chipGroupPcMode)
        chipPcModeAuto = findViewById(R.id.chipPcModeAuto)
        chipPcModeMic = findViewById(R.id.chipPcModeMic)
        chipPcModeMedia = findViewById(R.id.chipPcModeMedia)
        etPcHost = findViewById(R.id.etPcHost)
        etPcPin = findViewById(R.id.etPcPin)
        btnDownloadPcBridge = findViewById(R.id.btnDownloadPcBridge)
        btnSharePcBridge = findViewById(R.id.btnSharePcBridge)
        btnScanPcQr = findViewById(R.id.btnScanPcQr)
        btnDiscoverPc = findViewById(R.id.btnDiscoverPc)
        btnTestPc = findViewById(R.id.btnTestPc)
        tvPcBridgeStatus = findViewById(R.id.tvPcBridgeStatus)
        swEnableWeather = findViewById(R.id.swEnableWeather)
        swWeatherAutoLocation = findViewById(R.id.swWeatherAutoLocation)
        etWeatherCity = findViewById(R.id.etWeatherCity)
        btnSearchCity = findViewById(R.id.btnSearchCity)
        chipGroupWeatherModel = findViewById(R.id.chipGroupWeatherModel)
        chipWeatherModelAuto = findViewById(R.id.chipWeatherModelAuto)
        chipWeatherModelEcmwf = findViewById(R.id.chipWeatherModelEcmwf)
        chipWeatherModelIcon = findViewById(R.id.chipWeatherModelIcon)
        chipWeatherModelGfs = findViewById(R.id.chipWeatherModelGfs)
        chipWeatherModelGem = findViewById(R.id.chipWeatherModelGem)
        tvWeatherModelHint = findViewById(R.id.tvWeatherModelHint)
        tvWeatherSummary = findViewById(R.id.tvWeatherSummary)
        btnSendWeatherNow = findViewById(R.id.btnSendWeatherNow)
        swEnableCalendar = findViewById(R.id.swEnableCalendar)
        swCalendarSchedule = findViewById(R.id.swCalendarSchedule)
        btnCalendarSlot1 = findViewById(R.id.btnCalendarSlot1)
        btnCalendarSlot2 = findViewById(R.id.btnCalendarSlot2)
        tvCalendarSummary = findViewById(R.id.tvCalendarSummary)
        btnSyncCalendarNow = findViewById(R.id.btnSyncCalendarNow)
        btnAddAlarm = findViewById(R.id.btnAddAlarm)
        btnRefreshAlarms = findViewById(R.id.btnRefreshAlarms)
        containerAlarms = findViewById(R.id.containerAlarms)
        btnRefreshBandSettings = findViewById(R.id.btnRefreshBandSettings)
        tvBandMenuSummary = findViewById(R.id.tvBandMenuSummary)
        btnEditBandMenu = findViewById(R.id.btnEditBandMenu)
        tvBandWristSummary = findViewById(R.id.tvBandWristSummary)
        btnEditBandWrist = findViewById(R.id.btnEditBandWrist)
        swBandDndSync = findViewById(R.id.swBandDndSync)
        tvBandDndSyncHint = findViewById(R.id.tvBandDndSyncHint)
        btnGrantDndPolicy = findViewById(R.id.btnGrantDndPolicy)
        swBandNotifyOnlyWear = findViewById(R.id.swBandNotifyOnlyWear)
        tvBandNotifyOnlyWearHint = findViewById(R.id.tvBandNotifyOnlyWearHint)
        swBandCameraRemote = findViewById(R.id.swBandCameraRemote)
        tvBandCameraHint = findViewById(R.id.tvBandCameraHint)
        btnPairCameraHid = findViewById(R.id.btnPairCameraHid)
        tvBandStepsGoalSummary = findViewById(R.id.tvBandStepsGoalSummary)
        btnEditBandStepsGoal = findViewById(R.id.btnEditBandStepsGoal)
        tvBandHrSummary = findViewById(R.id.tvBandHrSummary)
        btnEditBandHr = findViewById(R.id.btnEditBandHr)
        tvBandSpo2Summary = findViewById(R.id.tvBandSpo2Summary)
        btnEditBandSpo2 = findViewById(R.id.btnEditBandSpo2)
        swBandStress = findViewById(R.id.swBandStress)
        swBandStanding = findViewById(R.id.swBandStanding)
        btnBandMaxBattery = findViewById(R.id.btnBandMaxBattery)

        btnOpenStudio = findViewById(R.id.btnOpenStudio)
        btnManageTotp = findViewById(R.id.btnManageTotp)
        tvTotpSummary = findViewById(R.id.tvTotpSummary)
        btnPickBin = findViewById(R.id.btnPickBin)
        tvBinInfo = findViewById(R.id.tvBinInfo)
        etFaceId = findViewById(R.id.etFaceId)
        btnRandomId = findViewById(R.id.btnRandomId)
        cbPatchId = findViewById(R.id.cbPatchId)
        btnUpload = findViewById(R.id.btnUpload)
        progressUpload = findViewById(R.id.progressUpload)
        tvProgress = findViewById(R.id.tvProgress)
        btnRefreshFaces = findViewById(R.id.btnRefreshFaces)
        containerFaces = findViewById(R.id.containerFaces)

        etMac = findViewById(R.id.etMac)
        btnScan = findViewById(R.id.btnScan)
        etAuthKey = findViewById(R.id.etAuthKey)
        btnSaveCredentials = findViewById(R.id.btnSaveCredentials)
        btnAuthKeyGuide = findViewById(R.id.btnAuthKeyGuide)
        swBackground = findViewById(R.id.swBackground)
        btnCompanionAssociate = findViewById(R.id.btnCompanionAssociate)
        btnOpenOnboarding = findViewById(R.id.btnOpenOnboarding)
        btnExportBackup = findViewById(R.id.btnExportBackup)
        btnImportBackup = findViewById(R.id.btnImportBackup)
        tvDownloadsKicker = findViewById(R.id.tvDownloadsKicker)
        btnOpenObtainium = findViewById(R.id.btnOpenObtainium)
        btnSettingsDownloadPcBridge = findViewById(R.id.btnSettingsDownloadPcBridge)
        btnSettingsSharePcBridge = findViewById(R.id.btnSettingsSharePcBridge)
        btnOpenGithubReleases = findViewById(R.id.btnOpenGithubReleases)
        tvNotifPermStatus = findViewById(R.id.tvNotifPermStatus)
        val appVer = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty()
        if (appVer.isNotBlank()) {
            tvDownloadsKicker.text = "DOWNLOADS & UPDATES · v$appVer"
        }
        btnOpenNotifSettings = findViewById(R.id.btnOpenNotifSettings)
        btnCallPerms = findViewById(R.id.btnCallPerms)
        tvLog = findViewById(R.id.tvLog)
        scrollLog = findViewById(R.id.scrollLog)
        btnCopyLog = findViewById(R.id.btnCopyLog)
        btnClearLog = findViewById(R.id.btnClearLog)
    }

    private fun setupTabs() {
        val tabs = listOf(
            "Home" to R.drawable.ic_stat_band,
            "Health" to R.drawable.ic_ui_pulse,
            "Features" to R.drawable.ic_ui_sliders,
            "Faces" to R.drawable.ic_ui_studio,
            "Settings" to R.drawable.ic_ui_settings,
        )
        tabs.forEach { (title, iconRes) ->
            tabLayout.addTab(tabLayout.newTab().setText(title).setIcon(iconRes))
        }
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                tabViews.forEachIndexed { idx, v -> v.visibility = if (idx == tab.position) View.VISIBLE else View.GONE }
                if (tabViews[tab.position] === healthView) healthView.reload()
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private fun hydrateSavedPrefs() {
        if (etMac.text.isNullOrBlank()) etMac.setText(prefs.mac)
        if (etAuthKey.text.isNullOrBlank()) etAuthKey.setText(prefs.authKey)
        swBackground.isChecked = prefs.backgroundServiceEnabled
        swEnableNotifs.isChecked = prefs.notificationsEnabled
        swNotifScreenOff.isChecked = prefs.notifOnlyWhenScreenOff
        swNotifSchedule.isChecked = prefs.notifScheduleEnabled
        hydratingNotifDays = true
        val notifMask = prefs.notifDaysMask
        chipNotifDays.forEach { (chip, bit) ->
            chip.isChecked = (notifMask and bit) != 0
        }
        hydratingNotifDays = false
        swEnableCalls.isChecked = prefs.callsEnabled
        swEnableMusic.isChecked = prefs.musicEnabled
        swEnableCallMute.isChecked = prefs.callMuteEnabled
        swEnableMapsNav.isChecked = prefs.mapsNavigationEnabled
        swMapsNavScreenOff.isChecked = prefs.mapsNavOnlyScreenOff
        boxMapsNavOptions.visibility = if (prefs.mapsNavigationEnabled) View.VISIBLE else View.GONE
        swEnablePcBridge.isChecked = prefs.pcBridgeEnabled
        swEnablePcNotifications.isChecked = prefs.pcNotificationsEnabled
        boxPcBridgeOptions.visibility = if (prefs.pcBridgeEnabled) View.VISIBLE else View.GONE
        if (etPcHost.text.isNullOrBlank()) {
            val h = prefs.pcBridgeHost
            if (h.isNotBlank()) {
                val p = prefs.pcBridgePort
                etPcHost.setText(if (p != com.pimentel.band9uploader.features.PcBridgeClient.DEFAULT_PORT) "$h:$p" else h)
            }
        }
        if (etPcPin.text.isNullOrBlank()) etPcPin.setText(prefs.pcBridgePin)
        if (prefs.pcBridgeMac.isNotBlank()) {
            val pcNm = prefs.pcBridgeName.ifBlank { prefs.pcBridgeHost }
            tvPcBridgeStatus.text = "Paired: $pcNm · MAC ${prefs.pcBridgeMac} (automatic IP rediscovery on)"
        }
        when (com.pimentel.band9uploader.features.PcBridgeClient.Mode.fromPref(prefs.pcBridgeMode)) {
            com.pimentel.band9uploader.features.PcBridgeClient.Mode.AUTO -> chipPcModeAuto.isChecked = true
            com.pimentel.band9uploader.features.PcBridgeClient.Mode.PC_MIC -> chipPcModeMic.isChecked = true
            com.pimentel.band9uploader.features.PcBridgeClient.Mode.PC_MEDIA -> chipPcModeMedia.isChecked = true
        }
        swEnableWeather.isChecked = prefs.weatherEnabled
        swWeatherAutoLocation.isChecked = prefs.weatherAutoLocation
        val weatherModel = WeatherClient.WeatherModel.fromPref(prefs.weatherModel)
        when (weatherModel) {
            WeatherClient.WeatherModel.BEST_MATCH -> chipWeatherModelAuto.isChecked = true
            WeatherClient.WeatherModel.ECMWF_IFS -> chipWeatherModelEcmwf.isChecked = true
            WeatherClient.WeatherModel.DWD_ICON -> chipWeatherModelIcon.isChecked = true
            WeatherClient.WeatherModel.NOAA_GFS -> chipWeatherModelGfs.isChecked = true
            WeatherClient.WeatherModel.GEM_GLOBAL -> chipWeatherModelGem.isChecked = true
        }
        tvWeatherModelHint.text = weatherModel.description
        if (etWeatherCity.text.isNullOrBlank()) etWeatherCity.setText(prefs.weatherCity)
        swEnableCalendar.isChecked = prefs.calendarEnabled
        swCalendarSchedule.isChecked = prefs.calendarScheduleEnabled
        updatePickAppsLabel()
        updateNotifScheduleLabel()
        updateWeatherLabel()
        updateCalendarLabel()
    }

    private fun setupListeners() {
        // Tab 0 — Home
        btnHeroToggleConnect.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val st = svc.connectionState
            if (st == Band9BleClient.State.DISCONNECTED || st == Band9BleClient.State.WAITING_RECONNECT) {
                if (!ensureBlePermissions()) return@setOnClickListener
                val mac = prefs.mac
                val key = prefs.authKey
                if (!BluetoothAdapter.checkBluetoothAddress(mac) || runCatching { XiaomiCrypto.parseAuthKey(key) }.isFailure) {
                    toast("Set the MAC and Auth Key in the Settings tab (or in the setup wizard).")
                    tabLayout.getTabAt(SETTINGS_TAB)?.select()
                    return@setOnClickListener
                }
                svc.startForegroundAndConnect(mac, key)
            } else {
                svc.disconnectAndStopForeground()
            }
        }

        btnSyncFitness.setOnClickListener {
            service?.bleClient?.requestBasicFitness()
            service?.bleClient?.syncHealthHistory()
        }
        healthView.workoutGpsSwitch.isChecked = prefs.workoutGpsEnabled
        healthView.workoutGpsSwitch.setOnCheckedChangeListener { _, checked -> onWorkoutGpsToggled(checked) }
        healthView.onSaveRoute = { fileName, gpx ->
            pendingGpx = gpx
            gpxLauncher.launch(fileName)
        }
        healthView.healthConnectSwitch.isChecked = prefs.healthConnectEnabled
        healthView.healthConnectSwitch.setOnCheckedChangeListener { _, checked -> onHealthConnectToggled(checked) }
        showHealthPrivacyIfAsked(intent)
        healthView.syncButton.setOnClickListener { service?.bleClient?.syncHealthHistory() }
        btnSyncTime.setOnClickListener { service?.bleClient?.syncTime() }
        btnQuickWeather.setOnClickListener { service?.refreshWeatherNow(forceNetwork = true) }
        btnRefreshBattery.setOnClickListener { service?.bleClient?.requestBatteryAndInfo() }

        // Tab 1 — Features
        swEnableNotifs.setOnCheckedChangeListener { _, checked ->
            prefs.notificationsEnabled = checked
            updateNotifScheduleLabel()
        }
        swNotifScreenOff.setOnCheckedChangeListener { _, checked ->
            prefs.notifOnlyWhenScreenOff = checked
        }
        swNotifSchedule.setOnCheckedChangeListener { _, checked ->
            prefs.notifScheduleEnabled = checked
            updateNotifScheduleLabel()
        }
        btnNotifStart.setOnClickListener { pickNotifWindowTime(isStart = true) }
        btnNotifEnd.setOnClickListener { pickNotifWindowTime(isStart = false) }
        chipNotifDays.forEach { (chip, bit) ->
            chip.setOnCheckedChangeListener { _, checked ->
                if (hydratingNotifDays) return@setOnCheckedChangeListener
                prefs.notifDaysMask = if (checked) {
                    prefs.notifDaysMask or bit
                } else {
                    prefs.notifDaysMask and bit.inv()
                }
                updateNotifScheduleLabel()
            }
        }
        swEnableCalls.setOnCheckedChangeListener { _, checked ->
            prefs.callsEnabled = checked
            if (checked) requestCallPermissions()
            service?.refreshPermissionsDependentBridges()
        }
        swEnableMusic.setOnCheckedChangeListener { _, checked ->
            prefs.musicEnabled = checked
            service?.refreshPermissionsDependentBridges()
        }
        swEnableCallMute.setOnCheckedChangeListener { _, checked ->
            prefs.callMuteEnabled = checked
            service?.refreshPermissionsDependentBridges()
            if (checked) {
                Band9NotificationListener.instance?.rescanActiveVoipCalls()
            } else {
                service?.onVoipCallStateChanged(null)
            }
        }
        btnTestCallMute.setOnClickListener {
            val svc = service
            if (svc == null) {
                toast("Service is still starting...")
                return@setOnClickListener
            }
            toast(svc.testMicrophoneMuteCapability())
        }
        swEnableMapsNav.setOnCheckedChangeListener { _, checked ->
            prefs.mapsNavigationEnabled = checked
            boxMapsNavOptions.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked && !Band9NotificationListener.isEnabled(this)) {
                toast("Allow 'Notification access' in the Settings tab to receive Google Maps turns.")
            } else if (!checked) {
                service?.dismissNavigationOnWatch()
            }
        }
        swMapsNavScreenOff.setOnCheckedChangeListener { _, checked ->
            prefs.mapsNavOnlyScreenOff = checked
        }
        btnTestMapsNav.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            if (!svc.bleClient.isAuthenticated) {
                toast("Connect to the Band 9 Active first.")
                return@setOnClickListener
            }
            val wasOff = !prefs.mapsNavigationEnabled
            if (wasOff) prefs.mapsNavigationEnabled = true
            svc.forwardNavigationAlert(
                title = "👉 200 m · Turn right",
                body = "Main Street\n12 min · 4.2 km · 14:35",
                whenMs = System.currentTimeMillis(),
            )
            if (wasOff) prefs.mapsNavigationEnabled = false
            toast("Navigation alert sent to the Band 9 Active ✓")
        }
        val openLab = {
            val svc = service
            if (svc == null || !svc.bleClient.isAuthenticated) {
                toast("Connect to the Band 9 Active first.")
            } else {
                ChronoDialogs.showProtocolLabDialog(
                    context = this,
                    onTestFocusV1 = {
                        svc.bleClient.sendFocusNotificationProbe(v2 = false)
                        toast("Focus v1 sent! Check the band screen and the BLE log.")
                    },
                    onTestFocusV2 = {
                        svc.bleClient.sendFocusNotificationProbe(v2 = true)
                        toast("Focus v2 sent! Check the band screen and the BLE log.")
                    },
                    onTestPhoneAlarm = {
                        svc.bleClient.sendPhoneAlarmProbe()
                        toast("Phone alarm test sent!")
                    },
                    onRunReadOnlyProbes = {
                        svc.bleClient.runProtocolCapabilityProbe()
                        tabLayout.getTabAt(SETTINGS_TAB)?.select()
                        toast("Probing 14 firmware features... wait ~4s, then copy the BLE log.")
                    },
                )
            }
        }
        btnMapsProtocolLab.setOnClickListener { openLab() }
        findViewById<MaterialButton>(R.id.btnProtocolLab).setOnClickListener { openLab() }
        swEnableWeather.setOnCheckedChangeListener { _, checked -> prefs.weatherEnabled = checked }
        swWeatherAutoLocation.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                if (!hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
                } else {
                    prefs.weatherAutoLocation = true
                    prefs.weatherEnabled = true
                    swEnableWeather.isChecked = true
                    service?.refreshWeatherNow(forceNetwork = true)
                    refreshAllUi()
                }
            } else {
                prefs.weatherAutoLocation = false
                refreshAllUi()
            }
        }
        chipGroupWeatherModel.setOnCheckedStateChangeListener { _, checkedIds ->
            val model = when (checkedIds.firstOrNull()) {
                R.id.chipWeatherModelEcmwf -> WeatherClient.WeatherModel.ECMWF_IFS
                R.id.chipWeatherModelIcon -> WeatherClient.WeatherModel.DWD_ICON
                R.id.chipWeatherModelGfs -> WeatherClient.WeatherModel.NOAA_GFS
                R.id.chipWeatherModelGem -> WeatherClient.WeatherModel.GEM_GLOBAL
                else -> WeatherClient.WeatherModel.BEST_MATCH
            }
            tvWeatherModelHint.text = model.description
            if (prefs.weatherModel != model.apiParam) {
                prefs.weatherModel = model.apiParam
                if (prefs.hasWeatherCity() || prefs.weatherAutoLocation) {
                    service?.refreshWeatherNow(forceNetwork = true)
                    toast("Model ${model.label} — updating weather...")
                } else {
                    toast("Model ${model.label} saved ✓")
                }
            }
        }

        btnPickApps.setOnClickListener {
            AppPickerDialog.show(this, prefs) { updatePickAppsLabel() }
        }

        btnBlockedKeywords.setOnClickListener {
            ChronoDialogs.showKeywordFilter(this, prefs.blockedKeywords) { saved ->
                prefs.blockedKeywords = saved
                updatePickAppsLabel()
                toast("${saved.size} blocked words saved ✓")
            }
        }

        btnRefreshNotifIcons.setOnClickListener {
            val nextEpoch = prefs.iconCacheEpoch + 1
            prefs.iconCacheEpoch = nextEpoch
            service?.bleClient?.resetIconCacheEpoch(nextEpoch)
            toast("Icon cache reset (cycle #$nextEpoch) ✓ — each app will resend a clean icon with its next notification.")
        }

        btnTestNotif.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            if (!svc.bleClient.isAuthenticated) {
                toast("Connect to the Band 9 Active first.")
                return@setOnClickListener
            }
            svc.bleClient.sendNotification(
                uid = 9991,
                packageName = packageName,
                appName = "Band 9 Companion",
                title = "Notification Test",
                text = "If you can read this on your wrist, the filter is working!",
                whenMs = System.currentTimeMillis(),
                key = null,
            )
        }

        btnSearchCity.setOnClickListener { searchWeatherCity() }

        fun savePcBridgeFields() {
            val rawHost = etPcHost.text?.toString()?.trim().orEmpty()
            val (h, p) = com.pimentel.band9uploader.features.PcBridgeClient.parseHostAndPort(rawHost)
            prefs.pcBridgeHost = h
            prefs.pcBridgePort = p
            prefs.pcBridgePin = etPcPin.text?.toString()?.trim().orEmpty()
        }
        val pcFieldWatcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) { savePcBridgeFields() }
        }
        etPcHost.addTextChangedListener(pcFieldWatcher)
        etPcPin.addTextChangedListener(pcFieldWatcher)
        swEnablePcBridge.setOnCheckedChangeListener { _, checked ->
            prefs.pcBridgeEnabled = checked
            boxPcBridgeOptions.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked) savePcBridgeFields()
            service?.onPcBridgeToggled(checked)
            com.pimentel.band9uploader.service.PcBridgeTileService.requestSync(this)
        }
        swEnablePcNotifications.setOnCheckedChangeListener { _, checked ->
            prefs.pcNotificationsEnabled = checked
            service?.onPcNotificationsToggled(checked)
        }
        chipGroupPcMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val mode = when (checkedIds.firstOrNull()) {
                R.id.chipPcModeMic -> com.pimentel.band9uploader.features.PcBridgeClient.Mode.PC_MIC
                R.id.chipPcModeMedia -> com.pimentel.band9uploader.features.PcBridgeClient.Mode.PC_MEDIA
                else -> com.pimentel.band9uploader.features.PcBridgeClient.Mode.AUTO
            }
            prefs.pcBridgeMode = mode.prefValue
            com.pimentel.band9uploader.service.PcBridgeTileService.requestSync(this)
        }
        btnDownloadPcBridge.setOnClickListener {
            triggerPcBridgeDownload(actionShare = false, triggerButton = btnDownloadPcBridge)
        }
        btnSharePcBridge.setOnClickListener {
            triggerPcBridgeDownload(actionShare = true, triggerButton = btnSharePcBridge)
        }
        btnScanPcQr.setOnClickListener {
            scanPcQrLauncher.launch(Intent(this, QrScannerActivity::class.java))
        }
        btnDiscoverPc.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            btnDiscoverPc.isEnabled = false
            tvPcBridgeStatus.text = "Looking for Band 9 PC Bridge on the local Wi-Fi network..."
            svc.discoverPcBridgeOnLan { list ->
                btnDiscoverPc.isEnabled = true
                val first = list.firstOrNull()
                if (first == null) {
                    tvPcBridgeStatus.text = "No PC found — open Band 9 PC Bridge on Windows and check that both are on the same Wi-Fi."
                    toast("No Band 9 PC Bridge found on the LAN.")
                } else {
                    val hostStr = if (first.port != com.pimentel.band9uploader.features.PcBridgeClient.DEFAULT_PORT) {
                        "${first.ip}:${first.port}"
                    } else {
                        first.ip
                    }
                    etPcHost.setText(hostStr)
                    prefs.pcBridgeHost = first.ip
                    prefs.pcBridgePort = first.port
                    prefs.pcBridgeName = first.host
                    if (first.mac.isNotBlank()) prefs.pcBridgeMac = first.mac
                    com.pimentel.band9uploader.service.PcBridgeTileService.requestSync(this)
                    val macHint = if (first.mac.isNotBlank()) " · MAC ${first.mac}" else ""
                    tvPcBridgeStatus.text = "PC found: ${first.host} (${first.ip}:${first.port}$macHint) ✓ — enter the PIN or scan the QR code."
                    toast("PC ${first.host} found (${first.ip}) ✓")
                }
            }
        }
        btnTestPc.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            savePcBridgeFields()
            val h = prefs.pcBridgeHost
            val p = prefs.pcBridgePort
            val pin = prefs.pcBridgePin
            if (h.isBlank() || pin.isBlank()) {
                toast("Enter the PC's IP (or use Find PC) and the PIN from the tray.")
                return@setOnClickListener
            }
            btnTestPc.isEnabled = false
            tvPcBridgeStatus.text = "Connecting to $h:$p..."
            svc.testPcBridgeConnection(h, p, pin, toggleMic = true) { res ->
                btnTestPc.isEnabled = true
                when (res) {
                    is com.pimentel.band9uploader.features.PcBridgeClient.Result.Ok -> {
                        val st = res.value
                        val micTxt = if (st.effectiveMuted) "MIC MUTED" else "MIC LIVE"
                        val srcTxt = when {
                            st.activeApp.isNotBlank() -> "${st.activeApp} (${st.activeMicCount}/${st.totalMicCount} mic active)"
                            st.teamsInMeeting -> "Teams API"
                            else -> "Windows WASAPI (${st.totalMicCount} mics)"
                        }
                        tvPcBridgeStatus.text = "Connected to ${st.host} ✓ · $micTxt · Vol ${st.volumePercent}% ($srcTxt)"
                        toast("${st.host}: $micTxt · $srcTxt ✓")
                    }
                    is com.pimentel.band9uploader.features.PcBridgeClient.Result.Error -> {
                        tvPcBridgeStatus.text = res.reason
                        toast(res.reason)
                    }
                }
            }
        }
        btnSendWeatherNow.setOnClickListener { service?.refreshWeatherNow(forceNetwork = true) }

        swEnableCalendar.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                if (!hasPerm(Manifest.permission.READ_CALENDAR)) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR))
                } else {
                    prefs.calendarEnabled = true
                    service?.refreshPermissionsDependentBridges()
                    service?.syncCalendarNow(force = true)
                    refreshAllUi()
                }
            } else {
                prefs.calendarEnabled = false
                service?.refreshPermissionsDependentBridges()
                service?.syncCalendarNow(force = true)
                refreshAllUi()
            }
        }
        swCalendarSchedule.setOnCheckedChangeListener { _, checked ->
            prefs.calendarScheduleEnabled = checked
            service?.refreshPermissionsDependentBridges()
            updateCalendarLabel()
        }
        btnCalendarSlot1.setOnClickListener { pickCalendarSlotTime(slot = 1) }
        btnCalendarSlot2.setOnClickListener { pickCalendarSlotTime(slot = 2) }
        btnSyncCalendarNow.setOnClickListener {
            if (!hasPerm(Manifest.permission.READ_CALENDAR)) {
                permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR))
            } else {
                prefs.calendarEnabled = true
                swEnableCalendar.isChecked = true
                service?.syncCalendarNow(force = true)
            }
        }

        btnAddAlarm.setOnClickListener { showAddAlarmDialog() }
        btnRefreshAlarms.setOnClickListener { service?.bleClient?.requestAlarms() }

        // Native Band Settings & Sensors
        btnRefreshBandSettings.setOnClickListener {
            service?.bleClient?.requestBandSettings()
            toast("Reading the band's native settings...")
        }
        btnEditBandMenu.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val items = svc.displayItems
            if (items.isEmpty()) {
                svc.bleClient.requestBandSettings()
                toast("Loading the band's app list... try again in 1 second.")
                return@setOnClickListener
            }
            com.pimentel.band9uploader.features.BandSettingsDialogs.showDisplayItemsEditor(this, items) { updated ->
                svc.bleClient.setDisplayItems(updated)
                toast("Band menu updated ✓")
            }
        }
        btnEditBandWrist.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val cur = svc.wristScreenConfig ?: XiaomiProto.WristScreenConfig()
            com.pimentel.band9uploader.features.BandSettingsDialogs.showWristScreenDialog(this, cur) { updated ->
                svc.bleClient.setWristScreen(updated)
                toast("Raise to wake saved on the band ✓")
            }
        }
        swBandDndSync.setOnCheckedChangeListener { _, checked ->
            if (hydratingBandSwitches) return@setOnCheckedChangeListener
            val svc = service
            if (svc != null) {
                svc.setDndSyncPreference(checked)
            } else {
                prefs.dndSyncEnabled = checked
            }
            renderBandNativeSettings(service)
        }
        btnGrantDndPolicy.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } catch (_: Exception) {
                toast("Open Settings > Do Not Disturb access and allow Band 9 Companion.")
            }
        }
        swBandNotifyOnlyWear.setOnCheckedChangeListener { _, checked ->
            if (hydratingBandSwitches) return@setOnCheckedChangeListener
            val svc = service
            if (svc != null) {
                svc.setNotifyOnlyWhenWornPreference(checked)
            } else {
                prefs.notifyOnlyWhenWorn = checked
            }
            renderBandNativeSettings(service)
        }
        swBandCameraRemote.setOnCheckedChangeListener { _, checked ->
            if (hydratingBandSwitches) return@setOnCheckedChangeListener
            service?.bleClient?.setCameraRemote(checked)
        }
        btnPairCameraHid.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val started = svc.bleClient.requestBluetoothBondForHid()
            toast(if (started) "Requesting Bluetooth HID pairing..." else "Connect to the band first.")
        }
        btnEditBandStepsGoal.setOnClickListener {
            com.pimentel.band9uploader.features.BandSettingsDialogs.showStepsGoalDialog(this, prefs.dailyStepsGoal) { goal ->
                prefs.dailyStepsGoal = goal
                tvBandStepsGoalSummary.text = com.pimentel.band9uploader.features.BandSettingsDialogs.formatStepsGoalSummary(goal)
                val svc = service
                if (svc != null && svc.bleClient.isAuthenticated) {
                    svc.bleClient.setStepsGoal(goal)
                    toast("Goal of $goal steps synced to the band and Studio ✓")
                } else {
                    toast("Goal of $goal steps saved for Studio (connect to sync it to the band).")
                }
            }
        }
        btnEditBandHr.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val cur = svc.heartRateConfig ?: XiaomiProto.HeartRateConfig()
            com.pimentel.band9uploader.features.BandSettingsDialogs.showHeartRatePicker(this, cur) { updated ->
                svc.bleClient.setHeartRateConfig(updated)
                toast("Heart rate monitoring updated ✓")
            }
        }
        btnEditBandSpo2.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val cur = svc.spo2Config ?: XiaomiProto.Spo2Config()
            com.pimentel.band9uploader.features.BandSettingsDialogs.showSpo2Picker(this, cur) { updated ->
                svc.bleClient.setSpo2Config(updated)
                toast("SpO2 monitoring updated ✓")
            }
        }
        swBandStress.setOnCheckedChangeListener { _, checked ->
            if (hydratingBandSwitches) return@setOnCheckedChangeListener
            val svc = service ?: return@setOnCheckedChangeListener
            val cur = svc.stressConfig ?: XiaomiProto.StressConfig()
            svc.bleClient.setStressConfig(cur.copy(enabled = checked))
        }
        swBandStanding.setOnCheckedChangeListener { _, checked ->
            if (hydratingBandSwitches) return@setOnCheckedChangeListener
            val svc = service ?: return@setOnCheckedChangeListener
            val cur = svc.standingReminderConfig ?: XiaomiProto.StandingReminderConfig()
            svc.bleClient.setStandingReminderConfig(cur.copy(enabled = checked))
        }
        btnBandMaxBattery.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            svc.bleClient.applyBandMaxBatterySensors(
                baseHr = svc.heartRateConfig,
                baseSpo2 = svc.spo2Config,
                baseStress = svc.stressConfig,
                baseStanding = svc.standingReminderConfig,
            )
            toast("Continuous sensors turned off — manual measurement still works ✓")
        }

        // Tab 2 — Watchfaces
        btnOpenStudio.setOnClickListener {
            startActivity(Intent(this, WatchfaceStudioActivity::class.java))
        }
        fun refreshTotpCard(count: Int = com.pimentel.band9uploader.features.TotpVault.loadAccounts(this).size) {
            btnManageTotp.text = if (count > 0) {
                "Manage Accounts ($count/8) & Install 2FA"
            } else {
                "Set Up Accounts & Install 2FA"
            }
        }
        refreshTotpCard()
        btnManageTotp.setOnClickListener {
            com.pimentel.band9uploader.features.TotpManagerDialog.show(
                context = this,
                onAccountsChanged = { count -> refreshTotpCard(count) },
                onRequestQrScan = { onScanned ->
                    pendingTotpQrCallback = onScanned
                    val intent = Intent(this, QrScannerActivity::class.java).putExtra(
                        QrScannerActivity.EXTRA_PROMPT,
                        "Point at the 2FA QR code (Google, GitHub, otpauth:// or Google Authenticator export)",
                    )
                    scanTotpQrLauncher.launch(intent)
                },
                onInstallToBand = { accounts, lockSettings ->
                    val svc = service
                    if (svc == null || !svc.bleClient.isAuthenticated) {
                        toast("Connect to the Band 9 Active first.")
                        return@show
                    }
                    btnManageTotp.isEnabled = false
                    val pinTag = if (lockSettings.isPinEnabled) " · PIN PBKDF2" else ""
                    tvProgress.text = "Syncing RTC and building 2FA CRT (${accounts.size} account(s)$pinTag)..."
                    progressUpload.progress = 5
                    // Sync exact phone time & timezone to Band RTC first so TOTP windows align to the second!
                    svc.bleClient.syncTime()
                    bgExecutor.execute {
                        try {
                            val bin = com.pimentel.band9uploader.n69.TotpAppBuilder.buildBinary(
                                context = applicationContext,
                                accounts = accounts,
                                lockSettings = lockSettings,
                            )
                            val fid = com.pimentel.band9uploader.n69.TotpAppBuilder.DEFAULT_FACE_ID.toString()
                            runOnUiThread {
                                tvProgress.text = "2FA CRT ready (${bin.size / 1024} KB, ID=$fid$pinTag). Sending over BLE..."
                                svc.bleClient.startWatchfaceUpload(fid, bin)
                                btnManageTotp.isEnabled = true
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                btnManageTotp.isEnabled = true
                                tvProgress.text = "Could not build 2FA: ${e.message}"
                                toast("2FA error: ${e.message}")
                            }
                        }
                    }
                },
            )
        }
        btnPickBin.setOnClickListener { pickFileLauncher.launch(arrayOf("*/*")) }
        btnRandomId.setOnClickListener {
            val used = service?.installedWatchfaces.orEmpty().mapNotNull { it.id.toIntOrNull() }.toSet()
            val avail = (80..99).filter { it !in used }
            val nextId = if (avail.isNotEmpty()) avail.random() else (80..99).random()
            etFaceId.setText(nextId.toString())
            cbPatchId.isChecked = true
        }
        btnUpload.setOnClickListener {
            val svc = service ?: return@setOnClickListener
            val wf = selectedWatchface ?: run {
                toast("Select a .bin file first.")
                return@setOnClickListener
            }
            val desiredId = etFaceId.text?.toString()?.trim()?.toLongOrNull() ?: wf.faceId
            val bytesToSend = if (cbPatchId.isChecked && wf.format == N69Watchface.Format.N69_CDAB3412) {
                val copy = wf.bytes.copyOf()
                if (desiredId in 10L..99L && com.pimentel.band9uploader.n69.Dial15LiveHook.patchDial15IdentityInPlace(copy, desiredId.toInt(), wf.fileName.removeSuffix(".bin"))) {
                    copy
                } else {
                    wf.withPatchedIdentity(desiredId)
                }
            } else {
                wf.bytes
            }
            svc.bleClient.startWatchfaceUpload(desiredId.toString(), bytesToSend)
        }
        btnRefreshFaces.setOnClickListener { service?.bleClient?.requestWatchfaceList() }

        // Tab 3 — Settings
        btnScan.setOnClickListener {
            if (!ensureBlePermissions()) return@setOnClickListener
            val svc = service ?: return@setOnClickListener
            scannedDevices.clear()
            showScanDialog()
            svc.bleClient.startScan(showAllBle = false)
        }

        btnSaveCredentials.setOnClickListener {
            val mac = etMac.text?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty()
            val key = etAuthKey.text?.toString()?.trim().orEmpty()
            if (!BluetoothAdapter.checkBluetoothAddress(mac)) {
                toast("Invalid MAC address.")
                return@setOnClickListener
            }
            if (runCatching { XiaomiCrypto.parseAuthKey(key) }.isFailure) {
                toast("The Auth Key must have 32 hex characters (with or without 0x).")
                return@setOnClickListener
            }
            prefs.mac = mac
            prefs.authKey = key
            toast("Credentials saved ✓")
            refreshAllUi()
        }

        btnAuthKeyGuide.setOnClickListener {
            ChronoDialogs.showAuthKeyGuide(this)
        }

        swBackground.setOnCheckedChangeListener { _, checked -> prefs.backgroundServiceEnabled = checked }

        btnCompanionAssociate.setOnClickListener {
            if (!ensureBlePermissions()) return@setOnClickListener
            associateCompanionWatch()
        }

        btnOpenOnboarding.setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }

        btnExportBackup.setOnClickListener {
            exportBackupLauncher.launch("band9-companion-backup.json")
        }
        btnImportBackup.setOnClickListener {
            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
        }

        btnOpenObtainium.setOnClickListener { openInObtainium() }
        btnSettingsDownloadPcBridge.setOnClickListener {
            triggerPcBridgeDownload(actionShare = false, triggerButton = btnSettingsDownloadPcBridge)
        }
        btnSettingsSharePcBridge.setOnClickListener {
            triggerPcBridgeDownload(actionShare = true, triggerButton = btnSettingsSharePcBridge)
        }
        btnOpenGithubReleases.setOnClickListener {
            openExternalUrl(ReleaseLinks.LATEST_RELEASE_PAGE_URL)
        }

        btnOpenNotifSettings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        btnCallPerms.setOnClickListener { requestCallPermissions() }

        btnCopyLog.setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("Band9 Companion Log", tvLog.text.toString()))
            toast("Log copied!")
        }
        btnClearLog.setOnClickListener {
            service?.clearLogs()
            tvLog.text = ""
        }
    }

    // =========================================================================
    // Dialogs — Weather, Alarms, BLE Scan
    // =========================================================================
    private fun searchWeatherCity() {
        val query = etWeatherCity.text?.toString()?.trim().orEmpty()
        if (query.length < 2) {
            toast("Enter the city name.")
            return
        }
        btnSearchCity.isEnabled = false
        bgExecutor.execute {
            try {
                val cities = WeatherClient.searchCities(query)
                runOnUiThread {
                    btnSearchCity.isEnabled = true
                    if (cities.isEmpty()) {
                        toast("No city found for '$query'.")
                        return@runOnUiThread
                    }
                    ChronoDialogs.showCityPicker(this, cities) { c ->
                        prefs.weatherCity = c.name
                        prefs.weatherLat = c.lat
                        prefs.weatherLon = c.lon
                        prefs.weatherEnabled = true
                        swEnableWeather.isChecked = true
                        etWeatherCity.setText(c.name)
                        updateWeatherLabel()
                        service?.refreshWeatherNow(forceNetwork = true)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    btnSearchCity.isEnabled = true
                    toast("Could not search for city: ${e.message}")
                }
            }
        }
    }

    private fun showAddAlarmDialog() {
        val svc = service ?: return
        if (!svc.bleClient.isAuthenticated) {
            toast("Connect to the Band 9 Active first.")
            return
        }
        ChronoDialogs.showTimePicker24h(
            activity = this,
            title = "Alarm time",
            hour = 7,
            minute = 0,
            tag = "add_alarm_time",
        ) { hour, minute ->
            ChronoDialogs.showAddAlarmDetails(this, hour, minute) { mode, weekDays, label, smart ->
                svc.bleClient.addAlarm(hour, minute, mode, weekDays, true, label, smart)
            }
        }
    }

    private fun sortedDevices(): List<Band9BleClient.DiscoveredDevice> =
        scannedDevices.values.sortedWith(
            compareByDescending<Band9BleClient.DiscoveredDevice> { it.isXiaomi }
                .thenByDescending { it.sourceTag == "Connected now" }
                .thenByDescending { it.sourceTag == "Paired in Android" }
                .thenByDescending { it.rssi }
        )

    private fun refreshScanDialogList() {
        devicePickerHandle?.updateDevices(sortedDevices())
    }

    private fun showScanDialog() {
        devicePickerHandle?.dismiss()
        devicePickerHandle = ChronoDialogs.showDevicePicker(
            context = this,
            initialDevices = sortedDevices(),
            onSelect = { chosen ->
                etMac.setText(chosen.address)
                prefs.mac = chosen.address
                service?.bleClient?.stopScan()
                refreshAllUi()
            },
            onRescan = { showAll ->
                scannedDevices.clear()
                service?.bleClient?.startScan(showAllBle = showAll)
            },
            onClose = { service?.bleClient?.stopScan() },
        )
    }

    // =========================================================================
    // Watchface File Loading, Companion & Permissions
    // =========================================================================
    private fun loadWatchfaceFromUri(uri: Uri) {
        try {
            val name = queryFileName(uri) ?: "watchface.bin"
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read the file.")
            val wf = N69Watchface.parse(name, bytes)
            selectedWatchface = wf
            val fmt = when (wf.format) {
                N69Watchface.Format.N69_CDAB3412 -> "Band 9 Active N69 (CD AB 34 12) ✓"
                N69Watchface.Format.V2_5AA53412 -> "Xiaomi V2 (5A A5 34 12) ⚠"
                N69Watchface.Format.UNKNOWN -> "Unknown format ⚠"
            }
            tvBinInfo.text = "$name (${bytes.size} bytes)\nFormat: $fmt\nInternal name: ${wf.embeddedName} · ID: ${wf.faceId}"
            etFaceId.setText(wf.faceId.toString())
            refreshAllUi()
        } catch (e: Exception) {
            toast("Could not open file: ${e.message}")
        }
    }

    private fun queryFileName(uri: Uri): String? {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) return c.getString(idx)
        }
        return uri.lastPathSegment
    }

    private fun ensureBlePermissions(): Boolean {
        val needed = mutableListOf<String>()
        if (!hasPerm(Manifest.permission.BLUETOOTH_SCAN)) needed.add(Manifest.permission.BLUETOOTH_SCAN)
        if (!hasPerm(Manifest.permission.BLUETOOTH_CONNECT)) needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (!hasPerm(Manifest.permission.POST_NOTIFICATIONS)) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
            return false
        }
        return true
    }

    private fun associateCompanionWatch() {
        val cdm = getSystemService(CompanionDeviceManager::class.java) ?: run {
            toast("CompanionDeviceManager is not available on this phone.")
            return
        }
        val savedMac = etMac.text?.toString()?.trim()?.uppercase(Locale.ROOT)
            ?.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }
            ?: prefs.mac.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }

        val svc = service
        val currentlyActive = svc != null && svc.connectionState != Band9BleClient.State.DISCONNECTED
        if (currentlyActive) {
            // A connected BLE peripheral stops advertising — temporarily release GATT so Android 16 sees the band!
            reconnectAfterCompanion = true
            svc?.bleClient?.disconnect()
            svc?.onLog("Companion OS: disconnecting BLE briefly (700ms) so the band advertises...")
            toast("Preparing the band for Companion association...")
            uiHandler.postDelayed({ launchCompanionAssociateRequest(cdm, savedMac, fallbackBroad = false) }, 700L)
        } else {
            reconnectAfterCompanion = false
            launchCompanionAssociateRequest(cdm, savedMac, fallbackBroad = false)
        }
    }

    private fun launchCompanionAssociateRequest(
        cdm: CompanionDeviceManager,
        targetMac: String?,
        fallbackBroad: Boolean,
    ) {
        val builder = AssociationRequest.Builder()
            .setDeviceProfile(AssociationRequest.DEVICE_PROFILE_WATCH)

        if (!fallbackBroad && !targetMac.isNullOrBlank()) {
            // Direct 1-tap match by exact saved Band 9 Active MAC (both BLE advertising & bonded BT)
            builder.addDeviceFilter(
                BluetoothLeDeviceFilter.Builder()
                    .setScanFilter(ScanFilter.Builder().setDeviceAddress(targetMac).build())
                    .build()
            )
            builder.addDeviceFilter(
                BluetoothDeviceFilter.Builder()
                    .setAddress(targetMac)
                    .build()
            )
            builder.setSingleDevice(true)
            service?.onLog("Opening direct Companion association for $targetMac...")
        } else {
            builder.addDeviceFilter(
                BluetoothLeDeviceFilter.Builder()
                    .setScanFilter(ScanFilter.Builder().setServiceUuid(ParcelUuid(Band9BleClient.SERVICE_UUID)).build())
                    .build()
            )
            builder.addDeviceFilter(BluetoothLeDeviceFilter.Builder().build())
            builder.addDeviceFilter(BluetoothDeviceFilter.Builder().build())
            service?.onLog("Opening native CompanionDeviceManager pairing (full list)...")
        }

        cdm.associate(
            builder.build(),
            mainExecutor,
            object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) {
                    companionLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }

                override fun onAssociationCreated(associationInfo: AssociationInfo) {
                    onCompanionAssociated(associationInfo)
                    restoreBleAfterCompanionIfNeeded()
                }

                override fun onFailure(error: CharSequence?) {
                    service?.onLog("Companion failed: $error")
                    if (!fallbackBroad && !targetMac.isNullOrBlank()) {
                        toast("Band not detected directly; opening the full list...")
                        launchCompanionAssociateRequest(cdm, targetMac = null, fallbackBroad = true)
                    } else {
                        toast("Companion: $error")
                        restoreBleAfterCompanionIfNeeded()
                    }
                }
            },
        )
    }

    private fun restoreBleAfterCompanionIfNeeded() {
        if (!reconnectAfterCompanion) return
        reconnectAfterCompanion = false
        val mac = prefs.mac
        val key = prefs.authKey
        if (BluetoothAdapter.checkBluetoothAddress(mac) && runCatching { XiaomiCrypto.parseAuthKey(key) }.isSuccess) {
            uiHandler.postDelayed({ service?.startForegroundAndConnect(mac, key) }, 400L)
        }
    }

    private fun onCompanionAssociated(info: AssociationInfo) {
        val mac = info.deviceMacAddress?.toString()?.uppercase(Locale.ROOT)
        if (!mac.isNullOrBlank()) {
            etMac.setText(mac)
            prefs.mac = mac
        }
        startObservingCompanionPresence(info)
        refreshCompanionStatus()
        refreshAllUi()
        toast("Band associated with Android Companion ✓")
    }

    private fun startObservingCompanionPresence(info: AssociationInfo) {
        val cdm = getSystemService(CompanionDeviceManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.startObservingDevicePresence(
                    ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build()
                )
            } else {
                val mac = info.deviceMacAddress?.toString() ?: return
                @Suppress("DEPRECATION")
                cdm.startObservingDevicePresence(mac)
            }
        } catch (e: Exception) {
            service?.onLog("Companion presence warning: ${e.message}")
        }
    }

    private fun refreshCompanionStatus() {
        val cdm = getSystemService(CompanionDeviceManager::class.java) ?: return
        val assocs = cdm.myAssociations
        if (assocs.isNotEmpty()) {
            val first = assocs.first()
            btnCompanionAssociate.text = "✓ Companion Watch active (${first.displayName ?: first.deviceMacAddress ?: "OK"})"
            startObservingCompanionPresence(first)
        } else {
            btnCompanionAssociate.text = "Associate Companion Watch (Android 16)"
        }
    }

    private fun requestCallPermissions() {
        val perms = listOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.ANSWER_PHONE_CALLS,
        )
        val missing = perms.filterNot { hasPerm(it) }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
        else toast("Call permissions already granted ✓")
    }

    private fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    // =========================================================================
    // UI Hydration
    // =========================================================================
    private fun setPill(tv: TextView, label: String, bgColor: Int, fgColor: Int) {
        tv.text = label
        tv.setTextColor(fgColor)
        tv.background = GradientDrawable().apply {
            cornerRadius = 24f
            setColor(bgColor)
        }
    }

    private fun refreshPermissionStatus() {
        val notifOk = Band9NotificationListener.isEnabled(this)
        val callOk = hasPerm(Manifest.permission.READ_PHONE_STATE)
        val btOk = hasPerm(Manifest.permission.BLUETOOTH_SCAN) && hasPerm(Manifest.permission.BLUETOOTH_CONNECT)
        tvNotifPermStatus.text = buildString {
            append(if (btOk) "✓ Bluetooth: ON\n" else "⚠ Bluetooth: PENDING\n")
            append(if (notifOk) "✓ Notification & Music access: ON\n" else "⚠ Notification & Music access: OFF\n")
            append(if (callOk) "✓ Calls: ON" else "○ Calls: optional")
        }
    }

    private fun handlePcBridgePairingUri(rawUri: String) {
        val parsed = com.pimentel.band9uploader.features.PcBridgeClient.parsePairingUri(rawUri)
        if (parsed == null) {
            toast("Invalid QR code. Scan the QR code shown at http://127.0.0.1:8942 on the PC.")
            return
        }
        prefs.pcBridgeEnabled = true
        prefs.pcBridgeHost = parsed.host
        prefs.pcBridgePort = parsed.port
        prefs.pcBridgePin = parsed.pin
        if (parsed.mac.isNotBlank()) prefs.pcBridgeMac = parsed.mac
        prefs.pcBridgeName = parsed.name

        swEnablePcBridge.isChecked = true
        boxPcBridgeOptions.visibility = View.VISIBLE
        etPcHost.setText(
            if (parsed.port != com.pimentel.band9uploader.features.PcBridgeClient.DEFAULT_PORT) {
                "${parsed.host}:${parsed.port}"
            } else {
                parsed.host
            }
        )
        etPcPin.setText(parsed.pin)
        val macHint = if (parsed.mac.isNotBlank()) " · MAC ${parsed.mac}" else ""
        tvPcBridgeStatus.text = "QR read: ${parsed.name} (${parsed.host}$macHint) — checking connection..."
        com.pimentel.band9uploader.service.PcBridgeTileService.requestSync(this)

        service?.testPcBridgeConnection(parsed.host, parsed.port, parsed.pin, toggleMic = false) { res ->
            when (res) {
                is com.pimentel.band9uploader.features.PcBridgeClient.Result.Ok -> {
                    val st = res.value
                    val micTxt = if (st.effectiveMuted) "MIC MUTED" else "MIC LIVE"
                    val macFinal = prefs.pcBridgeMac.ifBlank { st.mac }
                    tvPcBridgeStatus.text = "Paired with ${st.host} ✓ · $micTxt · Vol ${st.volumePercent}% · MAC $macFinal"
                    toast("PC ${st.host} paired ✓")
                }
                is com.pimentel.band9uploader.features.PcBridgeClient.Result.Error -> {
                    tvPcBridgeStatus.text = "QR saved, but the check failed: ${res.reason}"
                    toast(res.reason)
                }
            }
        }
    }

    private fun updatePickAppsLabel() {
        val allowed = prefs.allowedPackages
        val rules = prefs.getNotifAppSchedules()
        val customCount = allowed.count { rules[it]?.enabled == true }
        btnPickApps.text = if (customCount > 0) {
            "Allowed apps (${allowed.size} · $customCount with rules)"
        } else {
            "Allowed apps (${allowed.size})"
        }
        btnBlockedKeywords.text = "Blocked words (${prefs.blockedKeywords.size})"
    }

    private fun pickNotifWindowTime(isStart: Boolean) {
        val cur = if (isStart) prefs.notifStartMinutes else prefs.notifEndMinutes
        ChronoDialogs.showTimePicker24h(
            activity = this,
            title = if (isStart) "Notifications start" else "Notifications end",
            hour = cur / 60,
            minute = cur % 60,
            tag = if (isStart) "notif_start_time" else "notif_end_time",
        ) { hour, minute ->
            val mins = hour * 60 + minute
            if (isStart) prefs.notifStartMinutes = mins else prefs.notifEndMinutes = mins
            updateNotifScheduleLabel()
            toast("Notification hours updated to %02d:%02d ✓".format(Locale.US, hour, minute))
        }
    }

    private fun updateNotifScheduleLabel() {
        btnNotifStart.text = "Start: ${NotificationSchedule.formatMinutes(prefs.notifStartMinutes)}"
        btnNotifEnd.text = "End: ${NotificationSchedule.formatMinutes(prefs.notifEndMinutes)}"
        val schedActive = prefs.notificationsEnabled && prefs.notifScheduleEnabled
        swNotifScreenOff.isEnabled = prefs.notificationsEnabled
        swNotifSchedule.isEnabled = prefs.notificationsEnabled
        btnNotifStart.isEnabled = schedActive
        btnNotifEnd.isEnabled = schedActive
        chipNotifDays.forEach { (chip, _) -> chip.isEnabled = schedActive }
        val mask = prefs.notifDaysMask and NotificationSchedule.ALL_DAYS
        tvNotifScheduleSummary.text = when {
            !prefs.notifScheduleEnabled ->
                "General rule off (any day/time · per-app rules still apply)."
            mask == 0 ->
                "No active days in the general rule — only apps with their own rule will send."
            else -> {
                val summary = NotificationSchedule.formatRuleSummary(
                    NotificationSchedule.Rule(true, prefs.notifStartMinutes, prefs.notifEndMinutes, mask)
                )
                "General rule: $summary · apps with their own rule override it."
            }
        }
    }

    private fun pickCalendarSlotTime(slot: Int) {
        val cur = if (slot == 1) prefs.calendarSlot1Minutes else prefs.calendarSlot2Minutes
        ChronoDialogs.showTimePicker24h(
            activity = this,
            title = "Calendar time $slot",
            hour = cur / 60,
            minute = cur % 60,
            tag = "cal_slot_$slot",
        ) { hour, minute ->
            val mins = hour * 60 + minute
            if (slot == 1) prefs.calendarSlot1Minutes = mins else prefs.calendarSlot2Minutes = mins
            com.pimentel.band9uploader.features.CalendarSyncManager.rescheduleDailySlots(this, prefs)
            updateCalendarLabel()
            toast("Time $slot updated to %02d:%02d ✓".format(Locale.US, hour, minute))
        }
    }

    private fun updateCalendarLabel() {
        val t1 = com.pimentel.band9uploader.features.CalendarSyncManager.formatMinutes(prefs.calendarSlot1Minutes)
        val t2 = com.pimentel.band9uploader.features.CalendarSyncManager.formatMinutes(prefs.calendarSlot2Minutes)
        btnCalendarSlot1.text = "Time 1: $t1"
        btnCalendarSlot2.text = "Time 2: $t2"
        btnCalendarSlot1.isEnabled = prefs.calendarEnabled && prefs.calendarScheduleEnabled
        btnCalendarSlot2.isEnabled = prefs.calendarEnabled && prefs.calendarScheduleEnabled
        swCalendarSchedule.isEnabled = prefs.calendarEnabled
        tvCalendarSummary.text = when {
            !prefs.calendarEnabled -> "Calendar off."
            prefs.lastCalendarSummary.isNotBlank() -> prefs.lastCalendarSummary
            else -> "On (when connecting, on changes, and at $t1 / $t2)."
        }
    }

    private fun updateWeatherLabel() {
        val summary = when {
            prefs.lastWeatherSummary.isNotBlank() -> prefs.lastWeatherSummary
            prefs.hasWeatherCity() -> "City: ${prefs.weatherCity} (tap Send)"
            prefs.weatherAutoLocation -> "Automatic location on (tap Send)"
            else -> "No city set."
        }
        tvWeatherSummary.text = summary
        tvHomeWeather.text = summary
        if (prefs.weatherCity.isNotBlank() && !etWeatherCity.hasFocus()) {
            etWeatherCity.setText(prefs.weatherCity)
        }
    }

    private fun refreshAllUi() {
        val s = service
        val state = s?.connectionState ?: Band9BleClient.State.DISCONNECTED
        val detail = s?.stateDetail.orEmpty()
        val ready = state == Band9BleClient.State.READY
        val disconnectedOrWaiting = state == Band9BleClient.State.DISCONNECTED || state == Band9BleClient.State.WAITING_RECONNECT

        val (pillLabel, pillBg, pillFg) = when (state) {
            Band9BleClient.State.READY -> Triple("● Connected", 0xFF153021.toInt(), 0xFF5CE08C.toInt())
            Band9BleClient.State.UPLOADING ->
                Triple("● Sending ${s?.uploadPercent ?: 0}%", 0xFF332713.toInt(), 0xFFF5C156.toInt())
            Band9BleClient.State.CONNECTING, Band9BleClient.State.AUTHENTICATING ->
                Triple("● Connecting", 0xFF332713.toInt(), 0xFFF5C156.toInt())
            Band9BleClient.State.WAITING_RECONNECT ->
                Triple("● Passive", 0xFF152538.toInt(), 0xFF6CB4FF.toInt())
            Band9BleClient.State.DISCONNECTED ->
                Triple("● Offline", 0xFF1D242C.toInt(), 0xFF8E9BA8.toInt())
        }
        setPill(badgeHeroState, pillLabel, pillBg, pillFg)
        cardHeroBand.strokeColor = if (ready) 0xFF36694A.toInt() else 0xFF283440.toInt()

        val fwInfo = if (!s?.firmwareVersion.isNullOrBlank()) "FW ${s?.firmwareVersion}" else ""
        val macTail = if (prefs.mac.length >= 5) "MAC ···${prefs.mac.takeLast(5)}" else "Not set up"
        val diagInfo = if (ready && prefs.lastConnectedAtMs > 0L) {
            val since = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(prefs.lastConnectedAtMs))
            val rec = prefs.backgroundRecoveries
            if (rec == 0) "Since $since · 0 reconnects" else "Since $since · $rec background recoveries"
        } else {
            ""
        }
        tvHeroMeta.text = listOf(fwInfo, macTail, if (ready) diagInfo else detail).filter { it.isNotBlank() }.joinToString(" · ")
        tvStatus.text = if (ready) {
            if (diagInfo.isNotBlank()) "Connected · $diagInfo" else "Connected · BLE V2"
        } else {
            pillLabel.removePrefix("● ")
        }

        val bat = s?.batteryPercent ?: -1
        val charge = if (s?.batteryChargeStatus == 1) " ⚡" else ""
        setPill(tvBatteryBadge, if (bat >= 0) "$bat%$charge" else "--%", 0xFF1A222B.toInt(), 0xFFE3BC67.toInt())

        btnHeroToggleConnect.text = when (state) {
            Band9BleClient.State.DISCONNECTED -> "Connect"
            Band9BleClient.State.WAITING_RECONNECT -> "Reconnect now"
            else -> "Disconnect"
        }
        btnSyncFitness.isEnabled = ready
        btnSyncTime.isEnabled = ready
        btnQuickWeather.isEnabled = ready && (prefs.hasWeatherCity() || prefs.weatherAutoLocation)
        btnRefreshBattery.isEnabled = ready
        btnUpload.isEnabled = ready && selectedWatchface != null
        btnUpload.text = if (s?.uploadInProgress == true) "Sending ${s.uploadPercent}%..." else "Send Watchface"
        btnRefreshFaces.isEnabled = ready
        btnAddAlarm.isEnabled = ready
        btnRefreshAlarms.isEnabled = ready
        btnRefreshBandSettings.isEnabled = ready
        btnEditBandMenu.isEnabled = ready
        btnEditBandWrist.isEnabled = ready
        swBandDndSync.isEnabled = ready
        swBandNotifyOnlyWear.isEnabled = ready
        swBandCameraRemote.isEnabled = ready
        btnPairCameraHid.isEnabled = ready
        btnEditBandHr.isEnabled = ready
        btnEditBandSpo2.isEnabled = ready
        // Firmware 2.3.151 never answers the stress setting, so without an answer the switch would do nothing.
        val stressKnown = s?.stressConfig != null
        swBandStress.isEnabled = ready && stressKnown
        swBandStress.text = if (ready && !stressKnown) {
            "Continuous stress monitoring (this band does not answer; use its Stress app)"
        } else {
            "Continuous stress monitoring"
        }
        swBandStanding.isEnabled = ready
        btnBandMaxBattery.isEnabled = ready

        // Hydrate live or completed watchface upload progress so UI never gets stuck on "Aguardando..."
        if (s != null) {
            if (s.uploadInProgress) {
                progressUpload.progress = s.uploadPercent.coerceIn(0, 100)
                tvProgress.text = "${s.uploadPercent}% · ${s.uploadDetail.ifBlank { "Sending..." }}"
            } else if (s.lastUploadMessage.isNotBlank()) {
                progressUpload.progress = s.uploadPercent.coerceIn(0, 100)
                tvProgress.text = s.lastUploadMessage
            }
        }

        if (s != null) {
            val f = s.lastFitness
            val h = s.healthToday
            healthView.setSyncStatus(s.healthSyncStatus)
            healthView.setHealthConnectStatus(s.healthConnectStatus)
            if (shownHealthRevision != s.healthRevision) {
                shownHealthRevision = s.healthRevision
                if (healthView.visibility == View.VISIBLE) healthView.reload()
            }
            val steps = f?.steps ?: h?.steps
            val kcal = f?.calories ?: h?.activeCalories?.toInt()
            val meters = f?.distanceMeters ?: h?.distanceMeters?.toInt()
            val bpm = f?.heartRate?.takeIf { it > 0 } ?: h?.averageHeartRate?.toInt()
            tvFitnessStats.text = listOfNotNull(
                "Steps: ${steps ?: "--"}  ·  Kcal: ${kcal ?: "--"}",
                "Distance: ${meters ?: "--"} m  ·  BPM: ${bpm ?: "--"}",
                h?.spo2Average?.let { "SpO₂: ${it.toInt()}%" },
                h?.sleepMinutes?.let { "Sleep: ${it / 60} h ${it % 60} min" },
                s.healthSyncStatus,
            ).joinToString("\n")
        }

        s?.lastMedia?.let { m ->
            tvMediaNow.text = if (m.state == XiaomiProto.MEDIA_STATE_NONE || m.title.isBlank()) {
                "No music playing (vol ${m.volumePercent}%)."
            } else {
                val icon = if (m.state == XiaomiProto.MEDIA_STATE_PLAYING) "▶" else "⏸"
                "$icon ${m.title}\n${m.artist.ifBlank { m.playerName }} · Vol ${m.volumePercent}%"
            }
        }

        updateWeatherLabel()
        updateCalendarLabel()
        renderAlarms(s?.installedAlarms.orEmpty())
        renderBandNativeSettings(s)
        renderWatchfaces(s?.installedWatchfaces.orEmpty())
    }

    private fun renderAlarms(alarms: List<XiaomiProto.BandAlarm>) {
        containerAlarms.removeAllViews()
        if (alarms.isEmpty()) {
            containerAlarms.addView(TextView(this).apply {
                text = "No alarms listed (connect and tap Read)."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                textSize = 12f
                setPadding(4, 6, 4, 2)
            })
            return
        }
        val inflater = LayoutInflater.from(this)
        for (a in alarms) {
            val row = inflater.inflate(R.layout.item_alarm_row, containerAlarms, false)
            val modeText = when (a.mode) {
                0 -> "Once"
                1 -> "Every day"
                4 -> "Mon–Fri"
                else -> "Custom"
            }
            row.findViewById<TextView>(R.id.tvAlarmTime).text =
                String.format(Locale.US, "%02d:%02d", a.hour, a.minute)
            row.findViewById<TextView>(R.id.tvAlarmSubtitle).text =
                listOfNotNull(modeText, "Smart wake".takeIf { a.smart == XiaomiProto.ALARM_SMART }, a.label.ifBlank { null }).joinToString(" · ")
            val sw = row.findViewById<MaterialSwitch>(R.id.swAlarmEnabled)
            sw.isChecked = a.enabled
            sw.setOnCheckedChangeListener { _, checked ->
                service?.bleClient?.updateAlarm(a.copy(enabled = checked))
            }
            row.findViewById<MaterialButton>(R.id.btnAlarmDelete).setOnClickListener {
                service?.bleClient?.deleteAlarm(a.id)
            }
            containerAlarms.addView(row)
        }
    }

    private fun renderBandNativeSettings(s: Band9CompanionService?) {
        val items = s?.displayItems.orEmpty()
        tvBandMenuSummary.text = if (items.isEmpty()) {
            "Connect and tap Read to load the list."
        } else {
            val mainCount = items.count { !it.hidden && !it.inMore }
            val moreCount = items.count { !it.hidden && it.inMore }
            val hiddenCount = items.count { it.hidden }
            "$mainCount main · $moreCount in More · $hiddenCount hidden"
        }
        tvBandWristSummary.text = com.pimentel.band9uploader.features.BandSettingsDialogs.formatWristSummary(s?.wristScreenConfig)
        tvBandStepsGoalSummary.text = com.pimentel.band9uploader.features.BandSettingsDialogs.formatStepsGoalSummary(prefs.dailyStepsGoal)
        tvBandHrSummary.text = com.pimentel.band9uploader.features.BandSettingsDialogs.formatHrSummary(s?.heartRateConfig)
        tvBandSpo2Summary.text = com.pimentel.band9uploader.features.BandSettingsDialogs.formatSpo2Summary(s?.spo2Config)

        val ns = s?.bandNotificationSetting
        val effectiveDndSync = s?.bandReportedDndSync ?: prefs.dndSyncEnabled
        val effectiveOnlyWear = when (ns?.onlyWear) {
            XiaomiProto.OPT_ON -> true
            XiaomiProto.OPT_OFF -> false
            else -> prefs.notifyOnlyWhenWorn
        }

        hydratingBandSwitches = true
        try {
            swBandDndSync.isChecked = effectiveDndSync
            swBandNotifyOnlyWear.isChecked = effectiveOnlyWear
            s?.cameraRemoteEnabled?.let { swBandCameraRemote.isChecked = it }
            swBandStress.isChecked = s?.stressConfig?.enabled == true
            s?.standingReminderConfig?.let { swBandStanding.isChecked = it.enabled }
        } finally {
            hydratingBandSwitches = false
        }

        val wearing = s?.bandIsWearing
        val wearBadge = when (wearing) {
            true -> "On wrist"
            false -> "Off wrist"
            null -> null
        }
        val nativeStatus = when (ns?.onlyWear) {
            XiaomiProto.OPT_ON -> "read from band: ON"
            XiaomiProto.OPT_OFF -> "read from band: OFF"
            XiaomiProto.OPT_NO_FEATURE -> "band did not report only_wear (using wrist sensor)"
            else -> null
        }
        tvBandNotifyOnlyWearHint.text = when {
            !effectiveOnlyWear -> {
                val extra = listOfNotNull(wearBadge, nativeStatus).joinToString(" · ")
                if (extra.isNotEmpty()) "Off ($extra)."
                else "Connect and tap Read to load the state set on the band."
            }
            wearing == false -> "✓ On · Off wrist now (BLE sending paused${nativeStatus?.let { " · $it" }.orEmpty()})."
            else -> {
                val extra = listOfNotNull(wearBadge, nativeStatus).joinToString(" · ")
                if (extra.isNotEmpty()) "✓ On ($extra)."
                else "✓ On · Synced with the band."
            }
        }

        val nm = getSystemService(android.app.NotificationManager::class.java)
        val phoneDndOn = nm != null && nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val policyOk = nm?.isNotificationPolicyAccessGranted == true
        val dndSourceTag = if (s?.bandReportedDndSync != null) " · read from band" else ""
        tvBandDndSyncHint.text = when {
            !effectiveDndSync -> "Off$dndSourceTag · Mirrors Do Not Disturb between phone and band."
            policyOk -> "✓ Two-way sync on$dndSourceTag · Phone now: ${if (phoneDndOn) "Do Not Disturb ON" else "Normal"}."
            else -> "Phone -> Band on$dndSourceTag (${if (phoneDndOn) "DND ON" else "Normal"}). Allow 'DND permission' for band -> phone."
        }
        btnGrantDndPolicy.visibility = if (effectiveDndSync && !policyOk) View.VISIBLE else View.GONE

        val camEnabled = s?.cameraRemoteEnabled == true
        val bonded = s?.bleClient?.currentBondState() == android.bluetooth.BluetoothDevice.BOND_BONDED
        tvBandCameraHint.text = when {
            !camEnabled -> "Enables the Camera app on the band and requests Bluetooth HID pairing in Android."
            bonded -> "✓ Paired over Bluetooth HID — open the phone camera and tap the band (check 'Input device' in Bluetooth if it does not fire)."
            else -> "⚠ Bluetooth HID pairing in Android is still needed for the shutter button to work."
        }
        btnPairCameraHid.visibility = if (camEnabled && !bonded) View.VISIBLE else View.GONE
    }

    private fun renderWatchfaces(items: List<XiaomiProto.InstalledWatchface>) {
        containerFaces.removeAllViews()
        if (items.isEmpty()) {
            containerFaces.addView(TextView(this).apply {
                text = "No watchfaces listed."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                textSize = 12f
                setPadding(4, 6, 4, 2)
            })
            return
        }
        val inflater = LayoutInflater.from(this)
        for (wf in items) {
            val row = inflater.inflate(R.layout.item_watchface_row, containerFaces, false)
            if (wf.isCurrent) row.setBackgroundResource(R.drawable.bg_list_row_featured)
            row.findViewById<TextView>(R.id.tvFaceName).text = wf.name.ifBlank { "(No name)" }
            row.findViewById<TextView>(R.id.tvFaceId).text = "ID ${wf.id}"
            val badge = row.findViewById<TextView>(R.id.badgeFaceActive)
            if (wf.isCurrent) {
                badge.visibility = View.VISIBLE
                setPill(badge, "● ACTIVE", 0xFF153021.toInt(), 0xFF5CE08C.toInt())
            }
            val btnUse = row.findViewById<MaterialButton>(R.id.btnFaceUse)
            btnUse.isEnabled = !wf.isCurrent
            btnUse.text = if (wf.isCurrent) "In use" else "Use"
            btnUse.setOnClickListener { service?.bleClient?.activateWatchface(wf.id) }
            val btnDel = row.findViewById<MaterialButton>(R.id.btnFaceDelete)
            if (wf.canRemove && !wf.isCurrent) {
                btnDel.visibility = View.VISIBLE
                btnDel.setOnClickListener { service?.bleClient?.deleteWatchface(wf.id) }
            }
            containerFaces.addView(row)
        }
    }

    // =========================================================================
    // Band9CompanionService.UiObserver
    // =========================================================================
    override fun onServiceStateChanged() = refreshAllUi()

    override fun onLogAppended(line: String) {
        tvLog.append("$line\n")
        scrollLog.post { scrollLog.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDeviceFound(device: Band9BleClient.DiscoveredDevice) {
        val prev = scannedDevices[device.address]
        scannedDevices[device.address] = if (prev == null) device else device.copy(
            name = if (!device.name.startsWith("(") && !device.name.startsWith("Device ")) device.name else prev.name,
            isXiaomi = prev.isXiaomi || device.isXiaomi,
        )
        if (devicePickerHandle?.isShowing == true) refreshScanDialogList()
    }

    override fun onUploadProgress(percent: Int, detail: String) {
        val p = percent.coerceIn(0, 100)
        progressUpload.progress = p
        tvProgress.text = "$p% · $detail"
        btnUpload.text = "Sending $p%..."
        setPill(badgeHeroState, "● Sending $p%", 0xFF362B16.toInt(), 0xFFFBBF24.toInt())
        tvStatus.text = "Sending watchface ($p%)"
    }

    override fun onUploadFinished(success: Boolean, message: String) {
        progressUpload.progress = if (success) 100 else 0
        tvProgress.text = if (success) "✓ $message" else "✗ $message"
        toast(message)
        refreshAllUi()
    }

    private fun openInObtainium() {
        val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse(ReleaseLinks.obtainiumAppUri()))
        try {
            startActivity(directIntent)
        } catch (_: android.content.ActivityNotFoundException) {
            openExternalUrl(ReleaseLinks.obtainiumRedirectUrl())
        } catch (_: Exception) {
            openExternalUrl(ReleaseLinks.obtainiumRedirectUrl())
        }
    }

    private fun triggerPcBridgeDownload(actionShare: Boolean, triggerButton: MaterialButton) {
        val origLabel = triggerButton.text
        triggerButton.isEnabled = false
        triggerButton.text = "Searching..."
        bgExecutor.execute {
            val target = ReleaseLinks.resolveLatestPcBridgeDownloadUrl()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                triggerButton.isEnabled = true
                triggerButton.text = origLabel
                if (actionShare) {
                    val cm = getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("Band 9 PC Bridge", target.url))
                    val shareText = if (target.isDirectExe) {
                        "Band 9 PC Bridge for Windows (MSIX):\n${target.url}"
                    } else {
                        "Download Band 9 PC Bridge (MSIX) for Windows from the Releases page:\n${target.url}"
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Band 9 PC Bridge (Windows MSIX)")
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    toast("Link copied! Choose how to send it to the PC.")
                    startActivity(Intent.createChooser(shareIntent, "Send PC Bridge link"))
                } else {
                    if (target.isDirectExe) {
                        toast("Opening Band 9 PC Bridge (MSIX) download...")
                    } else {
                        toast("Opening the latest release page...")
                    }
                    openExternalUrl(target.url)
                }
            }
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("Link", url))
            toast("No browser found. Link copied!")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
