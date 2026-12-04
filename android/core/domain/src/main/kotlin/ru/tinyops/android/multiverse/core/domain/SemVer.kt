package ru.tinyops.android.multiverse.core.domain

/**
 * Semantic version with optional prerelease identifiers, for example `0.17.0-beta.1`.
 *
 * [versionCode] maps a version to a stable Android version code: the patch level keeps a
 * full thousand-value block where the highest rank is a stable release, followed by rc,
 * beta, alpha, and unknown prerelease stages.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList(),
) : Comparable<SemVer> {
    val isStable: Boolean
        get() = prerelease.isEmpty()

    val versionCode: Int
        get() = major * MAJOR_FACTOR + minor * MINOR_FACTOR + patch * PATCH_FACTOR + channelRank()

    override fun compareTo(other: SemVer): Int {
        val core = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
        if (core != 0) {
            return core
        }
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) {
            return 0
        }
        if (prerelease.isEmpty()) {
            return 1
        }
        if (other.prerelease.isEmpty()) {
            return -1
        }
        return comparePrerelease(prerelease, other.prerelease)
    }

    override fun toString(): String =
        buildString {
            append(major)
            append('.')
            append(minor)
            append('.')
            append(patch)
            if (prerelease.isNotEmpty()) {
                append('-')
                append(prerelease.joinToString("."))
            }
        }

    private fun channelRank(): Int {
        val stage = prerelease.firstOrNull() ?: return STABLE_RANK
        val number = prereleaseNumber().coerceIn(0, 99)
        return when (stage.lowercase()) {
            "alpha", "a" -> ALPHA_BASE + number
            "beta", "b" -> BETA_BASE + number
            "rc" -> RC_BASE + number
            else -> OTHER_BASE + number
        }
    }

    private fun prereleaseNumber(): Int =
        prerelease.drop(1).firstNotNullOfOrNull { it.toIntOrNull() }
            ?: prerelease.firstOrNull()?.toIntOrNull()
            ?: 0

    companion object {
        private const val MAJOR_FACTOR = 10_000_000
        private const val MINOR_FACTOR = 100_000
        private const val PATCH_FACTOR = 1_000
        private const val OTHER_BASE = 0
        private const val ALPHA_BASE = 100
        private const val BETA_BASE = 200
        private const val RC_BASE = 300
        private const val STABLE_RANK = 999

        /** Parses a version with an optional leading `v` and optional build metadata. */
        fun parseOrNull(value: String): SemVer? {
            val trimmed = value.trim()
            val normalized =
                if (trimmed.startsWith('v') || trimmed.startsWith('V')) {
                    trimmed.drop(1)
                } else {
                    trimmed
                }
            if (normalized.isEmpty()) {
                return null
            }
            val withoutBuild = normalized.substringBefore('+')
            val hasPrerelease = withoutBuild.contains('-')
            val core = withoutBuild.substringBefore('-')
            val prereleasePart = withoutBuild.substringAfter('-', missingDelimiterValue = "")
            val parts = core.split('.')
            if (parts.size != 3) {
                return null
            }
            val numbers = parts.map { it.toIntOrNull() ?: return null }
            if (numbers.any { it < 0 }) {
                return null
            }
            val prerelease =
                if (!hasPrerelease) {
                    emptyList()
                } else {
                    val segments = prereleasePart.split('.')
                    if (segments.any { it.isEmpty() }) {
                        return null
                    }
                    segments
                }
            return SemVer(numbers[0], numbers[1], numbers[2], prerelease)
        }

        fun parse(value: String): SemVer =
            parseOrNull(value) ?: throw IllegalArgumentException("invalid semantic version: $value")

        private fun comparePrerelease(
            left: List<String>,
            right: List<String>,
        ): Int {
            val size = minOf(left.size, right.size)
            for (index in 0 until size) {
                val comparison = compareIdentifier(left[index], right[index])
                if (comparison != 0) {
                    return comparison
                }
            }
            return left.size.compareTo(right.size)
        }

        private fun compareIdentifier(
            left: String,
            right: String,
        ): Int {
            val leftNumber = left.toIntOrNull()
            val rightNumber = right.toIntOrNull()
            return when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left.compareTo(right)
            }
        }
    }
}
