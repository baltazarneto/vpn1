package com.example.vpn

object DnsAdBlocklist {
    private val blockedSuffixes = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "app-measurement.com",
        "analytics.google.com",
        "facebook.net",
        "connect.facebook.net",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "adsrvr.org",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "scorecardresearch.com",
        "mixpanel.com",
        "amplitude.com",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "flurry.com",
        "unityads.unity3d.com",
        "applovin.com",
        "mopub.com",
        "chartboost.com",
        "vungle.com",
        "ironsrc.com",
        "inmobi.com",
        "moatads.com",
        "quantserve.com",
        "hotjar.com",
        "segment.io",
        "bugsnag.com",
        "sentry-cdn.com",
        "ads-twitter.com",
        "ads.yahoo.com",
        "pixel.advertising.com",
        "telemetry.sdk.inmobi.com",
        "events.data.microsoft.com",
        "telemetry.microsoft.com",
        "metrics.icloud.com",
    )

    fun isBlocked(domain: String): Boolean {
        val clean = domain.trim('.').lowercase()
        if (clean.isEmpty()) return false
        var candidate = clean
        while (true) {
            if (blockedSuffixes.contains(candidate)) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot >= candidate.length - 1) return false
            candidate = candidate.substring(dot + 1)
        }
    }
}
