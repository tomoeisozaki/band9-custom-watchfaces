package com.pimentel.band9uploader.features

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.pimentel.band9uploader.R
import com.pimentel.band9uploader.protocol.Band9BleClient
import java.util.Locale

/**
 * Shared Chrono Atelier styled dialogs & pickers so every modal surface across
 * MainActivity, OnboardingActivity, and WatchfaceStudioActivity shares one cohesive identity.
 */
object ChronoDialogs {

    class DevicePickerHandle(
        private val context: Context,
        private val dialog: AlertDialog,
        private val tvCount: TextView,
        private val emptyState: View,
        private val scrollDevices: View,
        private val container: LinearLayout,
        private val onSelect: (Band9BleClient.DiscoveredDevice) -> Unit,
    ) {
        val isShowing: Boolean
            get() = dialog.isShowing

        fun dismiss() {
            if (dialog.isShowing) dialog.dismiss()
        }

        fun updateDevices(devices: List<Band9BleClient.DiscoveredDevice>) {
            tvCount.text = devices.size.toString()
            if (devices.isEmpty()) {
                emptyState.visibility = View.VISIBLE
                scrollDevices.visibility = View.GONE
                return
            }
            emptyState.visibility = View.GONE
            scrollDevices.visibility = View.VISIBLE

            container.removeAllViews()
            val inflater = LayoutInflater.from(context)
            val mint = ContextCompat.getColor(context, R.color.brand_mint)
            val secondary = ContextCompat.getColor(context, R.color.text_secondary)

            for (d in devices) {
                val row = inflater.inflate(R.layout.item_device_row, container, false)
                val iconBox = row.findViewById<View>(R.id.iconDeviceBox)
                val ivIcon = row.findViewById<ImageView>(R.id.ivDeviceIcon)
                val tvName = row.findViewById<TextView>(R.id.tvDeviceName)
                val tvMac = row.findViewById<TextView>(R.id.tvDeviceMac)
                val tvBadge = row.findViewById<TextView>(R.id.tvDeviceSourceBadge)
                val tvRssi = row.findViewById<TextView>(R.id.tvDeviceRssi)

                val featured = d.isXiaomi || d.sourceTag == "Connected now"
                row.setBackgroundResource(
                    if (featured) R.drawable.bg_list_row_featured else R.drawable.bg_list_row_card
                )
                iconBox.setBackgroundResource(
                    if (featured) R.drawable.bg_icon_badge else R.drawable.bg_recessed_panel
                )
                ivIcon.setImageResource(if (d.isXiaomi) R.drawable.ic_stat_band else R.drawable.ic_ui_bluetooth)
                ivIcon.imageTintList = ColorStateList.valueOf(if (featured) mint else secondary)

                tvName.text = d.name
                tvMac.text = d.address

                val (badgeBg, badgeFg) = when {
                    d.sourceTag == "Connected now" -> 0xFF153021.toInt() to 0xFF5CE08C.toInt()
                    d.isXiaomi -> 0xFF203025.toInt() to 0xFFA8D59D.toInt()
                    d.sourceTag == "Paired in Android" -> 0xFF152538.toInt() to 0xFF6CB4FF.toInt()
                    else -> 0xFF1D242C.toInt() to 0xFF8E9BA8.toInt()
                }
                tvBadge.text = d.sourceTag
                tvBadge.setTextColor(badgeFg)
                tvBadge.background = GradientDrawable().apply {
                    cornerRadius = 20f
                    setColor(badgeBg)
                }

                if (d.rssi < -1) {
                    tvRssi.visibility = View.VISIBLE
                    tvRssi.text = "${d.rssi} dBm"
                    tvRssi.setTextColor(
                        when {
                            d.rssi >= -68 -> 0xFF5CE08C.toInt()
                            d.rssi >= -82 -> 0xFFE3BC67.toInt()
                            else -> 0xFF697787.toInt()
                        }
                    )
                } else {
                    tvRssi.visibility = View.GONE
                }

                row.setOnClickListener {
                    dialog.dismiss()
                    onSelect(d)
                }
                container.addView(row)
            }
        }
    }

