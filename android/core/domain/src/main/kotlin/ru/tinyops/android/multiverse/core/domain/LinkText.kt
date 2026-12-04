package ru.tinyops.android.multiverse.core.domain

/** Link without its scheme, for compact display. */
fun displayLink(url: String): String = url.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.")
