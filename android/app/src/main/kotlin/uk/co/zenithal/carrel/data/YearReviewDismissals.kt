package uk.co.zenithal.carrel.data

import android.content.SharedPreferences
import androidx.core.content.edit

/** The year whose Year in Review banner the reader dismissed, on this device only, as the website keeps it in the browser. */
class YearReviewDismissals(private val prefs: SharedPreferences) {
    fun dismissed(year: Int): Boolean = prefs.getInt(KEY, 0) == year

    fun dismiss(year: Int) = prefs.edit { putInt(KEY, year) }

    private companion object {
        const val KEY = "dismissed"
    }
}