    fun showDevicePicker(
        context: Context,
        initialDevices: List<Band9BleClient.DiscoveredDevice>,
        onSelect: (Band9BleClient.DiscoveredDevice) -> Unit,
        onRescan: (showAllBle: Boolean) -> Unit,
        onClose: () -> Unit,
    ): DevicePickerHandle {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_device_picker, null)
        val tvCount = view.findViewById<TextView>(R.id.tvDeviceCount)
        val emptyState = view.findViewById<View>(R.id.emptyScanState)
        val scrollDevices = view.findViewById<View>(R.id.scrollDevices)
        val container = view.findViewById<LinearLayout>(R.id.containerDevices)
        val chipXiaomi = view.findViewById<Chip>(R.id.chipFilterXiaomi)
        val chipAll = view.findViewById<Chip>(R.id.chipFilterAll)
        val btnRescan = view.findViewById<MaterialButton>(R.id.btnRescanDevices)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnCloseDevicePicker)

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setView(view)
            .setOnCancelListener { onClose() }
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val handle = DevicePickerHandle(
            context = context,
            dialog = dialog,
            tvCount = tvCount,
            emptyState = emptyState,
            scrollDevices = scrollDevices,
            container = container,
            onSelect = onSelect,
        )

        chipXiaomi.setOnClickListener {
            handle.updateDevices(emptyList())
            onRescan(false)
        }
        chipAll.setOnClickListener {
            handle.updateDevices(emptyList())
            onRescan(true)
        }
        btnRescan.setOnClickListener {
            handle.updateDevices(emptyList())
            onRescan(chipAll.isChecked)
        }
        btnClose.setOnClickListener {
            onClose()
            dialog.dismiss()
        }

        handle.updateDevices(initialDevices)
        dialog.show()
        return handle
    }

    fun showCityPicker(
        context: Context,
        cities: List<WeatherClient.GeoCity>,
        onSelect: (WeatherClient.GeoCity) -> Unit,
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_city_picker, null)
        val container = view.findViewById<LinearLayout>(R.id.containerCities)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnCloseCityPicker)

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setView(view)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val inflater = LayoutInflater.from(context)
        for (city in cities) {
            val row = inflater.inflate(R.layout.item_city_row, container, false)
            row.findViewById<TextView>(R.id.tvCityName).text = city.displayName
            row.findViewById<TextView>(R.id.tvCityMeta).text =
                String.format(Locale.US, "%.3f, %.3f", city.lat, city.lon)
            row.setOnClickListener {
                dialog.dismiss()
                onSelect(city)
            }
            container.addView(row)
        }
        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun showTimePicker24h(
        activity: AppCompatActivity,
        title: String,
        hour: Int,
        minute: Int,
        tag: String,
        onPicked: (hour: Int, minute: Int) -> Unit,
    ) {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(hour.coerceIn(0, 23))
            .setMinute(minute.coerceIn(0, 59))
            .setTitleText(title)
            .setTheme(R.style.ThemeOverlay_Band9_TimePicker)
            .build()
        picker.addOnPositiveButtonClickListener {
            onPicked(picker.hour, picker.minute)
        }
        picker.show(activity.supportFragmentManager, tag)
    }

    fun showAddAlarmDetails(
        context: Context,
        hour: Int,
        minute: Int,
        onSave: (mode: Int, weekDays: Int, label: String, smart: Boolean) -> Unit,
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_add_alarm, null)
        val tvTime = view.findViewById<TextView>(R.id.tvAlarmDialogTime)
        val chipGroup = view.findViewById<ChipGroup>(R.id.chipGroupAlarmMode)
        val etLabel = view.findViewById<TextInputEditText>(R.id.etAlarmLabel)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnAlarmCancel)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnAlarmSave)

        tvTime.text = String.format(Locale.US, "%02d:%02d", hour, minute)

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setView(view)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val (mode, weekDays) = when (chipGroup.checkedChipId) {
                R.id.chipAlarmDaily -> 1 to 0
                R.id.chipAlarmWeekdays -> 4 to 0x1F
                else -> 0 to 0
            }
            onSave(mode, weekDays, etLabel.text?.toString()?.trim().orEmpty(), view.findViewById<CompoundButton>(R.id.swAlarmSmart).isChecked)
            dialog.dismiss()
        }
        dialog.show()
    }

    fun showMessage(
        context: Context,
        title: String,
        message: String,
        positiveLabel: String = "Got it",
        onPositive: (() -> Unit)? = null,
        negativeLabel: String? = null,
    ) {
        val builder = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(positiveLabel) { _, _ -> onPositive?.invoke() }
        if (negativeLabel != null) {
            builder.setNegativeButton(negativeLabel, null)
        }
        builder.show()
    }

    fun showKeywordFilter(
        context: Context,
        initialKeywords: Set<String>,
        onSaved: (Set<String>) -> Unit,
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_keyword_filter, null)
        val tvCount = view.findViewById<TextView>(R.id.tvKeywordCountBadge)
        val etInput = view.findViewById<TextInputEditText>(R.id.etKeywordInput)
        val btnAdd = view.findViewById<MaterialButton>(R.id.btnKeywordAdd)
        val tvEmpty = view.findViewById<TextView>(R.id.tvKeywordsEmpty)
        val scroll = view.findViewById<View>(R.id.scrollKeywords)
        val chipGroup = view.findViewById<ChipGroup>(R.id.chipGroupKeywords)
        val btnClear = view.findViewById<MaterialButton>(R.id.btnKeywordsClear)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnKeywordsCancel)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnKeywordsSave)

        val current = LinkedHashMap<String, String>() // normalized -> display
        for (k in NotificationKeywords.sortForDisplay(initialKeywords)) {
            val norm = NotificationKeywords.normalize(k)
            if (norm.isNotEmpty()) current[norm] = k
        }

        fun renderChips() {
            val count = current.size
            tvCount.text = count.toString()
            tvCount.setTextColor(if (count > 0) 0xFF5CE08C.toInt() else 0xFF8E9BA8.toInt())
            tvCount.background = GradientDrawable().apply {
                cornerRadius = 20f
                setColor(if (count > 0) 0xFF153021.toInt() else 0xFF1D242C.toInt())
            }
            tvEmpty.visibility = if (count == 0) View.VISIBLE else View.GONE
            scroll.visibility = if (count == 0) View.GONE else View.VISIBLE
            chipGroup.removeAllViews()
            for (display in NotificationKeywords.sortForDisplay(current.values)) {
                val norm = NotificationKeywords.normalize(display)
                val chip = Chip(context).apply {
                    text = display
                    isCloseIconVisible = true
                    isCheckable = false
                    setOnCloseIconClickListener {
                        current.remove(norm)
                        renderChips()
                    }
                }
                chipGroup.addView(chip)
            }
        }

        fun addFromInput() {
            val parsed = NotificationKeywords.parseRawKeywords(etInput.text?.toString().orEmpty())
            if (parsed.isEmpty()) return
            for (k in parsed) {
                val norm = NotificationKeywords.normalize(k)
                if (norm.isNotEmpty()) current[norm] = k
            }
            etInput.setText("")
            renderChips()
        }

        btnAdd.setOnClickListener { addFromInput() }
        etInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addFromInput()
                true
            } else {
                false
            }
        }

        renderChips()

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setView(view)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnClear.setOnClickListener {
            current.clear()
            renderChips()
        }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            // Also include any pending text not yet committed with "+ Add"
            addFromInput()
            onSaved(current.values.toSet())
            dialog.dismiss()
        }
        dialog.show()
    }

    /** Clean RGB + live hex swatch picker dialog for free digit or backdrop color customization in Watchface Studio. */
    fun showColorPicker(
        context: Context,
        initialArgb: Int,
        title: String = "Custom digit color",
        onSelected: (Int) -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, (8 * density).toInt())
        }

        var r = (initialArgb ushr 16) and 0xFF
        var g = (initialArgb ushr 8) and 0xFF
        var b = initialArgb and 0xFF

        val preview = TextView(context).apply {
            gravity = android.view.Gravity.CENTER
            textSize = 18f
            typeface = android.graphics.Typeface.MONOSPACE
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(pad, (14 * density).toInt(), pad, (14 * density).toInt())
        }
        root.addView(preview)

        fun currentColor(): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        fun refreshPreview() {
            val col = currentColor()
            val luma = 0.299 * r + 0.587 * g + 0.114 * b
            preview.text = String.format(Locale.ROOT, "10:35  ·  #%02X%02X%02X", r, g, b)
            preview.setTextColor(if (luma >= 125.0) 0xFF0A0D12.toInt() else 0xFFFFFFFF.toInt())
            preview.background = GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor(col)
                setStroke((1.5f * density).toInt(), ContextCompat.getColor(context, R.color.stroke_subtle))
            }
        }

        fun addChannelRow(label: String, tintColor: Int, initial: Int, onChange: (Int) -> Unit) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (10 * density).toInt(), 0, 0)
            }
            val tvName = TextView(context).apply {
                text = label
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvVal = TextView(context).apply {
                text = initial.toString()
                textSize = 12f
                setTextColor(tintColor)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            row.addView(tvName)
            row.addView(tvVal)
            root.addView(row)

            val slider = Slider(context).apply {
                valueFrom = 0f
                valueTo = 255f
                stepSize = 1f
                value = initial.toFloat()
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                thumbTintList = ColorStateList.valueOf(tintColor)
                trackActiveTintList = ColorStateList.valueOf(tintColor)
                trackInactiveTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.stroke_subtle))
                addOnChangeListener { _, v, _ ->
                    val iv = v.toInt().coerceIn(0, 255)
                    tvVal.text = iv.toString()
                    onChange(iv)
                    refreshPreview()
                }
            }
            root.addView(slider)
        }

        addChannelRow("Red (R)", 0xFFFB7185.toInt(), r) { r = it }
        addChannelRow("Green (G)", 0xFF34D399.toInt(), g) { g = it }
        addChannelRow("Blue (B)", 0xFF38BDF8.toInt(), b) { b = it }
        refreshPreview()

        MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle(title)
            .setView(root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ -> onSelected(currentColor()) }
            .show()
    }

    /** Clean text-input dialog for naming/updating a saved watchface in the Studio gallery. */
    fun showSaveWatchfaceDialog(
        context: Context,
        defaultName: String,
        canOverwrite: Boolean,
        subtitleHint: String,
        onSaveNew: (String) -> Unit,
        onOverwrite: ((String) -> Unit)? = null,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * density).toInt(), pad, (4 * density).toInt())
        }
        val tvHint = TextView(context).apply {
            text = subtitleHint
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        root.addView(tvHint)

        val inputLayout = com.google.android.material.textfield.TextInputLayout(
            context,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle,
        ).apply {
            hint = "Gallery name (up to 28 characters)"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = (12 * density).toInt() }
        }
        val editText = TextInputEditText(inputLayout.context).apply {
            setText(defaultName.take(28))
            setSelection(text?.length ?: 0)
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(28))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
        inputLayout.addView(editText)
        root.addView(inputLayout)

        val builder = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle(if (canOverwrite) "Save to gallery" else "Save theme to gallery")
            .setView(root)
            .setNegativeButton("Cancel", null)

        if (canOverwrite && onOverwrite != null) {
            builder.setPositiveButton("Update") { _, _ ->
                val name = editText.text?.toString()?.trim().orEmpty().ifBlank { defaultName }
                onOverwrite(name)
            }
            builder.setNeutralButton("Save copy") { _, _ ->
                val name = editText.text?.toString()?.trim().orEmpty().ifBlank { defaultName }
                onSaveNew(name)
            }
        } else {
            builder.setPositiveButton("Save") { _, _ ->
                val name = editText.text?.toString()?.trim().orEmpty().ifBlank { defaultName }
                onSaveNew(name)
            }
        }
        builder.show()
    }

    /** Action dialog on long-press of a saved watchface card (Rename / Delete). */
    fun showSavedWatchfaceActions(
        context: Context,
        currentName: String,
        onRename: (String) -> Unit,
        onDelete: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * density).toInt(), pad, (4 * density).toInt())
        }
        val inputLayout = com.google.android.material.textfield.TextInputLayout(
            context,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle,
        ).apply {
            hint = "Gallery name"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val editText = TextInputEditText(inputLayout.context).apply {
            setText(currentName.take(28))
            setSelection(text?.length ?: 0)
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(28))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
        inputLayout.addView(editText)
        root.addView(inputLayout)

        MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle("Manage saved theme")
            .setView(root)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Delete") { _, _ -> onDelete() }
            .setPositiveButton("Rename") { _, _ ->
                val n = editText.text?.toString()?.trim().orEmpty()
                if (n.isNotEmpty()) onRename(n)
            }
            .show()
    }

    /** Diagnostic FW 2.4.152 Protocol Lab dialog (Focus v1/v2, Phone Alarm, and 14 read-only GET probes). */
    fun showProtocolLabDialog(
        context: Context,
        onTestFocusV1: () -> Unit,
        onTestFocusV2: () -> Unit,
        onTestPhoneAlarm: () -> Unit,
        onRunReadOnlyProbes: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (10 * density).toInt(), pad, (6 * density).toInt())
        }

        val tvDesc = TextView(context).apply {
            text = "Safe tests to find out what your Band 9 Active firmware supports natively. All responses appear in Settings → BLE log."
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        root.addView(tvDesc)

        lateinit var dlg: AlertDialog

        fun addActionButton(label: String, subtitle: String, primary: Boolean = false, onClick: () -> Unit) {
            val tvSub = TextView(context).apply {
                text = subtitle
                textSize = 11f
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                setPadding(0, (10 * density).toInt(), 0, (4 * density).toInt())
            }
            val btn = MaterialButton(
                context,
                null,
                if (primary) com.google.android.material.R.attr.materialButtonStyle
                else com.google.android.material.R.attr.materialButtonOutlinedStyle,
            ).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                setOnClickListener {
                    onClick()
                    dlg.dismiss()
                }
            }
            root.addView(tvSub)
            root.addView(btn)
        }

        addActionButton(
            label = "Test Focus v1 (Live Card · field 14)",
            subtitle = "Checks whether the band shows a Focus card with a progress bar.",
            onClick = onTestFocusV1,
        )
        addActionButton(
            label = "Test Focus v2 (HyperOS · field 15)",
            subtitle = "Checks the newer FocusV2 format (badge + bar + subtitle).",
            onClick = onTestFocusV2,
        )
        addActionButton(
            label = "Test Phone Alarm (17, 16)",
            subtitle = "Checks whether the band opens the native alarm screen with Snooze/Stop.",
            onClick = onTestPhoneAlarm,
        )
        addActionButton(
            label = "Probe 14 features (read-only)",
            subtitle = "Free storage, Widgets, Reminders, World Clock, Night Mode, Grid Layout, Quick Replies, 3rd-party Apps, Status (on wrist/asleep).",
            primary = true,
            onClick = onRunReadOnlyProbes,
        )

        dlg = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle("Protocol Lab · Band 9")
            .setView(root)
            .setNegativeButton("Close", null)
            .show()
    }

    /** Full step-by-step guide explaining how to extract the Band 9 Active Auth Key after pairing in Mi Fitness. */
    fun showAuthKeyGuide(context: Context) {
        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val extractorUrl = "https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor"
        val logPath = "/Android/data/com.xiaomi.wearable/files/log/XiaomiFit.device.log"

        fun copyText(label: String, text: String) {
            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
            android.widget.Toast.makeText(context, "$label copied ✓", android.widget.Toast.LENGTH_SHORT).show()
        }

        val scroll = android.widget.ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(12), px(18), px(8))
        }
        scroll.addView(root)

        fun addSectionCard(
            title: String,
            body: String,
            accentColor: Int = ContextCompat.getColor(context, R.color.brand_mint),
            bgColor: Int = ContextCompat.getColor(context, R.color.bg_surface_elevated),
            strokeColor: Int = ContextCompat.getColor(context, R.color.stroke_subtle),
            actionRow: LinearLayout? = null,
        ) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = px(12).toFloat()
                    setStroke(px(1), strokeColor)
                }
                setPadding(px(12), px(10), px(12), px(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = px(10) }
            }
            card.addView(TextView(context).apply {
                text = title
                setTextColor(accentColor)
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(context).apply {
                text = body
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 12f
                setLineSpacing(px(3).toFloat(), 1f)
                setPadding(0, px(4), 0, 0)
            })
            if (actionRow != null) {
                card.addView(actionRow)
            }
            root.addView(card)
        }

        addSectionCard(
            title = "Step 0 · Prerequisite (new or reset band)",
            body = "The Band 9 Active only creates its Auth Key during the first pairing with a Xiaomi account.\n\n" +
                "• Install the official Mi Fitness app (Xiaomi), sign in, and pair the band as usual.\n" +
                "• After copying the key with one of the methods below, you can uninstall Mi Fitness.",
        )

        addSectionCard(
            title = "⚠ Golden rule — do NOT unpair in Mi Fitness!",
            body = "Never tap \"Unpair\" inside Mi Fitness and do not factory reset the band after copying the key — that invalidates the Auth Key immediately.\n" +
                "Just uninstall (or force stop) Mi Fitness to free up Bluetooth for Band 9 Companion.",
            accentColor = ContextCompat.getColor(context, R.color.brand_brass),
            bgColor = ContextCompat.getColor(context, R.color.brand_brass_dim),
            strokeColor = 0xFF5A4A24.toInt(),
        )

        val pcActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, 0)
        }
        pcActions.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Copy PC link"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = px(6)
            }
            setOnClickListener { copyText("Extractor link", extractorUrl) }
        })
        pcActions.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Open GitHub"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                try {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(extractorUrl)))
                } catch (_: Exception) {
                    copyText("Extractor link", extractorUrl)
                }
            }
        })
        addSectionCard(
            title = "Method 1 · From a PC (most reliable · no root)",
            body = "1. On a computer (Windows, Linux, or macOS), download Xiaomi Cloud Tokens Extractor from GitHub.\n" +
                "2. Run it and sign in with the same Xiaomi account used in Mi Fitness (QR code supported).\n" +
                "3. Select the server region (or leave it blank to search all of them).\n" +
                "4. Find the Xiaomi Smart Band 9 Active in the list and copy the TOKEN / BLE KEY field (32 hex characters).\n" +
                "5. Send the key to your phone and paste it into the Auth Key field.",
            actionRow = pcActions,
        )

        val usbActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, 0)
        }
        usbActions.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Copy log path"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener { copyText("Log path", logPath) }
        })
        addSectionCard(
            title = "Method 2 · USB cable / Mi Fitness log (no third-party sign-in)",
            body = "1. Connect the phone to a PC with a USB cable (File transfer / MTP or adb).\n" +
                "2. Open the folder:\n   /Android/data/com.xiaomi.wearable/files/log/\n" +
                "3. Open XiaomiFit.device.log (or similar) and search for encryptKey or authKey.\n" +
                "4. Copy the LAST 32-character hex key that appears in the file.\n" +
                "Note: newer Mi Fitness versions may not write the key to the external log — in that case use Method 1.",
            actionRow = usbActions,
        )

        addSectionCard(
            title = "Method 3 · Phone only (Notify or root)",
            body = "• Notify for Xiaomi: open the side menu → Settings → Auth Key, copy the 32 hex characters, then stop/uninstall Notify.\n\n" +
                "• Rooted phone (Termux / adb root):\n" +
                "  sqlite3 /data/data/com.xiaomi.wearable/databases/device_db \"select detail from device\"\n" +
                "  (look for encrypt_key or auth_key in the JSON).",
        )

        addSectionCard(
            title = "Final step · Connect offline for good",
            body = "1. Uninstall (or force stop) Mi Fitness / Notify.\n" +
                "2. Select the Band 9 Active under \"1. Device\".\n" +
                "3. Paste the 32-hex key under \"2. Auth Key\" (with or without the 0x prefix).\n" +
                "4. Tap \"Connect and verify\" — done! From here on everything runs 100% offline.",
        )

        MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle("🔑 How to get your Auth Key")
            .setView(scroll)
            .setPositiveButton("Got it", null)
            .show()
    }
}
