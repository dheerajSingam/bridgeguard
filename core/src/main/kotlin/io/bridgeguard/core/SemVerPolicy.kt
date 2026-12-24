package io.bridgeguard.core

import java.math.BigInteger

/** SemVer precedence ignores build metadata and compares prerelease identifiers exactly. */
data class SemVer(
    val major: BigInteger,
    val minor: BigInteger,
    val patch: BigInteger,
    val prerelease: List<String> = emptyList(),
    val build: String? = null
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        for ((left, right) in listOf(major to other.major, minor to other.minor, patch to other.patch)) {
            val order = left.compareTo(right)
            if (order != 0) return order
        }
        if (prerelease.isEmpty() || other.prerelease.isEmpty()) return when {
            prerelease.isEmpty() && other.prerelease.isEmpty() -> 0
            prerelease.isEmpty() -> 1
            else -> -1
        }
        for ((left, right) in prerelease.zip(other.prerelease)) {
            val leftNumber = left.takeIf { it.all(Char::isDigit) }?.toBigInteger()
            val rightNumber = right.takeIf { it.all(Char::isDigit) }?.toBigInteger()
            val order = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left.compareTo(right)
            }
            if (order != 0) return order
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    override fun toString(): String = "$major.$minor.$patch" +
        (if (prerelease.isEmpty()) "" else "-${prerelease.joinToString(".")}") + (build?.let { "+$it" } ?: "")

    companion object {
        private val pattern = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?")
        fun parse(value: String): SemVer {
            val match = pattern.matchEntire(value) ?: throw IllegalArgumentException("Invalid semantic version: $value")
            val pre = match.groups[4]?.value?.split('.') ?: emptyList()
            require(pre.none { it.length > 1 && it[0] == '0' && it.all(Char::isDigit) }) { "Invalid numeric prerelease identifier" }
            return SemVer(match.groupValues[1].toBigInteger(), match.groupValues[2].toBigInteger(), match.groupValues[3].toBigInteger(), pre, match.groups[5]?.value)
        }
    }
}

enum class ZeroMajorPolicy { MINOR, MAJOR }

data class VersionRecommendation(val current: SemVer, val proposed: SemVer, val suggestedMinimum: SemVer?,
                                 val meetsRecommendation: Boolean?, val reason: String)

object SemVerPolicy {
    fun recommend(report: ComparisonReport, current: SemVer, proposed: SemVer,
                  zeroMajorPolicy: ZeroMajorPolicy = ZeroMajorPolicy.MINOR, confirmedConsumerBreak: Boolean = false): VersionRecommendation {
        if (current.prerelease.isNotEmpty()) return VersionRecommendation(current, proposed, null, null,
            "The current version is a prerelease; select the intended stable release policy explicitly.")
        val breaking = report.status == ComparisonStatus.BREAKING || confirmedConsumerBreak
        val added = report.findings.any { it.ruleId == "BG015" && it.severity == Severity.COMPATIBLE }
        val minimum = when {
            breaking -> if (current.major == BigInteger.ZERO && zeroMajorPolicy == ZeroMajorPolicy.MINOR)
                SemVer(current.major, current.minor + BigInteger.ONE, BigInteger.ZERO)
            else SemVer(current.major + BigInteger.ONE, BigInteger.ZERO, BigInteger.ZERO)
            report.status != ComparisonStatus.COMPATIBLE -> return VersionRecommendation(current, proposed, null, null,
                "Potential or inconclusive compatibility evidence cannot establish a version increase.")
            added -> SemVer(current.major, current.minor + BigInteger.ONE, BigInteger.ZERO)
            else -> SemVer(current.major, current.minor, current.patch + BigInteger.ONE)
        }
        val reason = when {
            breaking -> "Confirmed breaking API change; apply the configured breaking-change version policy."
            added -> "Compatible public API addition; a minor increase is recommended."
            else -> "No supported structural change was observed; a patch increase is the minimum recommendation, subject to behavior changes."
        }
        return VersionRecommendation(current, proposed, minimum, proposed >= minimum, reason)
    }
}
