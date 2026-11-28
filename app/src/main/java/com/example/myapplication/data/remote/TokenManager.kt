package com.example.myapplication.data.remote

import android.content.Context
import android.content.SharedPreferences

object TokenManager {
    private const val PREF_NAME = "bsb_auth_prefs"
    private const val KEY_ACCESS_TOKEN = "access_token"

    @Volatile
    private var inMemoryToken: String? = null

    private var sharedPreferences: SharedPreferences? = null

    fun init(context: Context) {
        if (sharedPreferences == null) {
            synchronized(this) {
                if (sharedPreferences == null) {
                    val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    sharedPreferences = prefs
                    inMemoryToken = prefs.getString(KEY_ACCESS_TOKEN, null)
                }
            }
        }
    }

    fun saveToken(token: String?) {
        inMemoryToken = token
        sharedPreferences?.edit()?.putString(KEY_ACCESS_TOKEN, token)?.apply()
    }

    fun getToken(): String? {
        return inMemoryToken ?: sharedPreferences?.getString(KEY_ACCESS_TOKEN, null)
    }

    fun clearToken() {
        inMemoryToken = null
        sharedPreferences?.edit()?.remove(KEY_ACCESS_TOKEN)?.apply()
    }
}
