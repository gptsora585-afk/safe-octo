package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AppDisguiseOption(
    val aliasClassName: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    @DrawableRes val previewIconRes: Int,
    val isDefault: Boolean = false,
) {
    CALCULATOR(
        aliasClassName = "com.example.DisguiseCalculator",
        labelRes = R.string.disguise_name_calculator,
        descriptionRes = R.string.disguise_desc_calculator,
        previewIconRes = R.mipmap.ic_launcher,
        isDefault = true,
    ),
    NOTES(
        aliasClassName = "com.example.DisguiseNotes",
        labelRes = R.string.disguise_name_notes,
        descriptionRes = R.string.disguise_desc_notes,
        previewIconRes = R.mipmap.ic_disguise_notes,
    ),
    WEATHER(
        aliasClassName = "com.example.DisguiseWeather",
        labelRes = R.string.disguise_name_weather,
        descriptionRes = R.string.disguise_desc_weather,
        previewIconRes = R.mipmap.ic_disguise_weather,
    ),
    COMPASS(
        aliasClassName = "com.example.DisguiseCompass",
        labelRes = R.string.disguise_name_compass,
        descriptionRes = R.string.disguise_desc_compass,
        previewIconRes = R.mipmap.ic_disguise_compass,
    ),
    CALENDAR(
        aliasClassName = "com.example.DisguiseCalendar",
        labelRes = R.string.disguise_name_calendar,
        descriptionRes = R.string.disguise_desc_calendar,
        previewIconRes = R.mipmap.ic_disguise_calendar,
    ),
}

object AppDisguiseManager {

    suspend fun getActiveDisguise(context: Context): AppDisguiseOption = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val pkg = context.packageName
        for (option in AppDisguiseOption.entries) {
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, option.aliasClassName))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return@withContext option
            }
        }
        // Check if default CALCULATOR was not explicitly disabled
        val calcState = runCatching {
            pm.getComponentEnabledSetting(ComponentName(pkg, AppDisguiseOption.CALCULATOR.aliasClassName))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (calcState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            AppDisguiseOption.CALCULATOR
        } else {
            AppDisguiseOption.CALCULATOR
        }
    }

    suspend fun applyDisguise(context: Context, selected: AppDisguiseOption): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val pkg = context.packageName

                // Enable the newly selected launcher alias FIRST so the app always has an active launcher entry
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, selected.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )

                // Disable all other launcher aliases
                for (option in AppDisguiseOption.entries) {
                    if (option != selected) {
                        pm.setComponentEnabledSetting(
                            ComponentName(pkg, option.aliasClassName),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP,
                        )
                    }
                }
                true
            }.getOrDefault(false)
        }
}
