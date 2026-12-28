package com.example.velashelf.premium

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The sideload edition has no store (Google Play Billing needs a Play install): everything is unlocked. */
@Suppress("UNUSED_PARAMETER")
fun createPremiumStore(context: Context): PremiumStore = object : PremiumStore {
    override val state: StateFlow<PremiumState> = MutableStateFlow(PremiumState(owned = true, sold = false))
    override fun refresh() = Unit
    override fun buy(activity: Activity) = Unit
}
