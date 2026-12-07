package com.questnightbrightness

import android.app.Activity
import android.app.Dialog
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.drawable.TransitionDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.questnightbrightness.BrightnessSettings.Companion.DEFAULT_MINIMUM
import com.questnightbrightness.BrightnessSettings.Companion.DIM_LEVEL
import com.questnightbrightness.BrightnessSettings.Companion.LOWEST_LEVEL
import com.questnightbrightness.BrightnessSettings.Companion.MANUAL
import com.questnightbrightness.BrightnessSettings.Companion.META_MINIMUM
import kotlin.math.roundToInt

class MainActivity : Activity() {
    companion object {
        private const val PREVIEW_DURATION_MS = 10_000L
    }

    private enum class Screen { PERMISSION, MAIN }

    private var displayedScreen: Screen? = null
    private var isRefreshing = false
    private var isSliderAnimating = false
    private var isSliderTracking = false
    private var sliderAnimator: ValueAnimator? = null
    private val brightness by lazy { BrightnessSettings(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var preview: Dialog? = null
    private var minimumDialog: Dialog? = null
    private var countdown: Runnable? = null
    private var previewDeadline = 0L
    private val minimum get() = brightness.minimum
    private val dimLevel get() = maxOf(DIM_LEVEL, minimum)
    private lateinit var currentValue: TextView
    private lateinit var slider: BrightnessSliderView
    private lateinit var minimumLabel: TextView
    private lateinit var minimumButton: Button
    private lateinit var restoreButton: Button
    private lateinit var presetNight: LinearLayout
    private lateinit var presetDim: LinearLayout
    private lateinit var presetMeta: LinearLayout
    private lateinit var presetNightIcon: ImageView
    private lateinit var presetDimIcon: ImageView
    private lateinit var presetMetaIcon: ImageView
    private lateinit var presetNightLevel: TextView
    private lateinit var presetDimLevel: TextView

    private val brightnessObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = showAppropriateScreen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showAppropriateScreen()
        registerBrightnessObserver()
    }

    override fun onResume() {
        super.onResume()
        // An interrupted, unconfirmed write survives process recreation.
        if (Settings.System.canWrite(this) && brightness.pending != null) revertPreview()
        showAppropriateScreen()
    }

    override fun onPause() {
        isSliderTracking = false
        if (preview != null) revertPreview()
        minimumDialog?.dismiss()
        super.onPause()
    }

    override fun onDestroy() {
        sliderAnimator?.cancel()
        contentResolver.unregisterContentObserver(brightnessObserver)
        super.onDestroy()
    }

    private fun registerBrightnessObserver() {
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, brightnessObserver
        )
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false, brightnessObserver
        )
    }

    /** A re-check here changes the permission screen to the main screen after returning from Settings. */
    private fun showAppropriateScreen() {
        if (Settings.System.canWrite(this)) {
            if (displayedScreen != Screen.MAIN) {
                displayedScreen = Screen.MAIN
                setContentView(createMainScreen())
            }
            refreshMainUi()
        } else if (displayedScreen != Screen.PERMISSION) {
            displayedScreen = Screen.PERMISSION
            setContentView(createPermissionScreen())
        }
    }

    private fun refreshMinimumControls() {
        val floor = minimum
        slider.setRange(floor, META_MINIMUM)
        slider.contentDescription = getString(R.string.brightness_slider_description, floor, META_MINIMUM)
        minimumLabel.text = floor.toString()
        minimumButton.text = getString(R.string.minimum_brightness_value, floor)
        presetNightLevel.text = floor.toString()
        presetDimLevel.text = dimLevel.toString()
    }

    private fun createPermissionScreen(): View = scrollContainer { content ->
        content.gravity = Gravity.CENTER_HORIZONTAL
        content.setPadding(dp(34), dp(34), dp(34), dp(34))
        content.addView(space(24))
        content.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_settings)
            imageTintList = ColorStateList.valueOf(getColor(R.color.text_primary))
            setBackgroundResource(R.drawable.bg_icon_circle)
            setPadding(dp(27), dp(27), dp(27), dp(27))
        }, LinearLayout.LayoutParams(dp(108), dp(108)))
        content.addView(space(30))
        content.addView(headline(getString(R.string.permission_title), 32).apply { gravity = Gravity.CENTER })
        content.addView(space(12))
        content.addView(copy(getString(R.string.permission_description), 18).apply { gravity = Gravity.CENTER })
        content.addView(space(28))
        content.addView(permissionStepsCard())
        content.addView(space(28))
        content.addView(primaryButton(getString(R.string.open_settings)) { openWriteSettings() })
        content.addView(space(24))
    }

    private fun createMainScreen(): View = scrollContainer { content ->
        content.setPadding(dp(34), dp(30), dp(34), dp(34))
        content.addView(headline(getString(R.string.app_name), 36))
        content.addView(space(8))
        content.addView(copy(getString(R.string.app_subtitle), 19))
        content.addView(space(36))

        currentValue = headline("", 76).apply { gravity = Gravity.CENTER }
        content.addView(currentValue, matchWidth())
        content.addView(copy(getString(R.string.brightness_level), 20).apply { gravity = Gravity.CENTER })
        content.addView(space(28))

        slider = BrightnessSliderView(this).apply {
            setRange(minimum, META_MINIMUM)
            setValue(META_MINIMUM)
            onValueChanged = { value, fromUser ->
                if (fromUser) {
                    if (isSliderTracking) showBrightnessValue(value)
                    else changeBrightness(BrightnessState(value, MANUAL))
                }
            }
            onStartTracking = {
                sliderAnimator?.cancel()
                isSliderTracking = true
            }
            onStopTracking = { cancelled ->
                isSliderTracking = false
                if (cancelled) refreshMainUi()
                else changeBrightness(BrightnessState(value, MANUAL))
            }
        }
        content.addView(slider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
        content.addView(brightnessRangeLabels())
        content.addView(space(32))
        content.addView(presetRow())
        content.addView(space(14))
        minimumButton = secondaryButton("") { showMinimumDialog() }
        content.addView(minimumButton)
        refreshMinimumControls()
        content.addView(space(28))
        content.addView(systemAccessCard())
        content.addView(space(14))
        restoreButton = secondaryButton(getString(R.string.restore_previous_brightness)) {
            restorePreviousBrightness()
        }
        content.addView(restoreButton)
        content.addView(space(20))
    }

    private fun brightnessRangeLabels(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(rangeLabel(minimum, R.string.darkest, Gravity.START).also {
            minimumLabel = it.getChildAt(0) as TextView
        }, weighted())
        addView(rangeLabel(META_MINIMUM, R.string.meta_minimum, Gravity.END), weighted())
    }

    private fun rangeLabel(value: Int, label: Int, gravity: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = gravity
        addView(copy(value.toString(), 22, getColor(R.color.text_primary)).apply { this.gravity = gravity })
        addView(copy(getString(label), 15).apply { this.gravity = gravity })
    }

    private fun presetRow(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        presetNightLevel = copy(minimum.toString(), 17).apply { gravity = Gravity.CENTER }
        presetNight = presetCard(R.drawable.ic_moon, R.string.preset_night, presetNightLevel) { minimum }.also {
            presetNightIcon = it.getChildAt(0) as ImageView
            addView(it, weighted(marginEnd = 8))
        }
        presetDimLevel = copy(dimLevel.toString(), 17).apply { gravity = Gravity.CENTER }
        presetDim = presetCard(R.drawable.ic_sun, R.string.preset_dim, presetDimLevel) { dimLevel }.also {
            presetDimIcon = it.getChildAt(0) as ImageView
            addView(it, weighted(marginStart = 4, marginEnd = 4))
        }
        val metaLevel = copy(META_MINIMUM.toString(), 17).apply { gravity = Gravity.CENTER }
        presetMeta = presetCard(R.drawable.ic_sun, R.string.preset_meta, metaLevel) { META_MINIMUM }.also {
            presetMetaIcon = it.getChildAt(0) as ImageView
            addView(it, weighted(marginStart = 8))
        }
    }

    private fun presetCard(icon: Int, title: Int, levelLabel: TextView, level: () -> Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        minimumHeight = dp(148)
        isClickable = true
        isFocusable = true
        setPadding(dp(10), dp(16), dp(10), dp(14))
        setBackgroundResource(R.drawable.bg_preset)
        setOnClickListener { applyPresetBrightness(level()) }
        attachPressScale(this)
        addView(ImageView(this@MainActivity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
        }, LinearLayout.LayoutParams(dp(32), dp(32)))
        addView(space(8))
        addView(copy(getString(title), 20, getColor(R.color.text_primary)).apply { gravity = Gravity.CENTER })
        addView(space(2))
        addView(levelLabel)
    }

    private fun systemAccessCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(94)
        setPadding(dp(22), dp(18), dp(22), dp(18))
        setBackgroundResource(R.drawable.bg_card)
        isClickable = true
        isFocusable = true
        setOnClickListener { openWriteSettings() }
        attachPressScale(this)
        addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_status_dot) },
            LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(18) })
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(copy(getString(R.string.system_access), 18, getColor(R.color.text_primary)))
            addView(space(2))
            addView(copy(getString(R.string.allowed), 16, getColor(R.color.success)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(16) })
    }

    private fun permissionStepsCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(20), dp(22), dp(20))
        setBackgroundResource(R.drawable.bg_card)
        addView(permissionStep(1, R.string.permission_step_1))
        addView(space(16))
        addView(permissionStep(2, R.string.permission_step_2))
        addView(space(16))
        addView(permissionStep(3, R.string.permission_step_3))
    }

    private fun permissionStep(number: Int, description: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(copy(number.toString(), 15, getColor(R.color.text_primary)).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_step_number)
        }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(14) })
        addView(copy(getString(description), 16, getColor(R.color.text_primary)), weighted())
    }

    private fun applyPresetBrightness(value: Int) {
        val startValue = slider.value
        sliderAnimator?.cancel()
        isSliderAnimating = startValue != value
        changeBrightness(BrightnessState(value, MANUAL))
        if (startValue == value) {
            return
        }
        val actual = brightness.read().level.coerceIn(minimum, META_MINIMUM)
        sliderAnimator = ValueAnimator.ofInt(startValue, actual).apply {
            duration = 260L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { slider.setValue(it.animatedValue as Int) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    isSliderAnimating = false
                    refreshMainUi()
                }
            })
            start()
        }
    }

    private fun restorePreviousBrightness() {
        brightness.previous?.let { changeBrightness(it, restoring = true) }
    }

    private fun changeBrightness(target: BrightnessState, restoring: Boolean = false) {
        if (preview != null) return
        if (!Settings.System.canWrite(this)) {
            showAppropriateScreen()
            return
        }
        // A failed rollback must not be replaced by another preview.
        if (brightness.pending != null && !revertPreview()) return
        val original = brightness.read()
        if (!restoring && target == original) {
            refreshMainUi()
            return
        }
        if (!brightness.beginChange(original)) {
            refreshMainUi()
            showBrightnessError()
            return
        }
        // An adaptive-mode change may dim the display even if the stored level goes up.
        if (brightness.confirmChanges && (target.level < original.level || target.mode != original.mode)) {
            showBrightnessPreview(target.level, restoring)
        }
        if (!brightness.write(target)) {
            if (revertPreview()) showBrightnessError()
            return
        }
        if (preview == null) {
            acceptBrightness(original, restoring)
        } else {
            startCountdown()
        }
        refreshMainUi()
    }

    private fun showBrightnessPreview(level: Int, restoring: Boolean) {
        val dialog = Dialog(this)
        preview = dialog
        val countdownText = copy("", 16)
        val skipFuturePrompts = confirmationCheckbox(R.string.preview_skip_future)
        val keep = primaryButton(getString(R.string.preview_keep)) {
            val original = brightness.pending ?: return@primaryButton
            if (SystemClock.elapsedRealtime() < previewDeadline) {
                acceptBrightness(original, restoring, skipFuturePrompts.isChecked)
            } else {
                revertPreview()
            }
        }
        val revert = secondaryButton(getString(R.string.preview_revert)) { revertPreview() }
        val content = dialogContent().apply {
            addView(headline(getString(R.string.preview_title, level), 24))
            addView(space(10))
            addView(countdownText)
            addView(space(4))
            addView(skipFuturePrompts, matchWidth())
            addView(space(10))
            if (resources.configuration.screenHeightDp < 320 &&
                resources.configuration.screenWidthDp >= 360
            ) {
                setPadding(dp(22), dp(16), dp(22), dp(16))
                keep.minimumHeight = dp(56)
                revert.minimumHeight = dp(56)
                addView(LinearLayout(this@MainActivity).apply {
                    addView(keep, weighted(marginEnd = 4))
                    addView(revert, weighted(marginStart = 4))
                }, matchWidth())
            } else {
                addView(keep)
                addView(space(8))
                addView(revert)
            }
        }
        dialog.setOnCancelListener { revertPreview() }
        showDialog(dialog, content)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        countdown = object : Runnable {
            override fun run() {
                val remaining = previewDeadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    revertPreview()
                    return
                }
                val seconds = ((remaining + 999L) / 1_000L).toInt()
                countdownText.text = getString(R.string.preview_countdown, seconds)
                handler.postDelayed(this, (remaining - 1L) % 1_000L + 1L)
            }
        }
    }

    private fun startCountdown() {
        previewDeadline = SystemClock.elapsedRealtime() + PREVIEW_DURATION_MS
        countdown?.run()
    }

    private fun acceptBrightness(
        original: BrightnessState,
        restoring: Boolean,
        skipFuturePrompts: Boolean = false
    ) {
        if (!brightness.acceptChange(original, restoring, skipFuturePrompts)) {
            if (revertPreview(original)) showBrightnessError()
            return
        }
        closePreview()
        refreshMainUi()
    }

    private fun revertPreview(original: BrightnessState? = brightness.pending): Boolean {
        closePreview()
        val recovered = original == null || brightness.rollback(original)
        sliderAnimator?.cancel()
        refreshMainUi()
        if (!recovered) showBrightnessError()
        return recovered
    }

    private fun closePreview() {
        countdown?.let { handler.removeCallbacks(it) }
        countdown = null
        preview?.dismiss()
        preview = null
    }

    private fun showBrightnessError() {
        Toast.makeText(this, R.string.brightness_error, Toast.LENGTH_LONG).show()
    }

    private fun showMinimumDialog() {
        val dialog = Dialog(this)
        minimumDialog = dialog
        var selection = minimum
        val confirmChanges = confirmationCheckbox(R.string.confirm_brightness_changes).apply {
            isChecked = brightness.confirmChanges
        }
        val selectedValue = headline(selection.toString(), 28).apply { gravity = Gravity.CENTER }
        val selector = BrightnessSliderView(this).apply {
            setRange(LOWEST_LEVEL, META_MINIMUM - 1)
            setValue(selection)
            contentDescription = getString(R.string.minimum_brightness)
            onValueChanged = { value, _ ->
                selection = value
                selectedValue.text = value.toString()
            }
        }
        val content = dialogContent().apply {
            addView(headline(getString(R.string.minimum_brightness), 24))
            addView(space(10))
            addView(copy(getString(R.string.minimum_brightness_description), 16))
            addView(space(16))
            addView(selectedValue, matchWidth())
            addView(selector, matchWidth())
            addView(secondaryButton(getString(R.string.minimum_reset, DEFAULT_MINIMUM)) {
                selector.setValue(DEFAULT_MINIMUM)
            })
            addView(space(8))
            addView(confirmChanges, matchWidth())
            addView(space(8))
            addView(primaryButton(getString(R.string.minimum_save)) {
                if (!brightness.saveControls(selection, confirmChanges.isChecked)) {
                    showBrightnessError()
                    return@primaryButton
                }
                refreshMinimumControls()
                refreshMainUi()
                dialog.dismiss()
            })
        }
        dialog.setOnDismissListener { minimumDialog = null }
        showDialog(dialog, content)
    }

    private fun dialogContent() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(22), dp(22), dp(22))
        setBackgroundResource(R.drawable.bg_card)
    }

    private fun confirmationCheckbox(label: Int) = CheckBox(this).apply {
        setText(label)
        textSize = 16f
        setTextColor(getColor(R.color.text_primary))
        minimumHeight = dp(48)
        buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(getColor(R.color.accent), getColor(R.color.text_secondary))
        )
    }

    private fun showDialog(dialog: Dialog, content: LinearLayout) {
        dialog.setContentView(ScrollView(this).apply { addView(content) })
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            dp((resources.configuration.screenWidthDp - 32).coerceIn(1, 400)),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showBrightnessValue(value: Int) {
        val valueText = value.toString()
        if (currentValue.text.toString() != valueText) {
            currentValue.text = valueText
            currentValue.alpha = 0.58f
            currentValue.translationY = dp(3).toFloat()
            currentValue.animate().alpha(1f).translationY(0f).setDuration(150L).start()
        }
    }

    private fun refreshMainUi() {
        if (displayedScreen != Screen.MAIN || isRefreshing) return
        isRefreshing = true
        val value = brightness.read().level
        if (!isSliderTracking) showBrightnessValue(value)
        if (!isSliderAnimating && !isSliderTracking) slider.setValue(value)
        restoreButton.isEnabled = brightness.previous != null
        updatePresetSelection(presetNight, presetNightIcon, value == minimum)
        updatePresetSelection(presetDim, presetDimIcon, value == dimLevel && dimLevel != minimum)
        updatePresetSelection(presetMeta, presetMetaIcon, value == META_MINIMUM)
        isRefreshing = false
    }

    private fun updatePresetSelection(card: LinearLayout, icon: ImageView, selected: Boolean) {
        if (card.isSelected == selected) return
        val oldBackground = getDrawable(if (card.isSelected) R.drawable.bg_preset_selected else R.drawable.bg_preset)
        val newBackground = getDrawable(if (selected) R.drawable.bg_preset_selected else R.drawable.bg_preset)
        card.background = TransitionDrawable(arrayOf(oldBackground, newBackground)).apply {
            isCrossFadeEnabled = true
            startTransition(150)
        }
        val fromColor = getColor(if (card.isSelected) R.color.accent else R.color.text_secondary)
        val toColor = getColor(if (selected) R.color.accent else R.color.text_secondary)
        ValueAnimator.ofArgb(fromColor, toColor).apply {
            duration = 150L
            addUpdateListener { icon.setColorFilter(it.animatedValue as Int) }
            start()
        }
        card.isSelected = selected
    }

    private fun openWriteSettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            // Some Horizon OS builds do not expose this page; the README documents the ADB fallback.
        }
    }

    private fun scrollContainer(buildContent: (LinearLayout) -> Unit): ScrollView = ScrollView(this).apply {
        setBackgroundColor(getColor(R.color.background))
        isFillViewport = true
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            buildContent(this)
        }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun headline(text: String, size: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(getColor(R.color.text_primary))
        includeFontPadding = false
    }

    private fun copy(text: String, size: Int, color: Int = getColor(R.color.text_secondary)): TextView = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        includeFontPadding = false
        setLineSpacing(dp(4).toFloat(), 1f)
    }

    private fun primaryButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 18f
        isAllCaps = false
        setTextColor(getColor(R.color.button_primary_text))
        setBackgroundResource(R.drawable.bg_button_primary)
        minimumHeight = dp(64)
        setOnClickListener { onClick() }
    }

    private fun secondaryButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 18f
        isAllCaps = false
        setTextColor(getColor(R.color.text_primary))
        setBackgroundResource(R.drawable.bg_button_secondary)
        minimumHeight = dp(64)
        setOnClickListener { onClick() }
        attachPressScale(this)
    }

    private fun attachPressScale(view: View) {
        view.setOnTouchListener { touched, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> touched.animate()
                    .scaleX(0.975f).scaleY(0.975f).setDuration(75L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touched.animate()
                    .scaleX(1f).scaleY(1f).setDuration(140L).start()
            }
            false
        }
    }

    private fun space(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun weighted(marginStart: Int = 0, marginEnd: Int = 0) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            this.marginStart = dp(marginStart)
            this.marginEnd = dp(marginEnd)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
