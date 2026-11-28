package io.chatyue.core

import android.content.Context
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import io.chatyue.theme.readDark
import io.chatyue.theme.readTheme
import io.chatyue.theme.writeDark
import io.chatyue.theme.writeTheme

/** 全部本机状态：登录 Cookie、引导标记、最近使用的智能体。 */
object Store {
    private const val PREF = "chatyue"
    private const val KEY_ONBOARDED = "onboarded"
    private const val KEY_COOKIE = "cookie"
    private const val KEY_USER = "user_name"
    private const val KEY_UID = "user_id"
    private const val KEY_LAST_AGENT = "last_agent"
    private const val KEY_CONV_PREFIX = "conv_"
    private const val KEY_CLOUD_CACHE = "cloud_agents"
    private const val KEY_CLOUD_TS = "cloud_agents_ts"

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun onboarded(c: Context) = sp(c).getBoolean(KEY_ONBOARDED, false)
    fun setOnboarded(c: Context, v: Boolean) = sp(c).edit().putBoolean(KEY_ONBOARDED, v).apply()

    fun cookie(c: Context): String? = sp(c).getString(KEY_COOKIE, null)?.takeIf { it.isNotBlank() }
    fun userName(c: Context): String = sp(c).getString(KEY_USER, "").orEmpty()
    fun userId(c: Context): Long = sp(c).getLong(KEY_UID, 0L)

    fun saveSession(c: Context, cookie: String, name: String, uid: Long) =
        sp(c).edit().putString(KEY_COOKIE, cookie).putString(KEY_USER, name).putLong(KEY_UID, uid).apply()

    fun clearSession(c: Context) = sp(c).edit().remove(KEY_COOKIE).remove(KEY_USER).remove(KEY_UID).apply()

    fun theme(c: Context): UiTheme = readTheme(c)
    fun setTheme(c: Context, t: UiTheme) = writeTheme(c, t)
    fun dark(c: Context): DarkPref = readDark(c)
    fun setDark(c: Context, d: DarkPref) = writeDark(c, d)

    fun lastAgent(c: Context): String? = sp(c).getString(KEY_LAST_AGENT, null)
    fun setLastAgent(c: Context, id: String) = sp(c).edit().putString(KEY_LAST_AGENT, id).apply()

    fun conversationId(c: Context, agentId: String): String? =
        sp(c).getString(KEY_CONV_PREFIX + agentId, null)?.takeIf { it.isNotBlank() }

    fun setConversationId(c: Context, agentId: String, convId: String?) {
        if (convId.isNullOrBlank()) sp(c).edit().remove(KEY_CONV_PREFIX + agentId).apply()
        else sp(c).edit().putString(KEY_CONV_PREFIX + agentId, convId).apply()
    }

    fun cloudCache(c: Context): String? = sp(c).getString(KEY_CLOUD_CACHE, null)
    fun setCloudCache(c: Context, raw: String) =
        sp(c).edit().putString(KEY_CLOUD_CACHE, raw).putLong(KEY_CLOUD_TS, System.currentTimeMillis()).apply()

    fun cloudCacheAge(c: Context): Long = System.currentTimeMillis() - sp(c).getLong(KEY_CLOUD_TS, 0L)
}
