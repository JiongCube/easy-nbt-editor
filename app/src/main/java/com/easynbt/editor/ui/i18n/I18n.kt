package com.easynbt.editor.ui.i18n

import com.easynbt.editor.ui.i18n.t

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

enum class AppLanguage(val code: String) {
    SYSTEM("system"), ZH("zh"), EN("en");

    val label: String
        get() = when (this) {
            SYSTEM -> if (I18n.isEnglish) "Follow system" else "跟随系统"
            ZH -> if (I18n.isEnglish) "Chinese" else "简体中文"
            EN -> "English"
        }
}

/** Lightweight runtime language switch (no activity recreation required). */
object I18n {
    private const val PREF = "easynbt_language"
    private var app: Application? = null
    private var _language by mutableStateOf(AppLanguage.SYSTEM)
    val language: AppLanguage get() = _language

    val isEnglish: Boolean
        get() {
            val locale = if (_language == AppLanguage.SYSTEM) Locale.getDefault()
            else Locale(_language.code)
            return locale.language.lowercase(Locale.ROOT) == "en"
        }

    fun init(application: Application) {
        app = application
        val saved = application.getSharedPreferences(PREF, Application.MODE_PRIVATE)
            .getString(PREF, AppLanguage.SYSTEM.code) ?: AppLanguage.SYSTEM.code
        _language = AppLanguage.entries.firstOrNull { it.code == saved } ?: AppLanguage.SYSTEM
    }

    fun setLanguage(lang: AppLanguage) {
        _language = lang
        app?.getSharedPreferences(PREF, Application.MODE_PRIVATE)
            ?.edit()?.putString(PREF, lang.code)?.apply()
    }

    fun t(zh: String, en: String): String = if (isEnglish) en else zh
}

/** Convenience alias for inline bilingual labels. */
fun t(zh: String, en: String): String = I18n.t(zh, en)

@Composable
fun LanguageSelector() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        AppLanguage.entries.forEach { lang ->
            FilterChip(
                selected = I18n.language == lang,
                onClick = { I18n.setLanguage(lang) },
                label = { Text(lang.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}
